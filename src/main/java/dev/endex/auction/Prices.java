package dev.endex.auction;

import com.google.gson.*;
import java.net.URI;
import java.net.http.*;
import java.nio.file.*;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.world.item.ItemStack;

/** Read-only lookups against the official DonutSMP API. */
final class Prices {
    private static final Path KEY_FILE = FabricLoader.getInstance().getConfigDir().resolve("donutauction.key");
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build();
    private static final int PAGES = 3;

    static String key() {
        try { return Files.readString(KEY_FILE).trim(); } catch (Exception e) { return ""; }
    }

    static void saveKey(String key) {
        try { Files.writeString(KEY_FILE, key.trim()); } catch (Exception e) { e.printStackTrace(); }
    }

    /** Cheapest price per item, or -1 if none found. */
    static CompletableFuture<Double> cheapestEach(ItemStack stack) {
        String id = stack.getItem().toString().replace("minecraft:", "");
        Map<String, Integer> enchants = new HashMap<>();
        stack.getEnchantments().entrySet().forEach(e ->
                enchants.put(e.getKey().getRegisteredName(), e.getIntValue()));
        String key = key();
        return CompletableFuture.supplyAsync(() -> {
            double best = -1;
            try {
                for (int page = 1; page <= PAGES; page++) {
                    JsonObject body = new JsonObject();
                    body.addProperty("search", id);
                    body.addProperty("sort", "lowest_price");
                    HttpRequest request = HttpRequest.newBuilder(URI.create("https://api.donutsmp.net/v1/auction/list/" + page))
                            .timeout(Duration.ofSeconds(10))
                            .header("Authorization", "Bearer " + key)
                            .method("GET", HttpRequest.BodyPublishers.ofString(body.toString()))
                            .build();
                    HttpResponse<String> response = HTTP.send(request, HttpResponse.BodyHandlers.ofString());
                    if (response.statusCode() != 200) throw new IllegalStateException("API error " + response.statusCode());
                    JsonArray results = JsonParser.parseString(response.body()).getAsJsonObject().getAsJsonArray("result");
                    int found = 0;
                    for (JsonElement element : results) {
                        if (element.isJsonNull()) continue;
                        found++;
                        JsonObject listing = element.getAsJsonObject();
                        JsonObject item = listing.getAsJsonObject("item");
                        if (!item.get("id").getAsString().replace("minecraft:", "").equals(id)) continue;
                        if (!enchants.equals(enchantsOf(item))) continue;
                        double each = listing.get("price").getAsDouble() / Math.max(1, item.get("count").getAsInt());
                        if (best < 0 || each < best) best = each;
                    }
                    if (found < 44) break;
                }
            } catch (Exception e) {
                throw new RuntimeException(e.getMessage(), e);
            }
            return best;
        });
    }

    private static Map<String, Integer> enchantsOf(JsonObject item) {
        Map<String, Integer> map = new HashMap<>();
        try {
            JsonObject levels = item.getAsJsonObject("enchants").getAsJsonObject("enchantments").getAsJsonObject("levels");
            for (var e : levels.entrySet()) {
                String name = e.getKey().contains(":") ? e.getKey() : "minecraft:" + e.getKey();
                map.put(name, e.getValue().getAsInt());
            }
        } catch (RuntimeException ignored) {
            // listing has no enchantments
        }
        return map;
    }
}
