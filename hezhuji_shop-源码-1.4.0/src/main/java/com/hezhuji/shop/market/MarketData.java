package com.hezhuji.shop.market;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

public final class MarketData extends SavedData {
    public static final String DATA_NAME = "hezhuji_shop_market";
    private final Map<UUID, Listing> listings = new LinkedHashMap<>();
    private final Map<UUID, Long> pendingProceeds = new LinkedHashMap<>();

    public static MarketData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(
                new SavedData.Factory<MarketData>(MarketData::new, MarketData::load), DATA_NAME);
    }

    private static MarketData load(CompoundTag tag, HolderLookup.Provider registries) {
        MarketData data = new MarketData();
        ListTag list = tag.getList("listings", Tag.TAG_COMPOUND);
        for (Tag value : list) {
            CompoundTag entry = (CompoundTag) value;
            try {
                UUID id = entry.getUUID("listingId");
                UUID seller = entry.getUUID("sellerUuid");
                ItemStack stack = ItemStack.parseOptional(registries, entry.getCompound("stack"));
                if (stack.isEmpty()) continue;
                stack.setCount(1);
                Listing listing = new Listing(id, seller, entry.getString("sellerName"), stack,
                        entry.getInt("unitPrice"), entry.getInt("remainingCount"), entry.getLong("createdAt"));
                if (listing.unitPrice() > 0 && listing.remainingCount() > 0) data.listings.put(id, listing);
            } catch (RuntimeException ignored) {
                // A malformed entry is kept out of the active view instead of preventing all other listings from loading.
            }
        }
        ListTag pending = tag.getList("pendingProceeds", Tag.TAG_COMPOUND);
        for (Tag value : pending) {
            CompoundTag entry = (CompoundTag) value;
            try {
                data.pendingProceeds.put(entry.getUUID("sellerUuid"), entry.getLong("points"));
            } catch (RuntimeException ignored) {
            }
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        for (Listing listing : listings.values()) {
            CompoundTag entry = new CompoundTag();
            entry.putUUID("listingId", listing.listingId());
            entry.putUUID("sellerUuid", listing.sellerUuid());
            entry.putString("sellerName", listing.sellerName());
            entry.put("stack", listing.stack().save(registries, new CompoundTag()));
            entry.putInt("unitPrice", listing.unitPrice());
            entry.putInt("remainingCount", listing.remainingCount());
            entry.putLong("createdAt", listing.createdAt());
            list.add(entry);
        }
        tag.put("listings", list);
        ListTag pending = new ListTag();
        pendingProceeds.forEach((uuid, points) -> {
            CompoundTag entry = new CompoundTag();
            entry.putUUID("sellerUuid", uuid);
            entry.putLong("points", points);
            pending.add(entry);
        });
        tag.put("pendingProceeds", pending);
        return tag;
    }

    public Map<UUID, Listing> listings() {
        return listings;
    }

    public Map<UUID, Long> pendingProceeds() {
        return pendingProceeds;
    }

    public record Listing(UUID listingId, UUID sellerUuid, String sellerName, ItemStack stack,
                          int unitPrice, int remainingCount, long createdAt) {
        public Listing {
            stack = stack.copy();
            stack.setCount(1);
        }

        public ItemStack delivery(int count) {
            ItemStack result = stack.copy();
            result.setCount(count);
            return result;
        }

        public Listing withRemaining(int remaining) {
            return new Listing(listingId, sellerUuid, sellerName, stack, unitPrice, remaining, createdAt);
        }
    }
}
