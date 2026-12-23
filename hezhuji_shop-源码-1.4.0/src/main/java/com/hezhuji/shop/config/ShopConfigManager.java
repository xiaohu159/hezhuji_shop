package com.hezhuji.shop.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.hezhuji.shop.HezhujiShop;
import com.hezhuji.shop.PriceEntry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.fml.loading.FMLPaths;

import java.io.IOException;
import java.io.InputStream;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Predicate;
import java.util.regex.Pattern;

public final class ShopConfigManager {
    public static final String PRICES_NAME = "shop-prices.json";
    public static final String BLACKLIST_NAME = "shop-blacklist.json";
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static final ResourceLocation DEFAULT_PRICES = id("default_shop/" + PRICES_NAME);
    private static final ResourceLocation DEFAULT_BLACKLIST = id("default_shop/" + BLACKLIST_NAME);

    private static MinecraftServer server;
    private static Path globalDirectory;
    private static Path worldServerConfig;
    private static Path activePricePath;
    private static Path activeBlacklistPath;
    private static String priceLayer = "not-loaded";
    private static String blacklistLayer = "not-loaded";

    private static Set<ResourceLocation> recognized = Set.of();
    private static Map<String, PriceEntry> prices = Map.of();
    private static Blacklist blacklist = new Blacklist(List.of());
    private static int registryTotal;
    private static int excludedCount;

    private ShopConfigManager() {
    }

    public static void startServer(MinecraftServer newServer) {
        server = newServer;
        globalDirectory = FMLPaths.CONFIGDIR.get().resolve(HezhujiShop.MODID);
        worldServerConfig = newServer.getWorldPath(LevelResource.ROOT).resolve("serverconfig");
        try {
            Files.createDirectories(globalDirectory);
            copyDefaultIfAbsent(newServer.getResourceManager(), DEFAULT_PRICES, globalDirectory.resolve(PRICES_NAME));
            copyDefaultIfAbsent(newServer.getResourceManager(), DEFAULT_BLACKLIST, globalDirectory.resolve(BLACKLIST_NAME));
        } catch (IOException e) {
            HezhujiShop.LOGGER.error("[hezhuji_shop] Failed to initialize default configuration", e);
        }
        reload(newServer.getResourceManager());
    }

    public static void stopServer(MinecraftServer stopped) {
        if (server == stopped) {
            server = null;
            recognized = Set.of();
            prices = Map.of();
        }
    }

    public static MinecraftServer server() {
        return server;
    }

    public static SimplePreparableReloadListener<Void> createReloadListener() {
        return new SimplePreparableReloadListener<>() {
            @Override
            protected Void prepare(ResourceManager manager, ProfilerFiller profiler) {
                return null;
            }

            @Override
            protected void apply(Void unused, ResourceManager manager, ProfilerFiller profiler) {
                if (server != null) {
                    ShopConfigManager.reload(manager);
                }
            }

            @Override
            public String getName() {
                return "hezhuji_shop:shop_configuration";
            }
        };
    }

    public static synchronized boolean reload(ResourceManager resources) {
        if (server == null) {
            return false;
        }
        try {
            Loaded<TextAndLayer> loadedPrice = chooseText(resources, DEFAULT_PRICES, globalDirectory.resolve(PRICES_NAME),
                    worldServerConfig.resolve(HezhujiShop.MODID + "-" + PRICES_NAME));
            Loaded<TextAndLayer> loadedBlacklist = chooseText(resources, DEFAULT_BLACKLIST, globalDirectory.resolve(BLACKLIST_NAME),
                    worldServerConfig.resolve(HezhujiShop.MODID + "-" + BLACKLIST_NAME));

            Map<String, PriceEntry> newPrices = parsePrices(loadedPrice.value.text());
            Blacklist newBlacklist = parseBlacklist(loadedBlacklist.value.text());
            ScanResult scan = scanRegistry(newBlacklist);

            recognized = scan.recognized();
            excludedCount = scan.excluded();
            registryTotal = scan.total();
            prices = newPrices;
            blacklist = newBlacklist;
            activePricePath = loadedPrice.path();
            activeBlacklistPath = loadedBlacklist.path();
            priceLayer = loadedPrice.value.layer();
            blacklistLayer = loadedBlacklist.value.layer();
            HezhujiShop.LOGGER.info("[hezhuji_shop] Registry items={}, blacklist excluded={}, recognized={}, listed={}, unlisted={}, disabled={}, invalid={}; prices={}, blacklist={}",
                    registryTotal, excludedCount, recognized.size(), listed().size(), unlisted().size(), disabled().size(), invalid().size(), priceLayer, blacklistLayer);
            return true;
        } catch (Exception e) {
            HezhujiShop.LOGGER.error("[hezhuji_shop] Shop configuration reload failed; keeping the last valid state", e);
            return false;
        }
    }

    private static Loaded<TextAndLayer> chooseText(ResourceManager resources, ResourceLocation defaultId, Path global, Path world) throws IOException {
        if (Files.isRegularFile(world)) {
            return new Loaded<>(new TextAndLayer(Files.readString(world, StandardCharsets.UTF_8), "world/serverconfig:" + world), world);
        }
        if (Files.isRegularFile(global)) {
            return new Loaded<>(new TextAndLayer(Files.readString(global, StandardCharsets.UTF_8), "config:" + global), global);
        }
        Resource resource = resources.getResource(defaultId).orElseThrow(() -> new IOException("Missing jar default " + defaultId));
        try (InputStream input = resource.open()) {
            return new Loaded<>(new TextAndLayer(new String(input.readAllBytes(), StandardCharsets.UTF_8), "jar:" + defaultId), global);
        }
    }

    private static void copyDefaultIfAbsent(ResourceManager resources, ResourceLocation source, Path target) throws IOException {
        if (Files.exists(target)) {
            return;
        }
        Files.createDirectories(target.getParent());
        Resource resource = resources.getResource(source).orElseThrow(() -> new IOException("Missing jar default " + source));
        Path temp = target.resolveSibling(target.getFileName() + ".tmp");
        try (InputStream input = resource.open()) {
            Files.copy(input, temp, StandardCopyOption.REPLACE_EXISTING);
        }
        moveAtomic(temp, target);
        HezhujiShop.LOGGER.info("[hezhuji_shop] Copied default configuration only because it was absent: {}", target);
    }

    private static Map<String, PriceEntry> parsePrices(String text) {
        JsonObject root = JsonParser.parseString(text).getAsJsonObject();
        JsonObject items = root.getAsJsonObject("items");
        Map<String, PriceEntry> result = new LinkedHashMap<>();
        if (items == null) {
            return result;
        }
        for (Map.Entry<String, JsonElement> entry : items.entrySet()) {
            if (ResourceLocation.tryParse(entry.getKey()) == null) {
                throw new IllegalArgumentException("Invalid item ID in price file: " + entry.getKey());
            }
            result.put(entry.getKey(), PriceEntry.fromJson(entry.getValue().getAsJsonObject()));
        }
        return result;
    }

    private static Blacklist parseBlacklist(String text) {
        JsonElement root = JsonParser.parseString(text);
        JsonArray rules;
        if (root.isJsonArray()) {
            rules = root.getAsJsonArray();
        } else {
            rules = root.getAsJsonObject().getAsJsonArray("rules");
        }
        List<String> result = new ArrayList<>();
        if (rules != null) {
            for (JsonElement element : rules) {
                String rule = element.getAsString().trim();
                if (!rule.isEmpty()) {
                    result.add(rule);
                }
            }
        }
        return new Blacklist(result);
    }

    private static ScanResult scanRegistry(Blacklist rules) {
        Set<ResourceLocation> ids = new LinkedHashSet<>();
        int total = 0;
        int excluded = 0;
        for (ResourceLocation id : BuiltInRegistries.ITEM.keySet()) {
            total++;
            if (rules.test(id)) {
                excluded++;
            } else {
                ids.add(id);
            }
        }
        return new ScanResult(ids, total, excluded);
    }

    public static boolean isRecognized(ResourceLocation id) {
        return recognized.contains(id);
    }

    public static Optional<Item> item(ResourceLocation id) {
        return BuiltInRegistries.ITEM.getOptional(id);
    }

    public static PriceEntry tradeable(ResourceLocation id) {
        PriceEntry entry = prices.get(id.toString());
        return recognized.contains(id) && entry != null && entry.enabled() ? entry : null;
    }

    public static Map<String, PriceEntry> allPrices() {
        return Map.copyOf(prices);
    }

    public static List<String> listed() {
        return prices.keySet().stream().filter(key -> {
            ResourceLocation id = ResourceLocation.tryParse(key);
            PriceEntry entry = prices.get(key);
            return id != null && recognized.contains(id) && entry != null && entry.enabled();
        }).sorted().toList();
    }

    public static List<String> unlisted() {
        return recognized.stream().map(ResourceLocation::toString).filter(id -> !prices.containsKey(id)).sorted().toList();
    }

    public static List<String> disabled() {
        return prices.keySet().stream().filter(key -> {
            ResourceLocation id = ResourceLocation.tryParse(key);
            PriceEntry entry = prices.get(key);
            return id != null && recognized.contains(id) && entry != null && !entry.enabled();
        }).sorted().toList();
    }

    public static List<String> invalid() {
        return prices.keySet().stream().filter(key -> {
            ResourceLocation id = ResourceLocation.tryParse(key);
            return id == null || !recognized.contains(id);
        }).sorted().toList();
    }

    public static List<String> catalog(int view) {
        return switch (view) {
            case 3 -> unlisted();
            case 4 -> prices.keySet().stream().sorted().toList();
            case 5 -> listed();
            default -> listed();
        };
    }

    public static PriceEntry price(String id) {
        return prices.get(id);
    }

    public static Stats stats() {
        return new Stats(registryTotal, excludedCount, recognized.size(), listed().size(), unlisted().size(), disabled().size(), invalid().size(), priceLayer, blacklistLayer);
    }

    public static synchronized boolean listItem(String id, int buy, int sell) {
        ResourceLocation location = ResourceLocation.tryParse(id);
        if (location == null || !recognized.contains(location)) {
            return false;
        }
        Map<String, PriceEntry> mutable = new TreeMap<>(prices);
        mutable.put(id, new PriceEntry(buy, sell, true));
        return writePrices(mutable);
    }

    public static synchronized boolean setPrice(String id, int buy, int sell) {
        if (ResourceLocation.tryParse(id) == null) {
            return false;
        }
        Map<String, PriceEntry> mutable = new TreeMap<>(prices);
        PriceEntry old = prices.get(id);
        mutable.put(id, new PriceEntry(buy, sell, old != null && old.enabled()));
        return writePrices(mutable);
    }

    public static synchronized boolean unlist(String id) {
        PriceEntry old = prices.get(id);
        if (old == null) {
            return false;
        }
        Map<String, PriceEntry> mutable = new TreeMap<>(prices);
        mutable.put(id, new PriceEntry(old.buyPrice(), old.sellPrice(), false));
        return writePrices(mutable);
    }

    private static boolean writePrices(Map<String, PriceEntry> newPrices) {
        if (activePricePath == null) {
            return false;
        }
        JsonObject root = new JsonObject();
        root.addProperty("version", 1);
        JsonObject items = new JsonObject();
        newPrices.forEach((id, entry) -> items.add(id, entry.toJson()));
        root.add("items", items);
        try {
            Files.createDirectories(activePricePath.getParent());
            Path temp = activePricePath.resolveSibling(activePricePath.getFileName() + ".tmp");
            try (Writer writer = Files.newBufferedWriter(temp, StandardCharsets.UTF_8)) {
                GSON.toJson(root, writer);
            }
            moveAtomic(temp, activePricePath);
            prices = new LinkedHashMap<>(newPrices);
            return true;
        } catch (IOException e) {
            HezhujiShop.LOGGER.error("[hezhuji_shop] Failed to write prices to highest-priority path {}", activePricePath, e);
            return false;
        }
    }

    private static void moveAtomic(Path temp, Path target) throws IOException {
        try {
            Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException atomicFailure) {
            Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(HezhujiShop.MODID, path);
    }

    public record Stats(int registryTotal, int excluded, int recognized, int listed, int unlisted, int disabled,
                        int invalid, String priceLayer, String blacklistLayer) {
    }

    private record TextAndLayer(String text, String layer) {
    }

    private record Loaded<T>(T value, Path path) {
    }

    private record ScanResult(Set<ResourceLocation> recognized, int total, int excluded) {
    }

    public static final class Blacklist implements Predicate<ResourceLocation> {
        private final List<String> sourceRules;
        private final List<Pattern> patterns = new ArrayList<>();
        private final Set<String> namespaces = new LinkedHashSet<>();
        private final Set<ResourceLocation> exact = new LinkedHashSet<>();

        public Blacklist(Collection<String> rules) {
            sourceRules = List.copyOf(rules);
            for (String rule : rules) {
                if (rule.startsWith("namespace:")) {
                    namespaces.add(rule.substring("namespace:".length()));
                } else if (rule.startsWith("regex:")) {
                    patterns.add(Pattern.compile(rule.substring("regex:".length())));
                } else if (rule.indexOf('*') >= 0 || rule.indexOf('?') >= 0) {
                    StringBuilder regex = new StringBuilder("^");
                    for (int i = 0; i < rule.length(); i++) {
                        char c = rule.charAt(i);
                        if (c == '*') regex.append(".*");
                        else if (c == '?') regex.append('.');
                        else regex.append(Pattern.quote(String.valueOf(c)));
                    }
                    patterns.add(Pattern.compile(regex.append('$').toString()));
                } else {
                    ResourceLocation id = ResourceLocation.tryParse(rule);
                    if (id == null) throw new IllegalArgumentException("Invalid blacklist rule: " + rule);
                    exact.add(id);
                }
            }
        }

        @Override
        public boolean test(ResourceLocation id) {
            String value = id.toString();
            if (namespaces.contains(id.getNamespace()) || exact.contains(id)) return true;
            for (Pattern pattern : patterns) {
                if (pattern.matcher(value).matches()) return true;
            }
            return false;
        }

        public List<String> rules() {
            return sourceRules;
        }
    }
}
