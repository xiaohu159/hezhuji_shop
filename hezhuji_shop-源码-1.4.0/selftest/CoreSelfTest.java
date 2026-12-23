package selftest;

import com.google.gson.JsonObject;
import com.hezhuji.shop.CreativeCategories;
import com.hezhuji.shop.InventoryUtil;
import com.hezhuji.shop.ItemVariants;
import com.hezhuji.shop.PointsCoinItem;
import com.hezhuji.shop.PriceEntry;
import com.hezhuji.shop.ShopClickType;
import com.hezhuji.shop.ShopMenu;
import com.hezhuji.shop.ShopService;
import com.hezhuji.shop.config.ShopConfigManager;
import com.hezhuji.shop.market.MarketData;
import com.hezhuji.shop.network.ShopPackets;
import com.mojang.serialization.Codec;
import net.minecraft.SharedConstants;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.component.CustomData;
import io.netty.buffer.Unpooled;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class CoreSelfTest {
    public static void main(String[] args) {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();

        check(ShopClickType.fromId(0).requestedAmount(64, 64) == 1, "left click must request one");
        check(ShopClickType.fromId(1).requestedAmount(64, 64) == 16, "right click must request sixteen");
        check(ShopClickType.fromId(2).requestedAmount(20, 64) == 20, "shift must cap at available count");
        check(ShopClickType.fromId(2).requestedAmount(64, 16) == 16, "shift must cap at item max stack");
        check(PointsCoinItem.rewardPoints(1) == 100L && PointsCoinItem.rewardPoints(64) == 6400L,
                "one coin must grant 100 and a full stack must grant 6400 points");
        check(PointsCoinItem.rewardPoints(0) == 0L && PointsCoinItem.rewardPoints(-1) == 0L,
                "empty or invalid coin counts must never grant points");
        check(PointsCoinItem.rewardPoints(Integer.MAX_VALUE) == 214748364700L,
                "coin reward arithmetic must use long and never overflow at multiplication");
        check(ShopMenu.toInventorySlot(0) == 9 && ShopMenu.toInventorySlot(26) == 35,
                "menu main inventory must map to inventory 9..35");
        check(ShopMenu.toInventorySlot(27) == 0 && ShopMenu.toInventorySlot(35) == 8,
                "menu hotbar must map to inventory 0..8");
        check(ShopMenu.toInventorySlot(-1) == -1 && ShopMenu.toInventorySlot(36) == -1,
                "out-of-range menu slots must be rejected");

        JsonObject priceJson = new JsonObject();
        priceJson.addProperty("buyPrice", 12);
        priceJson.addProperty("sellPrice", 4);
        PriceEntry price = PriceEntry.fromJson(priceJson);
        check(price.enabled() && price.buyPrice() == 12 && price.sellPrice() == 4, "price defaults enabled");
        PriceEntry disabled = new PriceEntry(price.buyPrice(), price.sellPrice(), false);
        check(!disabled.enabled() && disabled.buyPrice() == 12, "unlist must preserve prices");
        PriceEntry relisted = new PriceEntry(20, 10, true);
        check(relisted.enabled() && relisted.buyPrice() == 20 && relisted.sellPrice() == 10,
                "relisting must write the edited prices and restore enabled=true");

        ItemStack oakSource = new ItemStack(Items.OAK_LOG, 64);
        ShopService.SaleLine oakLine = new ShopService.SaleLine(9, oakSource, 64, 1);
        ShopService.SaleLine carrotLine = new ShopService.SaleLine(10, new ItemStack(Items.CARROT, 32), 32, 2);
        oakSource.shrink(64);
        check(oakSource.isEmpty() && oakLine.displayStack().is(Items.OAK_LOG)
                        && oakLine.displayStack().getHoverName().getString().equals(new ItemStack(Items.OAK_LOG).getHoverName().getString()),
                "sale messages must use the pre-sale item snapshot instead of the emptied air stack");
        check(oakLine.subtotal() == 64L && carrotLine.subtotal() == 64L
                        && oakLine.subtotal() + carrotLine.subtotal() == 128L,
                "batch sale must price each item separately: 64 oak x 1 + 32 carrots x 2 = 128");
        check(ShopService.saleSubtotal(64, Integer.MAX_VALUE) == 64L * Integer.MAX_VALUE,
                "batch subtotal arithmetic must use long before summing");

        ShopConfigManager.Blacklist blacklist = new ShopConfigManager.Blacklist(List.of(
                "namespace:example", "minecraft:oak_*", "regex:tacz:.*ammo.*", "minecraft:bedrock"));
        check(blacklist.test(ResourceLocation.fromNamespaceAndPath("example", "anything")), "namespace rule");
        check(blacklist.test(ResourceLocation.parse("minecraft:oak_log")), "wildcard rule");
        check(blacklist.test(ResourceLocation.fromNamespaceAndPath("tacz", "ammo_box")), "regex rule");
        check(blacklist.test(ResourceLocation.parse("minecraft:bedrock")), "exact rule");
        check(!blacklist.test(ResourceLocation.parse("minecraft:wheat")), "unrelated item must remain recognized");

        Inventory inventory = new Inventory(null);
        ItemStack wheat = new ItemStack(Items.WHEAT, 64);
        check(InventoryUtil.canFit(inventory, wheat), "empty inventory capacity");
        check(InventoryUtil.insert(inventory, wheat), "empty inventory insertion");
        check(inventory.getItem(0).getCount() == 64, "inserted count");
        ItemStack[] snapshot = InventoryUtil.snapshot(inventory);
        inventory.setItem(0, ItemStack.EMPTY);
        InventoryUtil.restore(inventory, snapshot);
        check(inventory.getItem(0).getCount() == 64 && inventory.getItem(0).is(Items.WHEAT), "snapshot rollback");
        for (int i = 0; i < 36; i++) inventory.setItem(i, new ItemStack(Items.STONE, 64));
        check(!InventoryUtil.canFit(inventory, new ItemStack(Items.WHEAT, 1)), "full inventory must reject purchase");
        inventory.setItem(0, new ItemStack(Items.WHEAT, 63));
        check(InventoryUtil.canFit(inventory, new ItemStack(Items.WHEAT, 1)), "partial stack capacity");
        check(!InventoryUtil.canFit(inventory, new ItemStack(Items.WHEAT, 2)), "partial stack overflow rejection");

        ItemStack qualityFood = new ItemStack(Items.APPLE);
        CompoundTag qualityTag = new CompoundTag();
        qualityTag.putString("quality", "Excellent");
        qualityFood.set(DataComponents.CUSTOM_DATA, CustomData.of(qualityTag));
        check(qualityFood.is(Items.APPLE) && !ItemStack.isSameItemSameComponents(new ItemStack(Items.APPLE), qualityFood),
                "quality components must not change the base item ID used for selling");
        CreativeCategories.Category foodCategory = new CreativeCategories.Category("test:food",
                Component.literal("Food"), new ItemStack(Items.APPLE), Set.of(Items.APPLE, Items.BREAD));
        check(foodCategory.items().contains(qualityFood.getItem()),
                "creative category filtering must include quality-bearing variants of a listed item");
        ItemStack completeDisplay = CreativeCategories.displayStack(Map.of(Items.APPLE, qualityFood), Items.APPLE);
        check(ItemStack.isSameItemSameComponents(qualityFood, completeDisplay),
                "catalog display and purchase templates must preserve all mod data components");
        completeDisplay.setCount(7);
        check(qualityFood.getCount() == 1, "display template copies must not mutate creative-tab stacks");
        check(CreativeCategories.displayStack(Map.of(), Items.BREAD).is(Items.BREAD),
                "items without a creative example must still have a safe base-item fallback");
        RegistryAccess.Frozen registries = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
        String plainVariantKey = ItemVariants.variantKey(registries, new ItemStack(Items.APPLE));
        String qualityVariantKey = ItemVariants.variantKey(registries, qualityFood);
        check(!plainVariantKey.equals(qualityVariantKey) && qualityVariantKey.length() == 64,
                "same-ID items with different components must receive different variant keys");
        check(qualityVariantKey.equals(ItemVariants.variantKey(registries, qualityFood.copyWithCount(64))),
                "variant identity must be count-independent so stack size never changes the selected gun");
        RegistryFriendlyByteBuf catalogBuffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), registries);
        try {
            ShopPackets.CatalogSync outgoing = new ShopPackets.CatalogSync(3, 0, 1, List.of(
                    new ShopPackets.CatalogEntry("minecraft:apple", qualityVariantKey, qualityFood, 10, 5, true, "listed"),
                    new ShopPackets.CatalogEntry("minecraft:apple", plainVariantKey, new ItemStack(Items.APPLE), 10, 5, true, "listed"),
                    new ShopPackets.CatalogEntry("missing:item", "", ItemStack.EMPTY, 0, 0, false, "invalid")));
            ShopPackets.CatalogSync.CODEC.encode(catalogBuffer, outgoing);
            ShopPackets.CatalogSync decoded = ShopPackets.CatalogSync.CODEC.decode(catalogBuffer);
            check(ItemStack.isSameItemSameComponents(qualityFood, decoded.entries().get(0).displayStack()),
                    "catalog network codec must preserve complete mod/component-driven display stacks");
            check(decoded.entries().size() == 3 && !decoded.entries().get(0).variantKey().equals(decoded.entries().get(1).variantKey()),
                    "catalog sync must retain separate rows for same-ID component variants");
            check(decoded.entries().get(2).displayStack().isEmpty(),
                    "invalid catalog entries must support an empty display stack without breaking the page");
        } finally {
            catalogBuffer.release();
        }

        RegistryFriendlyByteBuf batchBuffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), registries);
        try {
            ShopPackets.BatchSellItem.CODEC.encode(batchBuffer, new ShopPackets.BatchSellItem(List.of(0, 26, 27, 35)));
            ShopPackets.BatchSellItem decodedBatch = ShopPackets.BatchSellItem.CODEC.decode(batchBuffer);
            check(decodedBatch.slots().equals(List.of(0, 26, 27, 35)),
                    "batch sale protocol must retain every selected main-inventory and hotbar slot");
        } finally {
            batchBuffer.release();
        }

        IntTag encoded = (IntTag) Codec.INT.encodeStart(NbtOps.INSTANCE, 123456).getOrThrow();
        check(encoded.getAsInt() == 123456, "points codec must encode a flat IntTag");

        ItemStack plain = new ItemStack(Items.DIAMOND_SWORD);
        ItemStack named = plain.copy();
        named.set(DataComponents.CUSTOM_NAME, Component.literal("禾筑测试剑"));
        check(!ItemStack.isSameItemSameComponents(plain, named), "different components must remain distinct goods");
        UUID id = UUID.randomUUID();
        UUID seller = UUID.randomUUID();
        MarketData.Listing a = new MarketData.Listing(id, seller, "tester", plain, 10, 1, 1L);
        MarketData.Listing b = new MarketData.Listing(UUID.randomUUID(), seller, "tester", named, 10, 1, 2L);
        check(!a.listingId().equals(b.listingId()), "listings must use unique server UUIDs");
        check(a.delivery(1).getCount() == 1 && b.stack().has(DataComponents.CUSTOM_NAME), "full stack components retained");

        System.out.println("CORE_SELFTEST_PASS: slot mapping, quality-component identity, clicks, prices, blacklist, inventory rollback, flat IntTag, market component isolation");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
