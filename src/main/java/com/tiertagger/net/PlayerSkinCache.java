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
    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();

    private static final Map<String, Identifier> cache = new ConcurrentHashMap<>();
    private static final Map<String, Boolean> pending = new ConcurrentHashMap<>();
    private static final java.util.Set<String> evictedWhileLoading = ConcurrentHashMap.newKeySet();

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
