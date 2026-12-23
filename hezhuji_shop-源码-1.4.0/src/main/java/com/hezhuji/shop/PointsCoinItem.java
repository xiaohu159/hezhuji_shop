package com.hezhuji.shop;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import java.util.List;

/** One-shot FTB reward item: consumes the entire held stack and grants 100 points per coin. */
public final class PointsCoinItem extends Item {
    public static final int POINTS_PER_COIN = 100;

    public PointsCoinItem(Properties properties) {
        super(properties);
    }

    public static long rewardPoints(int count) {
        return Math.max(0, count) * (long) POINTS_PER_COIN;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!(player instanceof ServerPlayer serverPlayer)) {
            // Client only shows the use animation; it never changes points or stack count.
            return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
        }
        int count = stack.getCount();
        long reward = rewardPoints(count);
        int previousPoints = PointsService.get(serverPlayer);
        if (count <= 0 || previousPoints + reward > Integer.MAX_VALUE) {
            serverPlayer.displayClientMessage(Component.literal("商店点数已达到上限，金币未消耗"), true);
            return InteractionResultHolder.fail(stack);
        }
        boolean added = false;
        try {
            if (!PointsService.add(serverPlayer, reward)) {
                serverPlayer.displayClientMessage(Component.literal("加点失败，金币未消耗"), true);
                return InteractionResultHolder.fail(stack);
            }
            added = true;
            stack.shrink(count);
            serverPlayer.getInventory().setChanged();
            serverPlayer.displayClientMessage(Component.literal(
                    "使用 " + count + " 个禾筑金币，获得 " + reward + " 点商店点数"), true);
            return InteractionResultHolder.consume(stack);
        } catch (RuntimeException e) {
            // Keep the reward atomic if an inventory or attachment operation fails unexpectedly.
            stack.setCount(count);
            if (added) PointsService.set(serverPlayer, previousPoints);
            throw e;
        }
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, context, tooltip, flag);
        tooltip.add(Component.translatable("item.hezhuji_shop.mario_coin.tooltip").withStyle(ChatFormatting.GRAY));
    }
}
