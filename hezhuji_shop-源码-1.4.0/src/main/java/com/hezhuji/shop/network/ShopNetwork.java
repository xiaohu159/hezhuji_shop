package com.hezhuji.shop.network;

import com.hezhuji.shop.HezhujiShop;
import com.hezhuji.shop.ShopClickType;
import com.hezhuji.shop.ShopMenu;
import com.hezhuji.shop.ShopService;
import com.hezhuji.shop.client.ShopClientState;
import com.hezhuji.shop.market.MarketService;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import java.util.function.Consumer;

public final class ShopNetwork {
    private ShopNetwork() {
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar r = event.registrar("5");

        r.playToClient(ShopPackets.BalanceSync.TYPE, ShopPackets.BalanceSync.CODEC, (p, c) ->
                c.enqueueWork(() -> client(() -> ShopClientState.handleBalance(p))));
        r.playToClient(ShopPackets.OperationResult.TYPE, ShopPackets.OperationResult.CODEC, (p, c) ->
                c.enqueueWork(() -> client(() -> ShopClientState.handleResult(p))));
        r.playToClient(ShopPackets.CatalogSync.TYPE, ShopPackets.CatalogSync.CODEC, (p, c) ->
                c.enqueueWork(() -> client(() -> ShopClientState.handleCatalog(p))));
        r.playToClient(ShopPackets.MarketSync.TYPE, ShopPackets.MarketSync.CODEC, (p, c) ->
                c.enqueueWork(() -> client(() -> ShopClientState.handleMarket(p))));

        r.playToServer(ShopPackets.OpenShop.TYPE, ShopPackets.OpenShop.CODEC, (p, c) -> server(c, ShopService::open));
        r.playToServer(ShopPackets.CloseShop.TYPE, ShopPackets.CloseShop.CODEC, (p, c) -> server(c, player -> {
            if (hasShopMenu(player)) player.closeContainer();
        }));
        r.playToServer(ShopPackets.SellItem.TYPE, ShopPackets.SellItem.CODEC, (p, c) -> server(c, player -> {
            if (hasShopMenu(player) && validClick(p.clickType())) {
                ShopService.sell(player, p.slotIndex(), ShopClickType.fromId(p.clickType()));
            }
        }));
        r.playToServer(ShopPackets.BatchSellItem.TYPE, ShopPackets.BatchSellItem.CODEC, (p, c) -> server(c, player -> {
            if (hasShopMenu(player)) ShopService.batchSell(player, p.slots());
        }));
        r.playToServer(ShopPackets.BuyItem.TYPE, ShopPackets.BuyItem.CODEC, (p, c) -> server(c, player -> {
            if (hasShopMenu(player) && validClick(p.clickType())) {
                ShopService.buy(player, p.itemId(), p.variantKey(), ShopClickType.fromId(p.clickType()));
            }
        }));
        r.playToServer(ShopPackets.CatalogRequest.TYPE, ShopPackets.CatalogRequest.CODEC, (p, c) -> server(c, player -> {
            if (hasShopMenu(player)) ShopService.syncCatalog(player, p.view(), p.page(), p.filter(), p.category());
        }));
        r.playToServer(ShopPackets.MarketRequest.TYPE, ShopPackets.MarketRequest.CODEC, (p, c) -> server(c, player -> {
            if (hasShopMenu(player)) MarketService.sync(player, p.page(), p.filter());
        }));
        r.playToServer(ShopPackets.MarketCreate.TYPE, ShopPackets.MarketCreate.CODEC, (p, c) -> server(c, player -> {
            if (hasShopMenu(player)) MarketService.create(player, p.slotIndex(), p.unitPrice(), p.count());
        }));
        r.playToServer(ShopPackets.MarketBuy.TYPE, ShopPackets.MarketBuy.CODEC, (p, c) -> server(c, player -> {
            if (hasShopMenu(player)) MarketService.buy(player, p.listingId(), p.count());
        }));
        r.playToServer(ShopPackets.MarketCancel.TYPE, ShopPackets.MarketCancel.CODEC, (p, c) -> server(c, player -> {
            if (hasShopMenu(player)) MarketService.cancel(player, p.listingId());
        }));

        r.playToServer(ShopPackets.AdminList.TYPE, ShopPackets.AdminList.CODEC, (p, c) -> server(c, player -> {
            if (admin(player, "admin_list") && hasShopMenu(player)) {
                ShopService.adminList(player, p.itemId(), p.buyPrice(), p.sellPrice());
            }
        }));
        r.playToServer(ShopPackets.AdminSetPrice.TYPE, ShopPackets.AdminSetPrice.CODEC, (p, c) -> server(c, player -> {
            if (admin(player, "admin_setprice") && hasShopMenu(player)) {
                ShopService.adminSetPrice(player, p.itemId(), p.buyPrice(), p.sellPrice());
            }
        }));
        r.playToServer(ShopPackets.AdminUnlist.TYPE, ShopPackets.AdminUnlist.CODEC, (p, c) -> server(c, player -> {
            if (admin(player, "admin_unlist") && hasShopMenu(player)) {
                ShopService.adminUnlist(player, p.itemId());
            }
        }));
        r.playToServer(ShopPackets.AdminReload.TYPE, ShopPackets.AdminReload.CODEC, (p, c) -> server(c, player -> {
            if (admin(player, "admin_reload") && hasShopMenu(player)) {
                ShopService.adminReload(player);
            }
        }));
    }

    private static void client(Runnable action) {
        if (FMLEnvironment.dist == Dist.CLIENT) action.run();
    }

    private static void server(IPayloadContext context, Consumer<ServerPlayer> action) {
        if (context.player() instanceof ServerPlayer player) {
            context.enqueueWork(() -> action.accept(player));
        }
    }

    private static boolean hasShopMenu(ServerPlayer player) {
        return player.containerMenu instanceof ShopMenu;
    }

    private static boolean validClick(int click) {
        return click >= 0 && click <= 2;
    }

    private static boolean admin(ServerPlayer player, String operation) {
        if (player.hasPermissions(3)) {
            return true;
        }
        HezhujiShop.LOGGER.warn("[hezhuji_shop] Rejected forged/insufficient-permission payload {} from {}", operation, player.getGameProfile().getName());
        ShopService.result(player, false, "权限不足：此管理操作需要服务端权限等级 3");
        return false;
    }
}
