package com.hezhuji.shop;

import com.google.gson.JsonObject;

public record PriceEntry(int buyPrice, int sellPrice, boolean enabled) {
    public PriceEntry {
        if (buyPrice < 0 || sellPrice < 0) {
            throw new IllegalArgumentException("Prices must be non-negative integers");
        }
    }

    public static PriceEntry fromJson(JsonObject json) {
        int buy = json.has("buyPrice") ? json.get("buyPrice").getAsInt() : 0;
        int sell = json.has("sellPrice") ? json.get("sellPrice").getAsInt() : 0;
        boolean enabled = !json.has("enabled") || json.get("enabled").getAsBoolean();
        return new PriceEntry(buy, sell, enabled);
    }

    public JsonObject toJson() {
        JsonObject json = new JsonObject();
        json.addProperty("buyPrice", buyPrice);
        json.addProperty("sellPrice", sellPrice);
        json.addProperty("enabled", enabled);
        return json;
    }
}
