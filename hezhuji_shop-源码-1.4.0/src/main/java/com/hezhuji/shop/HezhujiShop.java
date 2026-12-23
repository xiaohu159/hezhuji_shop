package com.hezhuji.shop;

import com.hezhuji.shop.config.ShopConfigManager;
import com.hezhuji.shop.market.MarketService;
import com.hezhuji.shop.network.ShopNetwork;
import com.mojang.logging.LogUtils;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import org.slf4j.Logger;

@Mod(HezhujiShop.MODID)
public final class HezhujiShop {
    public static final String MODID = "hezhuji_shop";
    public static final Logger LOGGER = LogUtils.getLogger();

    public HezhujiShop(IEventBus modBus) {
        ModRegistries.register(modBus);
        modBus.addListener(ShopNetwork::register);
        modBus.addListener(this::buildCreativeTabs);
        NeoForge.EVENT_BUS.addListener(this::serverAboutToStart);
        NeoForge.EVENT_BUS.addListener(this::serverStopped);
        NeoForge.EVENT_BUS.addListener(this::registerCommands);
        NeoForge.EVENT_BUS.addListener(this::addReloadListener);
        NeoForge.EVENT_BUS.addListener(this::playerLoggedIn);
    }

    private void buildCreativeTabs(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey().location().equals(ResourceLocation.withDefaultNamespace("tools_and_utilities"))) {
            event.accept(new ItemStack(ModRegistries.MARIO_COIN.get()), CreativeModeTab.TabVisibility.PARENT_AND_SEARCH_TABS);
        }
    }

    private void serverAboutToStart(ServerAboutToStartEvent event) {
        ShopConfigManager.startServer(event.getServer());
    }

    private void serverStopped(ServerStoppedEvent event) {
        ShopConfigManager.stopServer(event.getServer());
    }

    private void registerCommands(RegisterCommandsEvent event) {
        ShopCommands.register(event.getDispatcher());
    }

    private void addReloadListener(AddReloadListenerEvent event) {
        event.addListener(ShopConfigManager.createReloadListener());
    }

    private void playerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            MarketService.claimPending(player);
            PointsService.sync(player);
        }
    }

    public static MinecraftServer currentServer() {
        return ShopConfigManager.server();
    }

    public static void openShop(ServerPlayer player) {
        ShopService.open(player);
    }
}
