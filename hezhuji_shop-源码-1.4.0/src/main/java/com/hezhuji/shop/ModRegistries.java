package com.hezhuji.shop;

import com.mojang.serialization.Codec;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.Item;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

public final class ModRegistries {
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(HezhujiShop.MODID);
    public static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(net.minecraft.core.registries.Registries.MENU, HezhujiShop.MODID);
    public static final DeferredRegister<AttachmentType<?>> ATTACHMENTS = DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, HezhujiShop.MODID);

    public static final DeferredItem<Item> MARIO_COIN = ITEMS.registerItem("mario_coin", PointsCoinItem::new,
            new Item.Properties().stacksTo(64));
    public static final DeferredHolder<MenuType<?>, MenuType<ShopMenu>> SHOP_MENU =
            MENUS.register("shop", () -> IMenuTypeExtension.create((id, inventory, buffer) -> new ShopMenu(id, inventory)));
    public static final DeferredHolder<AttachmentType<?>, AttachmentType<Integer>> POINTS =
            ATTACHMENTS.register("points", () -> AttachmentType.builder(() -> 0)
                    .serialize(Codec.INT)
                    .copyOnDeath()
                    .build());

    private ModRegistries() {
    }

    public static void register(IEventBus bus) {
        ITEMS.register(bus);
        MENUS.register(bus);
        ATTACHMENTS.register(bus);
    }
}
