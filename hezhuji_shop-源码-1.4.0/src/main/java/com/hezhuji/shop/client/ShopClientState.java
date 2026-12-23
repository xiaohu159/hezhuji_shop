package com.hezhuji.shop.client;

import com.hezhuji.shop.network.ShopPackets;
import com.hezhuji.shop.ModRegistries;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;

import java.util.List;

public final class ShopClientState {
    private static int balance;
    private static int catalogView;
    private static int catalogPage;
    private static int catalogTotalPages = 1;
    private static List<ShopPackets.CatalogEntry> catalog = List.of();
    private static int marketPage;
    private static int marketTotalPages = 1;
    private static List<ShopPackets.MarketEntry> market = List.of();
    private static String lastMessage = "";
    private static boolean lastSuccess = true;
    private static long resultTime;

    private ShopClientState() {
    }

    public static void handleBalance(ShopPackets.BalanceSync packet) {
        balance = Math.max(0, packet.balance());
        LocalPlayer player = Minecraft.getInstance().player;
        if (player != null) mirrorPointsTo(player);
    }

    /** Client-only mirror for Stardew HUD's player-NBT reader; never writes back to the server. */
    public static void mirrorPointsTo(LocalPlayer player) {
        if (player.getData(ModRegistries.POINTS) != balance) {
            player.setData(ModRegistries.POINTS, balance);
        }
    }

    public static void handleResult(ShopPackets.OperationResult packet) {
        lastMessage = packet.message();
        lastSuccess = packet.success();
        resultTime = System.currentTimeMillis();
        if (!packet.success() && Minecraft.getInstance().player != null) {
            Minecraft.getInstance().player.displayClientMessage(Component.literal(packet.message()), false);
        }
    }

    public static void handleCatalog(ShopPackets.CatalogSync packet) {
        catalogView = packet.view();
        catalogPage = packet.page();
        catalogTotalPages = Math.max(1, packet.totalPages());
        catalog = packet.entries();
    }

    public static void handleMarket(ShopPackets.MarketSync packet) {
        marketPage = packet.page();
        marketTotalPages = Math.max(1, packet.totalPages());
        market = packet.entries();
    }

    public static int balance() { return balance; }
    public static int catalogView() { return catalogView; }
    public static int catalogPage() { return catalogPage; }
    public static int catalogTotalPages() { return catalogTotalPages; }
    public static List<ShopPackets.CatalogEntry> catalog() { return catalog; }
    public static int marketPage() { return marketPage; }
    public static int marketTotalPages() { return marketTotalPages; }
    public static List<ShopPackets.MarketEntry> market() { return market; }
    public static String lastMessage() { return lastMessage; }
    public static boolean lastSuccess() { return lastSuccess; }
    public static long resultTime() { return resultTime; }
}
