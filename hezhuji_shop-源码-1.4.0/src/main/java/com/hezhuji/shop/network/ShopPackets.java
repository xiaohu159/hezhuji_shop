package com.hezhuji.shop.network;

import com.hezhuji.shop.HezhujiShop;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public final class ShopPackets {
    private ShopPackets() {
    }

    private static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> payloadType(String path) {
        return new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(HezhujiShop.MODID, path));
    }

    private static void string(RegistryFriendlyByteBuf buf, String value, int max) {
        buf.writeUtf(value, max);
    }

    private static int listSize(RegistryFriendlyByteBuf buf) {
        int size = buf.readVarInt();
        if (size < 0 || size > 256) throw new IllegalArgumentException("Invalid shop list size: " + size);
        return size;
    }

    public record BalanceSync(int balance) implements CustomPacketPayload {
        public static final Type<BalanceSync> TYPE = payloadType("balance_sync");
        public static final StreamCodec<RegistryFriendlyByteBuf, BalanceSync> CODEC = StreamCodec.of(
                (b, p) -> b.writeVarInt(Math.max(0, p.balance)), b -> new BalanceSync(b.readVarInt()));
        @Override public Type<BalanceSync> type() { return TYPE; }
    }

    public record OperationResult(boolean success, String message) implements CustomPacketPayload {
        public static final Type<OperationResult> TYPE = payloadType("operation_result");
        public static final StreamCodec<RegistryFriendlyByteBuf, OperationResult> CODEC = StreamCodec.of(
                (b, p) -> { b.writeBoolean(p.success); string(b, p.message, 512); },
                b -> new OperationResult(b.readBoolean(), b.readUtf(512)));
        @Override public Type<OperationResult> type() { return TYPE; }
    }

    public record CatalogEntry(String itemId, String variantKey, ItemStack displayStack, int buyPrice, int sellPrice,
                               boolean enabled, String status) {
        public CatalogEntry {
            displayStack = displayStack.copy();
        }
    }

    public record CatalogSync(int view, int page, int totalPages, List<CatalogEntry> entries) implements CustomPacketPayload {
        public static final Type<CatalogSync> TYPE = payloadType("catalog_sync");
        public static final StreamCodec<RegistryFriendlyByteBuf, CatalogSync> CODEC = StreamCodec.of(
                (b, p) -> {
                    b.writeVarInt(p.view); b.writeVarInt(p.page); b.writeVarInt(p.totalPages); b.writeVarInt(p.entries.size());
                    for (CatalogEntry e : p.entries) {
                        string(b, e.itemId, 256); string(b, e.variantKey, 64);
                        ItemStack.OPTIONAL_STREAM_CODEC.encode(b, e.displayStack);
                        b.writeVarInt(e.buyPrice); b.writeVarInt(e.sellPrice);
                        b.writeBoolean(e.enabled); string(b, e.status, 32);
                    }
                }, b -> {
                    int view = b.readVarInt(); int page = b.readVarInt(); int total = b.readVarInt(); int size = listSize(b);
                    List<CatalogEntry> entries = new ArrayList<>(size);
                    for (int i = 0; i < size; i++) {
                        String itemId = b.readUtf(256);
                        String variantKey = b.readUtf(64);
                        ItemStack displayStack = ItemStack.OPTIONAL_STREAM_CODEC.decode(b);
                        entries.add(new CatalogEntry(itemId, variantKey, displayStack, b.readVarInt(), b.readVarInt(), b.readBoolean(), b.readUtf(32)));
                    }
                    return new CatalogSync(view, page, total, entries);
                });
        public CatalogSync { entries = List.copyOf(entries); }
        @Override public Type<CatalogSync> type() { return TYPE; }
    }

    public record MarketEntry(UUID listingId, UUID sellerUuid, String sellerName, ItemStack stack,
                              int unitPrice, int remainingCount) {
        public MarketEntry {
            stack = stack.copy();
        }
    }

    public record MarketSync(int page, int totalPages, List<MarketEntry> entries) implements CustomPacketPayload {
        public static final Type<MarketSync> TYPE = payloadType("market_sync");
        public static final StreamCodec<RegistryFriendlyByteBuf, MarketSync> CODEC = StreamCodec.of(
                (b, p) -> {
                    b.writeVarInt(p.page); b.writeVarInt(p.totalPages); b.writeVarInt(p.entries.size());
                    for (MarketEntry e : p.entries) {
                        b.writeUUID(e.listingId); b.writeUUID(e.sellerUuid); string(b, e.sellerName, 64);
                        ItemStack.STREAM_CODEC.encode(b, e.stack); b.writeVarInt(e.unitPrice); b.writeVarInt(e.remainingCount);
                    }
                }, b -> {
                    int page = b.readVarInt(); int total = b.readVarInt(); int size = listSize(b);
                    List<MarketEntry> entries = new ArrayList<>(size);
                    for (int i = 0; i < size; i++) {
                        UUID id = b.readUUID(); UUID seller = b.readUUID(); String name = b.readUtf(64);
                        ItemStack stack = ItemStack.STREAM_CODEC.decode(b);
                        entries.add(new MarketEntry(id, seller, name, stack, b.readVarInt(), b.readVarInt()));
                    }
                    return new MarketSync(page, total, entries);
                });
        public MarketSync { entries = List.copyOf(entries); }
        @Override public Type<MarketSync> type() { return TYPE; }
    }

    public record OpenShop() implements CustomPacketPayload {
        public static final Type<OpenShop> TYPE = payloadType("open_shop");
        public static final StreamCodec<RegistryFriendlyByteBuf, OpenShop> CODEC = StreamCodec.unit(new OpenShop());
        @Override public Type<OpenShop> type() { return TYPE; }
    }

    public record CloseShop() implements CustomPacketPayload {
        public static final Type<CloseShop> TYPE = payloadType("close_shop");
        public static final StreamCodec<RegistryFriendlyByteBuf, CloseShop> CODEC = StreamCodec.unit(new CloseShop());
        @Override public Type<CloseShop> type() { return TYPE; }
    }

    public record SellItem(int slotIndex, int clickType) implements CustomPacketPayload {
        public static final Type<SellItem> TYPE = payloadType("sell_item");
        public static final StreamCodec<RegistryFriendlyByteBuf, SellItem> CODEC = StreamCodec.of(
                (b, p) -> { b.writeVarInt(p.slotIndex); b.writeByte(p.clickType); },
                b -> new SellItem(b.readVarInt(), b.readByte()));
        @Override public Type<SellItem> type() { return TYPE; }
    }

    public record BatchSellItem(List<Integer> slots) implements CustomPacketPayload {
        public static final Type<BatchSellItem> TYPE = payloadType("batch_sell_item");
        public static final StreamCodec<RegistryFriendlyByteBuf, BatchSellItem> CODEC = StreamCodec.of(
                (b, p) -> {
                    b.writeVarInt(p.slots.size());
                    for (int slot : p.slots) b.writeVarInt(slot);
                }, b -> {
                    int size = b.readVarInt();
                    if (size < 0 || size > 36) throw new IllegalArgumentException("Invalid batch sale size: " + size);
                    List<Integer> slots = new ArrayList<>(size);
                    for (int i = 0; i < size; i++) slots.add(b.readVarInt());
                    return new BatchSellItem(slots);
                });
        public BatchSellItem { slots = List.copyOf(slots); }
        @Override public Type<BatchSellItem> type() { return TYPE; }
    }

    public record BuyItem(String itemId, String variantKey, int clickType) implements CustomPacketPayload {
        public static final Type<BuyItem> TYPE = payloadType("buy_item");
        public static final StreamCodec<RegistryFriendlyByteBuf, BuyItem> CODEC = StreamCodec.of(
                (b, p) -> { string(b, p.itemId, 256); string(b, p.variantKey, 64); b.writeByte(p.clickType); },
                b -> new BuyItem(b.readUtf(256), b.readUtf(64), b.readByte()));
        @Override public Type<BuyItem> type() { return TYPE; }
    }

    public record CatalogRequest(int view, int page, String filter, String category) implements CustomPacketPayload {
        public static final Type<CatalogRequest> TYPE = payloadType("catalog_request");
        public static final StreamCodec<RegistryFriendlyByteBuf, CatalogRequest> CODEC = StreamCodec.of(
                (b, p) -> {
                    b.writeVarInt(p.view); b.writeVarInt(p.page);
                    string(b, p.filter, 64); string(b, p.category, 256);
                },
                b -> new CatalogRequest(b.readVarInt(), b.readVarInt(), b.readUtf(64), b.readUtf(256)));
        @Override public Type<CatalogRequest> type() { return TYPE; }
    }

    public record MarketCreate(int slotIndex, int unitPrice, int count) implements CustomPacketPayload {
        public static final Type<MarketCreate> TYPE = payloadType("market_create");
        public static final StreamCodec<RegistryFriendlyByteBuf, MarketCreate> CODEC = StreamCodec.of(
                (b, p) -> { b.writeVarInt(p.slotIndex); b.writeVarInt(p.unitPrice); b.writeVarInt(p.count); },
                b -> new MarketCreate(b.readVarInt(), b.readVarInt(), b.readVarInt()));
        @Override public Type<MarketCreate> type() { return TYPE; }
    }

    public record MarketBuy(UUID listingId, int count) implements CustomPacketPayload {
        public static final Type<MarketBuy> TYPE = payloadType("market_buy");
        public static final StreamCodec<RegistryFriendlyByteBuf, MarketBuy> CODEC = StreamCodec.of(
                (b, p) -> { b.writeUUID(p.listingId); b.writeVarInt(p.count); },
                b -> new MarketBuy(b.readUUID(), b.readVarInt()));
        @Override public Type<MarketBuy> type() { return TYPE; }
    }

    public record MarketCancel(UUID listingId) implements CustomPacketPayload {
        public static final Type<MarketCancel> TYPE = payloadType("market_cancel");
        public static final StreamCodec<RegistryFriendlyByteBuf, MarketCancel> CODEC = StreamCodec.of(
                (b, p) -> b.writeUUID(p.listingId), b -> new MarketCancel(b.readUUID()));
        @Override public Type<MarketCancel> type() { return TYPE; }
    }

    public record MarketRequest(int page, String filter) implements CustomPacketPayload {
        public static final Type<MarketRequest> TYPE = payloadType("market_request");
        public static final StreamCodec<RegistryFriendlyByteBuf, MarketRequest> CODEC = StreamCodec.of(
                (b, p) -> { b.writeVarInt(p.page); string(b, p.filter, 64); },
                b -> new MarketRequest(b.readVarInt(), b.readUtf(64)));
        @Override public Type<MarketRequest> type() { return TYPE; }
    }

    public record AdminList(String itemId, int buyPrice, int sellPrice) implements CustomPacketPayload {
        public static final Type<AdminList> TYPE = payloadType("admin_list");
        public static final StreamCodec<RegistryFriendlyByteBuf, AdminList> CODEC = StreamCodec.of(
                (b, p) -> { string(b, p.itemId, 256); b.writeVarInt(p.buyPrice); b.writeVarInt(p.sellPrice); },
                b -> new AdminList(b.readUtf(256), b.readVarInt(), b.readVarInt()));
        @Override public Type<AdminList> type() { return TYPE; }
    }

    public record AdminSetPrice(String itemId, int buyPrice, int sellPrice) implements CustomPacketPayload {
        public static final Type<AdminSetPrice> TYPE = payloadType("admin_setprice");
        public static final StreamCodec<RegistryFriendlyByteBuf, AdminSetPrice> CODEC = StreamCodec.of(
                (b, p) -> { string(b, p.itemId, 256); b.writeVarInt(p.buyPrice); b.writeVarInt(p.sellPrice); },
                b -> new AdminSetPrice(b.readUtf(256), b.readVarInt(), b.readVarInt()));
        @Override public Type<AdminSetPrice> type() { return TYPE; }
    }

    public record AdminUnlist(String itemId) implements CustomPacketPayload {
        public static final Type<AdminUnlist> TYPE = payloadType("admin_unlist");
        public static final StreamCodec<RegistryFriendlyByteBuf, AdminUnlist> CODEC = StreamCodec.of(
                (b, p) -> string(b, p.itemId, 256), b -> new AdminUnlist(b.readUtf(256)));
        @Override public Type<AdminUnlist> type() { return TYPE; }
    }

    public record AdminReload() implements CustomPacketPayload {
        public static final Type<AdminReload> TYPE = payloadType("admin_reload");
        public static final StreamCodec<RegistryFriendlyByteBuf, AdminReload> CODEC = StreamCodec.unit(new AdminReload());
        @Override public Type<AdminReload> type() { return TYPE; }
    }
}
