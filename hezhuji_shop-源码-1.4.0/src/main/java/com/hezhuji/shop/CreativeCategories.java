package com.hezhuji.shop;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** Creative categories with every distinct component-bearing ItemStack, not just one stack per item ID. */
public final class CreativeCategories {
    private static final Set<String> WARNED_TABS = ConcurrentHashMap.newKeySet();

    private CreativeCategories() {
    }

    public record Category(String id, Component name, ItemStack icon, Set<Item> items) {
        public Category {
            icon = icon.copy();
            items = Set.copyOf(items);
        }
    }

    public record Content(Set<Item> items, Map<Item, ItemStack> examples, Map<Item, List<ItemStack>> variants) {
        public Content {
            items = Set.copyOf(items);
            examples = Map.copyOf(examples);
            Map<Item, List<ItemStack>> copy = new HashMap<>();
            variants.forEach((item, stacks) -> copy.put(item, stacks.stream().map(ItemStack::copy).toList()));
            variants = Map.copyOf(copy);
        }
    }

    /** Called on the client after creative-tab contents have been built. */
    public static List<Category> clientCategories() {
        List<Category> result = new ArrayList<>();
        for (Map.Entry<ResourceKey<CreativeModeTab>, CreativeModeTab> entry : BuiltInRegistries.CREATIVE_MODE_TAB.entrySet()) {
            CreativeModeTab tab = entry.getValue();
            try {
                if (tab.getType() != CreativeModeTab.Type.CATEGORY || !tab.shouldDisplay()) continue;
                Set<Item> items = new HashSet<>();
                Map<Item, ItemStack> examples = new HashMap<>();
                Map<Item, List<ItemStack>> variants = new HashMap<>();
                addDisplayStacks(tab, items, examples, variants);
                if (items.isEmpty()) continue;
                ItemStack icon = tab.getIconItem().copy();
                if (icon.isEmpty()) icon = new ItemStack(Items.CHEST);
                result.add(new Category(entry.getKey().location().toString(), tab.getDisplayName(), icon, items));
            } catch (RuntimeException e) {
                warnTab("client", tab, e);
            }
        }
        return List.copyOf(result);
    }

    /** Collects every distinct creative-tab stack on the server; a blank category means all tabs. */
    public static Content serverContent(ServerPlayer player, String categoryId) {
        Set<Item> items = new HashSet<>();
        Map<Item, ItemStack> examples = new HashMap<>();
        Map<Item, List<ItemStack>> variants = new HashMap<>();
        String safeId = categoryId == null ? "" : categoryId.trim();
        if (safeId.isEmpty()) {
            for (CreativeModeTab tab : BuiltInRegistries.CREATIVE_MODE_TAB) {
                if (tab.getType() == CreativeModeTab.Type.CATEGORY) collectServerTab(player, tab, items, examples, variants);
            }
            return new Content(items, examples, variants);
        }
        ResourceLocation location = ResourceLocation.tryParse(safeId);
        if (location != null) {
            CreativeModeTab tab = BuiltInRegistries.CREATIVE_MODE_TAB.getOptional(location).orElse(null);
            if (tab != null && tab.getType() == CreativeModeTab.Type.CATEGORY) {
                collectServerTab(player, tab, items, examples, variants);
            }
        }
        return new Content(items, examples, variants);
    }

    /** Kept as a safe base-template fallback for non-catalog operations. */
    public static ItemStack purchaseStack(ServerPlayer player, Item item) {
        return displayStack(serverContent(player, "").examples(), item);
    }

    public static ItemStack displayStack(Map<Item, ItemStack> examples, Item item) {
        ItemStack example = examples.get(item);
        return example != null && !example.isEmpty() ? example.copy() : new ItemStack(item);
    }

    private static void collectServerTab(ServerPlayer player, CreativeModeTab tab, Set<Item> items,
                                         Map<Item, ItemStack> examples, Map<Item, List<ItemStack>> variants) {
        try {
            if (tab.getDisplayItems().isEmpty()) {
                tab.buildContents(new CreativeModeTab.ItemDisplayParameters(
                        player.level().enabledFeatures(), player.hasPermissions(2), player.level().registryAccess()));
            }
            addDisplayStacks(tab, items, examples, variants);
        } catch (RuntimeException e) {
            warnTab("server", tab, e);
        }
    }

    private static void addDisplayStacks(CreativeModeTab tab, Set<Item> items, Map<Item, ItemStack> examples,
                                         Map<Item, List<ItemStack>> variants) {
        for (ItemStack stack : tab.getDisplayItems()) {
            if (stack.isEmpty()) continue;
            Item item = stack.getItem();
            ItemStack normalized = stack.copyWithCount(1);
            items.add(item);
            examples.putIfAbsent(item, normalized.copy());
            List<ItemStack> itemVariants = variants.computeIfAbsent(item, ignored -> new ArrayList<>());
            boolean duplicate = false;
            for (ItemStack existing : itemVariants) {
                if (ItemStack.isSameItemSameComponents(existing, normalized)) {
                    duplicate = true;
                    break;
                }
            }
            if (!duplicate) itemVariants.add(normalized);
        }
    }

    private static void warnTab(String side, CreativeModeTab tab, RuntimeException error) {
        ResourceLocation id = BuiltInRegistries.CREATIVE_MODE_TAB.getKey(tab);
        String key = side + ":" + id;
        if (WARNED_TABS.add(key)) {
            HezhujiShop.LOGGER.warn("[hezhuji_shop] Skipping broken creative tab {} on {}; other shop items remain usable", id, side, error);
        }
    }
}
