package com.tiertagger.update;

import com.google.gson.*;
import net.fabricmc.loader.api.FabricLoader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;

/**
 * Checks a remote update endpoint for newer builds
 * and exposes the result to the client thread.
 */
public final class UpdateChecker {
    private static final UpdateChecker INSTANCE = new UpdateChecker();

    // Google Sheet JSON via opensheet.elk.sh
    private static final String UPDATE_URL = "https://opensheet.elk.sh/1DffW3V7NLXyvgm8pdgT4FrItol2Gnp3gj_R5AVNYvgo/ModUpdate";
    private static final String MOD_ID = "suomitiertagger";
    private static final String LOADER = "fabric";
    private static final String CHANNEL = "release";

    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();
    private UpdateChecker() {}

    public static UpdateChecker getInstance() {
        return INSTANCE;
    }

    public static final class UpdateInfo {
        public final String currentVersion;
        public final String latestVersion;
        public final String downloadUrl;
        public final String changelog;
        public final String sha256;

        public UpdateInfo(String currentVersion, String latestVersion,
                          String downloadUrl, String changelog, String sha256) {
            this.currentVersion = currentVersion;
            this.latestVersion = latestVersion;
            this.downloadUrl = downloadUrl;
            this.changelog = changelog;
            this.sha256 = sha256;
        }
    }

    /** Shared state that the client thread can read without blocking. */
    public static final class State {
        /** Set to true when we have finished at least one check (success or failure). */
        public static volatile boolean checked = false;
        /** Non-null if a newer version is available. */
        public static volatile UpdateInfo latest = null;
    }

    /** Fire-and-forget async check on a background thread. */
    public void checkAsync() {
        State.checked = false;
        State.latest = null;
        CompletableFuture.runAsync(this::checkOnce);
    }

    private void checkOnce() {
        try {
            String currentVersion = FabricLoader.getInstance()
                    .getModContainer(MOD_ID)
                    .map(c -> c.getMetadata().getVersion().getFriendlyString())
                    .orElse("0.0.0");

            // Prefer the *running game* version for update lookup.
            // This stays correct even if someone runs a jar built for another patch version.
            String gameMcVersion = getGameMinecraftVersion();
            String builtForMcVersion = extractMcFromModVersion(currentVersion);
            String mcVersionForLookup = (gameMcVersion != null) ? gameMcVersion : builtForMcVersion;
            if (mcVersionForLookup == null) {
                mcVersionForLookup = "unknown";
            }

            System.out.println("[SuomiTierTagger] Checking for updates: current="
                    + currentVersion + ", minecraft=" + mcVersionForLookup);

            HttpRequest req = HttpRequest.newBuilder(URI.create(UPDATE_URL))
                    .header("Accept", "application/json")
                    .timeout(Duration.ofSeconds(10))
                    .GET()
                    .build();

            HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (resp.statusCode() / 100 != 2) {
                System.err.println("[SuomiTierTagger] Update check returned HTTP " + resp.statusCode());
                return;
            }

            UpdateInfo info = parseAndCompare(resp.body(), currentVersion, mcVersionForLookup, builtForMcVersion);
            if (info != null) {
                State.latest = info;
                System.out.println("[SuomiTierTagger] Update available: "
                        + currentVersion + " -> " + info.latestVersion);
            } else {
                System.out.println("[SuomiTierTagger] No update available for Minecraft " + mcVersionForLookup);
            }
        } catch (Exception error) {
            // Do not crash the game if the update endpoint is unreachable.
            System.err.println("[SuomiTierTagger] Update check failed: " + safeMessage(error));
        } finally {
            State.checked = true;
        }
    }

    public static String resolveMinecraftVersion() {
        // Prefer the actual running game version.
        String game = getGameMinecraftVersion();
        if (game != null) {
            return game;
        }

        // Fallback: derive MC version from the mod's own version string, which we control.
        // We build jars as "<mod_version>+mc<minecraft_version>", e.g. "5.0.0+mc1.21.4".
        try {
            String metaVersion = FabricLoader.getInstance()
                    .getModContainer(MOD_ID)
                    .map(c -> c.getMetadata().getVersion().getFriendlyString())
                    .orElse(null);

            String fromVersion = extractMcFromModVersion(metaVersion);
            if (fromVersion != null) {
                return fromVersion;
            }
        } catch (Exception ignored) {
        }

        return "unknown";
    }

    private static String getGameMinecraftVersion() {
        try {
            // Fabric exposes Minecraft itself as a mod. Its metadata version is the actual
            // game version, independent of launcher profile names such as
            // "fabric-loader-0.19.3-26.2".
            String metadataVersion = FabricLoader.getInstance()
                    .getModContainer("minecraft")
                    .map(c -> c.getMetadata().getVersion().getFriendlyString())
                    .map(UpdateChecker::normalizeMcVersion)
                    .orElse(null);
            if (metadataVersion != null) return metadataVersion;

            net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
            if (mc != null) {
                String v = normalizeMcVersion(mc.getLaunchedVersion());
                if (v != null) return v;
            }

            return null;
        } catch (Throwable t) {
            return null;
        }
    }

    private static String extractMcFromModVersion(String version) {
        if (version == null) return null;
        int idx = version.indexOf("+mc");
        if (idx >= 0 && idx + 3 < version.length()) {
            return trimToNull(version.substring(idx + 3));
        }
        return null;
    }

    private static String normalizeMcVersion(String version) {
        String v = trimToNull(version);
        if (v == null) return null;

        // Be forgiving: accept values like "mc1.21.11" or "Minecraft 1.21.11".
        var m = java.util.regex.Pattern
                .compile("(\\d+\\.\\d+(?:\\.\\d+)*)")
                .matcher(v);
        if (m.find()) {
            return m.group(1);
        }
        return v;
    }

    private static String trimToNull(String s) {
        if (s == null) return null;
        String t = s.trim();
        return t.isEmpty() ? null : t;
    }

    private static String safeMessage(Exception error) {
        String message = error.getMessage();
        return message == null || message.isBlank() ? error.getClass().getSimpleName() : message;
    }

    private UpdateInfo parseAndCompare(String json, String currentVersion, String mcVersion, String builtForMcVersion) {
        JsonElement root = JsonParser.parseString(json);

        // --- Case 1: legacy update.json object (for backwards compatibility) ---
        if (root.isJsonObject()) {
            JsonObject obj = root.getAsJsonObject();

            if (obj.has("modId")) {
                String modId = obj.get("modId").getAsString();
                if (!MOD_ID.equals(modId)) return null;
            }

            JsonObject channels = obj.getAsJsonObject("channels");
            if (channels == null) return null;

            JsonObject release = channels.getAsJsonObject("release");
            if (release == null) return null;

            String mcKey = mcVersion + "-" + LOADER; // e.g. "1.21.1-fabric"
            JsonObject entry = release.getAsJsonObject(mcKey);
            if (entry == null) return null;

            String latest = getAsString(entry, "latestVersion");
            String url = getAsString(entry, "downloadUrl");
            String changelog = getAsString(entry, "changelog");
            if (changelog == null) changelog = "";
            String sha256 = firstNonBlank(
                    getAsString(entry, "sha256"),
                    getAsString(entry, "sha-256"),
                    getAsString(entry, "checksum")
            );

            if (latest == null || url == null) return null;
            if (!isNewer(latest, currentVersion)) return null;

            return new UpdateInfo(currentVersion, latest, url, changelog, sha256);
        }

        // --- Case 2: Google Sheet via opensheet.elk.sh (array of rows) ---
        if (!root.isJsonArray()) {
            return null;
        }

        JsonArray rows = root.getAsJsonArray();
        JsonObject best = null;
        String bestLatest = null;

        String wantedMc = normalizeMcVersion(mcVersion);
        String builtMc = normalizeMcVersion(builtForMcVersion);

        for (JsonElement el : rows) {
            if (!el.isJsonObject()) continue;
            JsonObject row = el.getAsJsonObject();

            String modId = trimToNull(getAsString(row, "ModId"));
            String rowMcVersion = normalizeMcVersion(getAsString(row, "MineVersio"));
            String loader = trimToNull(getAsString(row, "Loader"));
            String channel = trimToNull(getAsString(row, "Channeli"));

            if (modId == null || rowMcVersion == null || loader == null || channel == null) continue;

            if (!MOD_ID.equalsIgnoreCase(modId)) continue;
            if (wantedMc == null || !wantedMc.equals(rowMcVersion)) continue;
            if (!LOADER.equalsIgnoreCase(loader)) continue;
            if (!CHANNEL.equalsIgnoreCase(channel)) continue;

            String latest = trimToNull(getAsString(row, "UusinVersio"));
            String url = trimToNull(getAsString(row, "LatausLinkki"));
            if (latest == null || url == null) continue;

            // If multiple rows match (e.g. history rows), pick the highest latest version.
            if (bestLatest == null || isNewer(latest, bestLatest)) {
                bestLatest = latest;
                best = row;
            }
        }

        if (best == null || bestLatest == null) {
            return null;
        }

        boolean shouldOfferUpdate = isNewer(bestLatest, currentVersion);

        // Special case: same mod version number, but the jar appears to be built for a different
        // MC version than the one currently running. Offer the update so the player can get the
        // correct jar for this MC version.
        if (!shouldOfferUpdate
                && wantedMc != null
                && builtMc != null
                && !wantedMc.equals(builtMc)
                && baseVersion(bestLatest).equals(baseVersion(currentVersion))) {
            shouldOfferUpdate = true;
        }

        if (!shouldOfferUpdate) {
            return null;
        }

        String url = trimToNull(getAsString(best, "LatausLinkki"));
        String changelog = getAsString(best, "Muutosloki");
        if (changelog == null) changelog = "";
        String sha256 = firstNonBlank(
                getAsString(best, "SHA256"),
                getAsString(best, "SHA-256"),
                getAsString(best, "Sha256"),
                getAsString(best, "Checksum")
        );

        return new UpdateInfo(currentVersion, bestLatest, url, changelog, sha256);
    }

    private static String firstNonBlank(String... values) {
        for (String value : values) {
            String candidate = trimToNull(value);
            if (candidate != null) return candidate;
        }
        return null;
    }

    private String getAsString(JsonObject obj, String key) {
        if (obj == null || key == null) return null;

        JsonElement e = obj.get(key);
        if (e == null) {
            // Case-insensitive fallback (helps if sheet headers change case).
            for (var entry : obj.entrySet()) {
                if (entry.getKey() != null && entry.getKey().equalsIgnoreCase(key)) {
                    e = entry.getValue();
                    break;
                }
            }
        }
        return (e != null && !e.isJsonNull()) ? e.getAsString() : null;
    }

    private boolean isNewer(String remote, String local) {
        remote = baseVersion(remote);
        local = baseVersion(local);

        String[] r = remote.split("\\.");
        String[] l = local.split("\\.");
        int len = Math.max(r.length, l.length);
        for (int i = 0; i < len; i++) {
            int rv = i < r.length ? parseIntSafe(r[i]) : 0;
            int lv = i < l.length ? parseIntSafe(l[i]) : 0;
            if (rv != lv) return rv > lv;
        }
        return false;
    }

    private String baseVersion(String v) {
        if (v == null || v.isBlank()) return "0.0.0";
        int plus = v.indexOf('+');
        if (plus >= 0) v = v.substring(0, plus);
        int dash = v.indexOf('-');
        if (dash >= 0) v = v.substring(0, dash);
        return v.trim();
    }

    private int parseIntSafe(String s) {
        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
