package com.hezhuji.shop.market;

import com.hezhuji.shop.HezhujiShop;
import com.hezhuji.shop.InventoryUtil;
import com.hezhuji.shop.ModRegistries;
import com.hezhuji.shop.PointsService;
import com.hezhuji.shop.ShopMenu;
import com.hezhuji.shop.ShopService;
import com.hezhuji.shop.network.ShopPackets;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

public final class MarketService {
    private MarketService() {
    }

    public static void create(ServerPlayer player, int menuSlot, int unitPrice, int count) {
        Inventory inventory = player.getInventory();
        int inventorySlot = ShopMenu.toInventorySlot(menuSlot);
        if (!InventoryUtil.validSlot(inventorySlot) || unitPrice <= 0 || count <= 0) {
            ShopService.result(player, false, "挂单失败：槽位、单价或数量无效");
            return;
        }
        ItemStack source = inventory.getItem(inventorySlot);
        if (source.isEmpty() || count > source.getCount()) {
            ShopService.result(player, false, "挂单失败：槽位为空或数量不足");
            return;
        }
        if (source.is(ModRegistries.MARIO_COIN.get())) {
            ShopService.result(player, false, "金币图标仅用于 HUD 显示，不能进入玩家市场");
            return;
        }
        ItemStack[] backup = InventoryUtil.snapshot(inventory);
        ItemStack template = source.copy();
        template.setCount(1);
        UUID id = UUID.randomUUID();
        MarketData data = MarketData.get(player.server);
        synchronized (data) {
            try {
                source.shrink(count);
                inventory.setItem(inventorySlot, source);
                inventory.setChanged();
                MarketData.Listing listing = new MarketData.Listing(id, player.getUUID(), player.getGameProfile().getName(),
                        template, unitPrice, count, System.currentTimeMillis());
                data.listings().put(id, listing);
                data.setDirty();
            } catch (RuntimeException e) {
                data.listings().remove(id);
                data.setDirty();
                InventoryUtil.restore(inventory, backup);
                syncSlots(player);
                HezhujiShop.LOGGER.error("[hezhuji_shop] Market create failed and escrow was rolled back", e);
                ShopService.result(player, false, "挂单写入失败，扣除的物品已回滚");
                return;
            }
            syncSlots(player);
            ShopService.result(player, true, "已托管并上架 " + count + " 个「" + template.getHoverName().getString() + "」，单价 " + unitPrice + " 点");
        }
        MarketService.sync(player, 0, "");
        ShopService.syncOpenMenus(player);
    }

    public static void buy(ServerPlayer buyer, UUID listingId, int count) {
        if (count <= 0 || count > 64) {
            ShopService.result(buyer, false, "购买数量无效，单次最多 64 个");
            return;
        }
        MarketData data = MarketData.get(buyer.server);
        synchronized (data) {
            MarketData.Listing listing = data.listings().get(listingId);
            if (listing == null || count > listing.remainingCount()) {
                ShopService.result(buyer, false, "挂单不存在、已售出或剩余数量不足");
                MarketService.sync(buyer, 0, "");
                return;
            }
            if (listing.sellerUuid().equals(buyer.getUUID())) {
                ShopService.result(buyer, false, "不能购买自己的挂单；需要取回物品时请撤单");
                return;
            }
            long cost = (long) listing.unitPrice() * count;
            if (cost > Integer.MAX_VALUE || !PointsService.canAfford(buyer, cost)) {
                ShopService.result(buyer, false, "市场购买失败：点数不足，需要 " + cost + " 点");
                return;
            }
            ItemStack delivery = listing.delivery(count);
            Inventory inventory = buyer.getInventory();
            if (!InventoryUtil.canFit(inventory, delivery)) {
                ShopService.result(buyer, false, "市场购买失败：背包空间不足，未扣点也未移除挂单");
                return;
            }
            ServerPlayer seller = buyer.server.getPlayerList().getPlayer(listing.sellerUuid());
            int oldSellerBalance = seller == null ? 0 : PointsService.get(seller);
            long oldPending = data.pendingProceeds().getOrDefault(listing.sellerUuid(), 0L);
            if (seller != null && oldSellerBalance + cost > Integer.MAX_VALUE) {
                ShopService.result(buyer, false, "卖家余额已达上限，本次交易已取消");
                return;
            }
            if (seller == null && oldPending + cost > Integer.MAX_VALUE) {
                ShopService.result(buyer, false, "卖家待领取收入已达上限，本次交易已取消");
                return;
            }

            ItemStack[] buyerBackup = InventoryUtil.snapshot(inventory);
            int oldBuyerBalance = PointsService.get(buyer);
            boolean removed = false;
            boolean buyerCharged = false;
            try {
                // Transaction order: validate -> lock/remove listing -> charge buyer -> deliver -> seller proceeds -> setDirty.
                data.listings().remove(listingId);
                removed = true;
                if (!PointsService.deduct(buyer, cost)) throw new IllegalStateException("Buyer balance changed");
                buyerCharged = true;
                if (!InventoryUtil.insert(inventory, delivery)) throw new IllegalStateException("Delivery failed after capacity check");
                if (seller != null) {
                    if (!PointsService.add(seller, cost)) throw new IllegalStateException("Seller payout failed");
                } else {
                    data.pendingProceeds().put(listing.sellerUuid(), oldPending + cost);
                }
                if (listing.remainingCount() > count) {
                    data.listings().put(listingId, listing.withRemaining(listing.remainingCount() - count));
                }
                data.setDirty();
                syncSlots(buyer);
                ShopService.result(buyer, true, "已购买 " + count + " 个「" + delivery.getHoverName().getString() + "」，花费 " + cost + " 点");
                if (seller != null) ShopService.result(seller, true, "你的市场挂单售出 " + count + " 个物品，收入 " + cost + " 点");
            } catch (RuntimeException e) {
                if (seller != null) PointsService.set(seller, oldSellerBalance);
                if (seller == null) {
                    if (oldPending == 0) data.pendingProceeds().remove(listing.sellerUuid());
                    else data.pendingProceeds().put(listing.sellerUuid(), oldPending);
                }
                if (buyerCharged) PointsService.set(buyer, oldBuyerBalance);
                InventoryUtil.restore(inventory, buyerBackup);
                if (removed) data.listings().put(listingId, listing);
                data.setDirty();
                PointsService.sync(buyer);
                syncSlots(buyer);
                HezhujiShop.LOGGER.error("[hezhuji_shop] Market purchase failed; listing, points and delivery rolled back", e);
                ShopService.result(buyer, false, "市场购买事务失败，挂单、点数与物品均已回滚");
                return;
            }
        }
        MarketService.sync(buyer, 0, "");
        ShopService.syncOpenMenus(buyer);
    }

    public static void cancel(ServerPlayer player, UUID listingId) {
        MarketData data = MarketData.get(player.server);
        synchronized (data) {
            MarketData.Listing listing = data.listings().get(listingId);
            if (listing == null || !listing.sellerUuid().equals(player.getUUID())) {
                ShopService.result(player, false, "撤单失败：挂单不存在或不属于你");
                return;
            }
            ItemStack returned = listing.delivery(listing.remainingCount());
            Inventory inventory = player.getInventory();
            if (!InventoryUtil.canFit(inventory, returned)) {
                ShopService.result(player, false, "撤单失败：背包空间不足，托管物品仍保留在市场");
                return;
            }
            ItemStack[] backup = InventoryUtil.snapshot(inventory);
            try {
                data.listings().remove(listingId);
                if (!InventoryUtil.insert(inventory, returned)) throw new IllegalStateException("Escrow return failed");
                data.setDirty();
                syncSlots(player);
                ShopService.result(player, true, "撤单成功，托管物品已返还背包");
            } catch (RuntimeException e) {
                InventoryUtil.restore(inventory, backup);
                data.listings().put(listingId, listing);
                data.setDirty();
                syncSlots(player);
                ShopService.result(player, false, "撤单返还失败，挂单与背包已回滚");
                return;
            }
        }
        MarketService.sync(player, 0, "");
        ShopService.syncOpenMenus(player);
    }

    public static void claimPending(ServerPlayer player) {
        MarketData data = MarketData.get(player.server);
        synchronized (data) {
            long pending = data.pendingProceeds().getOrDefault(player.getUUID(), 0L);
            if (pending <= 0) return;
            int room = Integer.MAX_VALUE - PointsService.get(player);
            int claim = (int) Math.min(room, pending);
            if (claim > 0 && PointsService.add(player, claim)) {
                long left = pending - claim;
                if (left == 0) data.pendingProceeds().remove(player.getUUID());
                else data.pendingProceeds().put(player.getUUID(), left);
                data.setDirty();
                ShopService.result(player, true, "已领取离线期间的市场收入：" + claim + " 点" + (left > 0 ? "，剩余 " + left + " 点待领取" : ""));
            }
        }
    }

    public static void sync(ServerPlayer player, int requestedPage, String filter) {
        if (!(player.containerMenu instanceof ShopMenu menu)) return;
        MarketData data = MarketData.get(player.server);
        String safeFilter = filter == null ? "" : filter.toLowerCase(Locale.ROOT).trim();
        List<ShopPackets.MarketEntry> all = new ArrayList<>();
        synchronized (data) {
            List<MarketData.Listing> sorted = data.listings().values().stream()
                    .sorted(Comparator.comparingLong(MarketData.Listing::createdAt)).toList();
            for (MarketData.Listing listing : sorted) {
                if (!matches(listing, safeFilter)) continue;
                all.add(new ShopPackets.MarketEntry(listing.listingId(), listing.sellerUuid(), listing.sellerName(),
                        listing.stack(), listing.unitPrice(), listing.remainingCount()));
            }
        }
        int totalPages = Math.max(1, (all.size() + ShopService.PAGE_SIZE - 1) / ShopService.PAGE_SIZE);
        int page = Math.max(0, Math.min(requestedPage, totalPages - 1));
        int from = page * ShopService.PAGE_SIZE;
        int to = Math.min(all.size(), from + ShopService.PAGE_SIZE);
        menu.marketState(page, safeFilter);
        PacketDistributor.sendToPlayer(player, new ShopPackets.MarketSync(page, totalPages, all.subList(from, to)));
    }

    private static boolean matches(MarketData.Listing listing, String filter) {
        if (filter.isEmpty()) return true;
        String id = BuiltInRegistries.ITEM.getKey(listing.stack().getItem()).toString();
        return id.toLowerCase(Locale.ROOT).contains(filter)
                || listing.stack().getHoverName().getString().toLowerCase(Locale.ROOT).contains(filter)
                || listing.sellerName().toLowerCase(Locale.ROOT).contains(filter);
    }

    private static void syncSlots(ServerPlayer player) {
        player.getInventory().setChanged();
        player.containerMenu.broadcastChanges();
        player.inventoryMenu.broadcastChanges();
    }
}
