package com.hezhuji.shop;

import com.hezhuji.shop.config.ShopConfigManager;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

public final class ShopCommands {
    private ShopCommands() {
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal(HezhujiShop.MODID + "shop")
                .executes(context -> {
                    ServerPlayer player = context.getSource().getPlayerOrException();
                    ShopService.open(player);
                    return 1;
                }));

        var admin = Commands.literal(HezhujiShop.MODID + "shopadmin")
                .requires(source -> source.hasPermission(Commands.LEVEL_ADMINS));
        admin.then(Commands.literal("list")
                .then(Commands.argument("item", ResourceLocationArgument.id())
                        .then(Commands.argument("buyPrice", IntegerArgumentType.integer(0))
                                .then(Commands.argument("sellPrice", IntegerArgumentType.integer(0))
                                        .executes(context -> {
                                            String id = ResourceLocationArgument.getId(context, "item").toString();
                                            int buy = IntegerArgumentType.getInteger(context, "buyPrice");
                                            int sell = IntegerArgumentType.getInteger(context, "sellPrice");
                                            boolean ok = ShopConfigManager.listItem(id, buy, sell);
                                            feedback(context.getSource(), ok, "已上架：" + id, "上架失败：物品未识别或配置不可写");
                                            if (ok) ShopService.syncOpenMenus(context.getSource().getServer());
                                            return ok ? 1 : 0;
                                        })))));
        admin.then(Commands.literal("unlist")
                .then(Commands.argument("item", ResourceLocationArgument.id())
                        .executes(context -> {
                            String id = ResourceLocationArgument.getId(context, "item").toString();
                            boolean ok = ShopConfigManager.unlist(id);
                            feedback(context.getSource(), ok, "已下架并保留价格：" + id, "下架失败：价格条目不存在");
                            if (ok) ShopService.syncOpenMenus(context.getSource().getServer());
                            return ok ? 1 : 0;
                        })));
        admin.then(Commands.literal("setprice")
                .then(Commands.argument("id", ResourceLocationArgument.id())
                        .then(Commands.argument("buy", IntegerArgumentType.integer(0))
                                .then(Commands.argument("sell", IntegerArgumentType.integer(0))
                                        .executes(context -> {
                                            String id = ResourceLocationArgument.getId(context, "id").toString();
                                            int buy = IntegerArgumentType.getInteger(context, "buy");
                                            int sell = IntegerArgumentType.getInteger(context, "sell");
                                            boolean ok = ShopConfigManager.setPrice(id, buy, sell);
                                            feedback(context.getSource(), ok, "价格已写入最高优先级文件：" + id, "价格写入失败");
                                            if (ok) ShopService.syncOpenMenus(context.getSource().getServer());
                                            return ok ? 1 : 0;
                                        })))));
        admin.then(Commands.literal("status")
                .then(Commands.argument("item", ResourceLocationArgument.id())
                        .executes(context -> {
                            ResourceLocation id = ResourceLocationArgument.getId(context, "item");
                            PriceEntry price = ShopConfigManager.price(id.toString());
                            String state;
                            if (!ShopConfigManager.isRecognized(id)) state = price == null ? "未识别（被黑名单排除或物品不存在）" : "失效条目（保留配置）";
                            else if (price == null) state = "已识别，待上架";
                            else state = price.enabled() ? "已上架" : "已下架";
                            String detail = price == null ? "无价格条目" : "buy=" + price.buyPrice() + ", sell=" + price.sellPrice();
                            context.getSource().sendSuccess(() -> Component.literal("[禾筑商店] " + id + " -> " + state + "；" + detail), false);
                            return 1;
                        })));
        admin.then(Commands.literal("reload").executes(context -> {
            boolean ok = ShopConfigManager.reload(context.getSource().getServer().getResourceManager());
            feedback(context.getSource(), ok, "配置与识别全集已重建", "重载失败，保留上一份有效状态");
            if (ok) ShopService.syncOpenMenus(context.getSource().getServer());
            return ok ? 1 : 0;
        }));
        admin.then(Commands.literal("debug").executes(context -> {
            ShopConfigManager.Stats s = ShopConfigManager.stats();
            context.getSource().sendSuccess(() -> Component.literal("[禾筑商店] 注册表总数=" + s.registryTotal()
                    + "，黑名单排除=" + s.excluded() + "，识别全集=" + s.recognized()
                    + "，已上架=" + s.listed() + "，待上架=" + s.unlisted()
                    + "，已下架=" + s.disabled() + "，失效=" + s.invalid()), false);
            context.getSource().sendSuccess(() -> Component.literal("[禾筑商店] 价格层=" + s.priceLayer() + "；黑名单层=" + s.blacklistLayer()), false);
            return s.recognized();
        }));
        dispatcher.register(admin);
    }

    private static void feedback(CommandSourceStack source, boolean success, String ok, String failure) {
        if (success) source.sendSuccess(() -> Component.literal("[禾筑商店] " + ok), true);
        else source.sendFailure(Component.literal("[禾筑商店] " + failure));
    }
}
