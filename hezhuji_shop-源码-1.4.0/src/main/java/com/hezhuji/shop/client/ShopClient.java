package com.hezhuji.shop.client;

import com.hezhuji.shop.HezhujiShop;
import com.hezhuji.shop.ModRegistries;
import com.hezhuji.shop.network.ShopPackets;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

@Mod(value = HezhujiShop.MODID, dist = Dist.CLIENT)
public final class ShopClient {
    public static final KeyMapping OPEN_SHOP = new KeyMapping(
            "key.hezhuji_shop.open_shop", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_V, "key.categories.hezhuji_shop");

    public ShopClient(IEventBus modBus) {
        modBus.addListener(this::registerKeys);
        modBus.addListener(this::registerScreens);
        NeoForge.EVENT_BUS.addListener(this::clientTick);
    }

    private void registerKeys(RegisterKeyMappingsEvent event) {
        event.register(OPEN_SHOP);
    }

    private void registerScreens(RegisterMenuScreensEvent event) {
        event.register(ModRegistries.SHOP_MENU.get(), ShopScreen::new);
    }

    private void clientTick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player != null) ShopClientState.mirrorPointsTo(minecraft.player);
        if (minecraft.player == null || minecraft.screen != null || minecraft.getConnection() == null) return;
        while (OPEN_SHOP.consumeClick()) {
            PacketDistributor.sendToServer(new ShopPackets.OpenShop());
        }
    }
}
