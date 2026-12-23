package com.hezhuji.shop;

import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** Stable, server-computed identities for creative ItemStack variants sharing one registry item ID. */
public final class ItemVariants {
    private static final Set<String> WARNED_ITEMS = ConcurrentHashMap.newKeySet();

    private ItemVariants() {
    }

    public record Variant(String key, ItemStack stack) {
        public Variant {
            stack = stack.copyWithCount(1);
        }
    }

    /** Every distinct creative variant, or one default stack for ordinary items without creative examples. */
    public static List<Variant> of(ServerPlayer player, CreativeCategories.Content content, Item item) {
        List<ItemStack> source = content.variants().getOrDefault(item, List.of());
        if (source.isEmpty()) source = List.of(new ItemStack(item));
        Map<String, ItemStack> unique = new LinkedHashMap<>();
        for (ItemStack stack : source) {
            try {
                unique.putIfAbsent(variantKey(player.level().registryAccess(), stack), stack.copyWithCount(1));
            } catch (RuntimeException e) {
                warnOnce(item, e);
            }
        }
        List<Variant> result = new ArrayList<>();
        unique.forEach((key, stack) -> result.add(new Variant(key, stack)));
        return List.copyOf(result);
    }

    /** Resolves a client-returned key to a fresh server-side stack; client components are never accepted. */
    public static Variant find(ServerPlayer player, Item item, String requestedKey) {
        if (requestedKey == null || requestedKey.isBlank()) return null;
        CreativeCategories.Content all = CreativeCategories.serverContent(player, "");
        for (Variant variant : of(player, all, item)) {
            if (variant.key().equals(requestedKey)) return variant;
        }
        return null;
    }

    /** Count-independent SHA-256 of the vanilla-serialized item ID and complete component data. */
    public static String variantKey(HolderLookup.Provider registries, ItemStack stack) {
        try {
            String serialized = stack.copyWithCount(1).save(registries).toString();
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(serialized.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is required by the Java runtime", e);
        }
    }

    private static void warnOnce(Item item, RuntimeException error) {
        String id = BuiltInRegistries.ITEM.getKey(item).toString();
        if (WARNED_ITEMS.add(id)) {
            HezhujiShop.LOGGER.warn("[hezhuji_shop] Skipping an unserializable creative item variant for {}; other variants remain usable", id, error);
        }
    }
}
