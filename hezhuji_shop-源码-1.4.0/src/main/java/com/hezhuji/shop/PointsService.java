package com.hezhuji.shop;

import com.hezhuji.shop.network.ShopPackets;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;

public final class PointsService {
    private PointsService() {
    }

    public static int get(ServerPlayer player) {
        return Math.max(0, player.getData(ModRegistries.POINTS.get()));
    }

    public static void set(ServerPlayer player, int value) {
        player.setData(ModRegistries.POINTS.get(), Math.max(0, value));
        sync(player);
    }

    public static boolean canAfford(ServerPlayer player, long amount) {
        return amount >= 0 && get(player) >= amount;
    }

    public static boolean deduct(ServerPlayer player, long amount) {
        if (!canAfford(player, amount)) {
            return false;
        }
        set(player, (int) (get(player) - amount));
        return true;
    }

    public static boolean add(ServerPlayer player, long amount) {
        if (amount < 0 || get(player) + amount > Integer.MAX_VALUE) {
            return false;
        }
        set(player, (int) (get(player) + amount));
        return true;
    }

    public static void sync(ServerPlayer player) {
        PacketDistributor.sendToPlayer(player, new ShopPackets.BalanceSync(get(player)));
    }
}
