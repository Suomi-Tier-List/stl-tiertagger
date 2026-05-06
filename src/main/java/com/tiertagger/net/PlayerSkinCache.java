package com.tiertagger.net;

import net.minecraft.client.Minecraft;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

public final class PlayerSkinCache {
    private static final String BUST_URL = "https://vzge.me/bust/256/";
    private static final String[] BODY_URLS = {
        "https://mc-heads.net/body/",
        "https://visage.surgeplay.com/full/432/",
        "https://render.crafty.gg/3d/full/"
    };
    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();

    private static final Map<String, Identifier> cache = new ConcurrentHashMap<>();
    private static final Map<String, Boolean> pending = new ConcurrentHashMap<>();
    private static final java.util.Set<String> evictedWhileLoading = ConcurrentHashMap.newKeySet();

    // UUID-keyed full body renders
    public record SkinTexture(Identifier id, int width, int height) {}
    private static final Map<String, SkinTexture> bodyCache = new ConcurrentHashMap<>();
    private static final Map<String, Boolean> bodyPending = new ConcurrentHashMap<>();
    private static final java.util.Set<String> bodyEvicted = ConcurrentHashMap.newKeySet();

    private PlayerSkinCache() {}

    /**
     * Returns the cached texture Identifier for the player, or null if not yet loaded.
     * Triggers an async fetch on first call for each player name.
     */
    public static Identifier get(String playerName) {
        if (playerName == null || playerName.isBlank()) return null;
        String key = playerName.toLowerCase();
        Identifier cached = cache.get(key);
        if (cached != null) return cached;
        if (!pending.containsKey(key)) {
            pending.put(key, true);
            fetchAsync(playerName, key);
        }
        return null;
    }

    public static void evict(String playerName) {
        if (playerName == null) return;
        String key = playerName.toLowerCase();
        Identifier id = cache.remove(key);
        if (pending.remove(key) != null) {
            // Still loading — mark so async callback frees the image instead of registering it
            evictedWhileLoading.add(key);
        }
        if (id != null) {
            Minecraft mc = Minecraft.getInstance();
            if (mc != null) {
                mc.execute(() -> mc.getTextureManager().release(id));
            }
        }
    }

    /**
     * Fetches full GameProfile with texture properties from Mojang session server.
     * Returns null if not found or network error.
     */
    public static java.util.concurrent.CompletableFuture<com.mojang.authlib.GameProfile> resolveFullProfileAsync(java.util.UUID uuid) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                String uuidNoDash = uuid.toString().replace("-", "");
                HttpRequest req = HttpRequest.newBuilder()
                        .uri(URI.create("https://sessionserver.mojang.com/session/minecraft/profile/" + uuidNoDash + "?unsigned=false"))
                        .timeout(Duration.ofSeconds(10))
                        .header("User-Agent", "TierTagger/1.0")
                        .GET().build();
                HttpResponse<String> resp = HTTP.send(req, HttpResponse.BodyHandlers.ofString());
                if (resp.statusCode() != 200) return null;
                String body = resp.body();

                String name = jsonString(body, "name");
                if (name == null) return null;

                com.google.common.collect.ImmutableMultimap.Builder<String, com.mojang.authlib.properties.Property> builder =
                        com.google.common.collect.ImmutableMultimap.builder();

                int propIdx = body.indexOf("\"properties\"");
                if (propIdx >= 0) {
                    int arrStart = body.indexOf('[', propIdx);
                    int arrEnd = body.lastIndexOf(']');
                    if (arrStart >= 0 && arrEnd > arrStart) {
                        String arr = body.substring(arrStart + 1, arrEnd);
                        int pos = 0;
                        while ((pos = arr.indexOf('{', pos)) >= 0) {
                            int end = arr.indexOf('}', pos);
                            if (end < 0) break;
                            String obj = arr.substring(pos, end + 1);
                            String propName = jsonString(obj, "name");
                            String propValue = jsonString(obj, "value");
                            String propSig = jsonString(obj, "signature");
                            if (propName != null && propValue != null) {
                                builder.put(propName, new com.mojang.authlib.properties.Property(propName, propValue, propSig));
                            }
                            pos = end + 1;
                        }
                    }
                }

                com.mojang.authlib.properties.PropertyMap propMap =
                        new com.mojang.authlib.properties.PropertyMap(builder.build());
                return new com.mojang.authlib.GameProfile(uuid, name, propMap);
            } catch (Exception e) {
                System.err.println("[TierTagger] Full profile fetch failed for " + uuid + ": " + e.getMessage());
                return null;
            }
        });
    }

    private static String jsonString(String json, String key) {
        int keyIdx = json.indexOf("\"" + key + "\"");
        if (keyIdx < 0) return null;
        int colon = json.indexOf(':', keyIdx);
        if (colon < 0) return null;
        int q1 = json.indexOf('"', colon + 1);
        if (q1 < 0) return null;
        int q2 = q1 + 1;
        while (q2 < json.length()) {
            char c = json.charAt(q2);
            if (c == '"' && json.charAt(q2 - 1) != '\\') break;
            q2++;
        }
        return q2 < json.length() ? json.substring(q1 + 1, q2) : null;
    }

    public static java.util.concurrent.CompletableFuture<java.util.UUID> resolveUuidAsync(String playerName) {
        return java.util.concurrent.CompletableFuture.supplyAsync(() -> {
            try {
                HttpRequest req = HttpRequest.newBuilder()
                        .uri(URI.create("https://api.mojang.com/users/profiles/minecraft/" + playerName))
                        .timeout(Duration.ofSeconds(10))
                        .GET().build();
                HttpResponse<String> resp = HTTP.send(req, HttpResponse.BodyHandlers.ofString());
                if (resp.statusCode() != 200) return null;
                String body = resp.body();
                int idIdx = body.indexOf("\"id\"");
                if (idIdx < 0) return null;
                int colon = body.indexOf(':', idIdx);
                int q1 = body.indexOf('"', colon + 1);
                int q2 = body.indexOf('"', q1 + 1);
                if (q1 < 0 || q2 <= q1) return null;
                String raw = body.substring(q1 + 1, q2);
                String dashed = raw.replaceAll(
                        "(\\w{8})(\\w{4})(\\w{4})(\\w{4})(\\w{12})", "$1-$2-$3-$4-$5");
                return java.util.UUID.fromString(dashed);
            } catch (Exception e) {
                System.err.println("[TierTagger] UUID fetch failed for " + playerName + ": " + e.getMessage());
            }
            return null;
        });
    }

    /**
     * Returns cached body texture for UUID, or null if not yet loaded. Triggers async fetch on first call.
     */
    public static SkinTexture getBodyByUuid(java.util.UUID uuid) {
        if (uuid == null) return null;
        String key = uuid.toString();
        SkinTexture cached = bodyCache.get(key);
        if (cached != null) return cached;
        if (!bodyPending.containsKey(key)) {
            bodyPending.put(key, true);
            fetchBodyAsync(uuid, key);
        }
        return null;
    }

    public static void evictBodyByUuid(java.util.UUID uuid) {
        if (uuid == null) return;
        String key = uuid.toString();
        SkinTexture tex = bodyCache.remove(key);
        if (bodyPending.remove(key) != null) {
            bodyEvicted.add(key);
        }
        if (tex != null) {
            Minecraft mc = Minecraft.getInstance();
            if (mc != null) {
                mc.execute(() -> mc.getTextureManager().release(tex.id()));
            }
        }
    }

    private static void fetchBodyAsync(java.util.UUID uuid, String key) {
        CompletableFuture.supplyAsync(() -> {
            String uuidStr = uuid.toString();
            for (String baseUrl : BODY_URLS) {
                try {
                    HttpRequest req = HttpRequest.newBuilder()
                            .uri(URI.create(baseUrl + uuidStr))
                            .timeout(Duration.ofSeconds(5))
                            .header("User-Agent", "TierTagger/1.0")
                            .GET()
                            .build();
                    HttpResponse<InputStream> resp = HTTP.send(req, HttpResponse.BodyHandlers.ofInputStream());
                    if (resp.statusCode() == 200) {
                        try (InputStream is = resp.body()) {
                            NativeImage img = NativeImage.read(is);
                            return img;
                        }
                    }
                } catch (Exception e) {
                    System.err.println("[TierTagger] Body fetch from " + baseUrl + " failed for " + uuidStr + ": " + e.getMessage());
                }
            }
            return null;
        }).thenAccept(image -> {
            if (image == null) {
                bodyEvicted.remove(key);
                bodyPending.remove(key);
                return;
            }
            Minecraft mc = Minecraft.getInstance();
            if (mc == null) { image.close(); bodyPending.remove(key); return; }
            mc.execute(() -> {
                try {
                    if (bodyEvicted.remove(key)) {
                        image.close();
                        return;
                    }
                    int w = image.getWidth();
                    int h = image.getHeight();
                    Identifier id = Identifier.fromNamespaceAndPath("tiertagger", "body_" + key);
                    net.minecraft.client.renderer.texture.DynamicTexture tex =
                            new net.minecraft.client.renderer.texture.DynamicTexture(() -> "tiertagger_body_" + key, image);
                    try {
                        mc.getTextureManager().register(id, tex);
                        bodyCache.put(key, new SkinTexture(id, w, h));
                    } catch (Exception e) {
                        tex.close();
                    }
                } finally {
                    bodyPending.remove(key);
                }
            });
        });
    }

    private static void fetchAsync(String playerName, String key) {
        CompletableFuture.supplyAsync(() -> {
            for (int attempt = 1; attempt <= 3; attempt++) {
                try {
                    HttpRequest req = HttpRequest.newBuilder()
                            .uri(URI.create(BUST_URL + playerName))
                            .timeout(Duration.ofSeconds(15))
                            .GET()
                            .build();
                    HttpResponse<InputStream> resp = HTTP.send(req, HttpResponse.BodyHandlers.ofInputStream());
                    if (resp.statusCode() == 200) {
                        try (InputStream is = resp.body()) {
                            return NativeImage.read(is);
                        }
                    }
                } catch (Exception e) {
                    System.err.println("[TierTagger] Bust fetch attempt " + attempt + " failed for " + playerName + ": " + e.getMessage());
                }
                if (attempt < 3) {
                    try { Thread.sleep(500); } catch (InterruptedException ie) { Thread.currentThread().interrupt(); break; }
                }
            }
            return null;
        }).thenAccept(image -> {
            if (image == null) {
                evictedWhileLoading.remove(key);
                pending.remove(key);
                return;
            }
            Minecraft mc = Minecraft.getInstance();
            if (mc == null) { image.close(); pending.remove(key); return; }
            mc.execute(() -> {
                try {
                    if (evictedWhileLoading.remove(key)) {
                        image.close();
                        return;
                    }
                    Identifier id = Identifier.fromNamespaceAndPath("tiertagger", "skin_bust_" + key);
                    DynamicTexture tex = new DynamicTexture(() -> "tiertagger_bust_" + key, image);
                    try {
                        mc.getTextureManager().register(id, tex);
                        cache.put(key, id);
                    } catch (Exception e) {
                        tex.close();
                    }
                } finally {
                    pending.remove(key);
                }
            });
        });
    }
}
