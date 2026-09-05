package com.tiertagger.net;

import com.google.gson.*;
import com.tiertagger.TierTaggerClient;
import com.tiertagger.config.ConfigManager;
import com.tiertagger.util.TierUtils;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Fetches rank data for players currently visible to the client from the public Suomi Tier List API.
 */
public final class RankService {
    private static final long DEFAULT_REFRESH_MILLIS = Duration.ofMinutes(5).toMillis();
    private static final String API_BASE = "https://data.suomitierlist.com/leaderboard/";
    private static final String MANIFEST_ENDPOINT = API_BASE + "manifest";
    private static final String RANK_PROFILES_ENDPOINT = API_BASE + "rank-profiles";
    private static final String OVERALL_ENDPOINT = API_BASE + "overall";
    private static final int PLAYER_QUERY_BATCH_SIZE = 100;
    private static final int OVERALL_PAGE_SIZE = 100;
    private static final int MAX_OVERALL_PAGES = 1_000;
    private static final long PROFILE_CACHE_MILLIS = Duration.ofHours(24).toMillis();
    private static final long MANIFEST_INTERVAL_MILLIS = Duration.ofMinutes(1).toMillis();
    private static final long OVERALL_CACHE_MILLIS = Duration.ofMinutes(1).toMillis();
    // Schema 5 invalidates entries written before rank-profiles became the
    // authoritative source for both ranked and unranked players.
    private static final int CACHE_SCHEMA_VERSION = 5;
    private static final long MAX_CACHE_BYTES = 16L * 1024L * 1024L;
    private static final Gson CACHE_GSON = new Gson();
    private static final List<String> SCORING_KITS = List.of(
            TierUtils.KIT_SWORD,
            TierUtils.KIT_AXE,
            TierUtils.KIT_NETHPOT,
            TierUtils.KIT_UHC,
            TierUtils.KIT_DIAPOT,
            TierUtils.KIT_CRYSTAL,
            TierUtils.KIT_SMP,
            TierUtils.KIT_MACE
    );

    private static final RankService INSTANCE = new RankService();
    public static RankService getInstance() { return INSTANCE; }

    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();
    private final ScheduledExecutorService exec = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "TierTagger-RankService");
        t.setDaemon(true);
        return t;
    });

    private volatile DataSnapshot snapshot = DataSnapshot.empty();
    private volatile long refreshMillis = DEFAULT_REFRESH_MILLIS;
    private volatile boolean started = false;
    private final Object scheduleLock = new Object();
    private final AtomicBoolean refreshInProgress = new AtomicBoolean(false);
    private volatile ScheduledFuture<?> scheduledRefresh;
    private volatile long scheduleGeneration = 0;
    private volatile long lastSuccessfulUpdateMillis = 0;
    private volatile long nextRefreshMillis = 0;
    private volatile List<String> failedEndpoints = List.of();
    private volatile List<String> activePlayerNames = List.of();
    private final Map<String, CachedProfile> profileCache = new LinkedHashMap<>();
    // Overall results are fetched only for /stt lookups. The normal visible-player
    // sync remains limited to compact rank-profile batches.
    private volatile Map<String, OverallPlacement> overallPlacements = Map.of();
    private long overallPlacementCacheFetchedAtMillis = 0;
    private final Map<String, String> batchEtags = new HashMap<>();
    // The cache is rebuilt for every refresh so the in-memory snapshot stays current,
    // but the on-disk file only needs replacing when its persisted content changed.
    // All access is confined to the single RankService executor.
    private boolean persistentCacheDirty = false;
    private volatile long manifestVersion = -1;
    private volatile String manifestEtag;
    private volatile long lastManifestCheckMillis = 0;
    private final AtomicBoolean activePlayerRefreshScheduled = new AtomicBoolean(false);

    private RankService() {}

    private void loadFromConfig() {
        var cfg = ConfigManager.get();
        this.refreshMillis = Duration.ofMinutes(cfg.refreshMinutes).toMillis();
    }

    public void start() {
        loadFromConfig();
        synchronized (scheduleLock) {
            if (!started) {
                started = true;
                scheduleLocked();
            }
        }
        // Loading the on-disk cache must happen before the first world scan, but an
        // empty refresh can otherwise occupy this single worker for the request
        // timeout and make the first join look stalled.
        exec.execute(this::loadPersistentCache);
    }

    public void refreshNow() {
        exec.execute(this::refresh);
    }

    /**
     * Ensures one player has current API data. Fresh positive cache entries are
     * reused; missing, negative, expired, and version-stale entries are fetched.
     * This lets {@code /stt <player>} look up players outside the current world.
     */
    public CompletableFuture<Boolean> refreshPlayerNow(String playerName) {
        List<String> names = normalizeActivePlayerNames(List.of(playerName == null ? "" : playerName));
        if (names.isEmpty()) return CompletableFuture.completedFuture(false);

        CompletableFuture<Boolean> result = new CompletableFuture<>();
        exec.execute(() -> {
            List<String> failures = new ArrayList<>();
            try {
                try {
                    refreshManifestIfDue();
                } catch (IOException | InterruptedException | RuntimeException e) {
                    recordFailure(failures, MANIFEST_ENDPOINT, e);
                }
                String key = names.get(0).toLowerCase(Locale.ROOT);
                CachedProfile cached = profileCache.get(key);
                boolean needsFreshProfile = cached == null
                        || cached.tiers() == null
                        || profileNeedsRefresh(cached, System.currentTimeMillis(), manifestVersion);
                if (needsFreshProfile) fetchProfiles(names, failures, false);
                failedEndpoints = failures.stream().distinct().toList();
                rebuildSnapshotFromProfileCache();
                result.complete(failures.isEmpty());
            } catch (RuntimeException e) {
                recordFailure(failures, RANK_PROFILES_ENDPOINT, e);
                failedEndpoints = failures.stream().distinct().toList();
                result.complete(false);
            }
        });
        return result;
    }

    /**
     * Refreshes the cached Overall placements independently of a player-profile
     * lookup. This can take several cursor pages, so callers should open their
     * UI from {@link #refreshPlayerNow(String)} first and update it on completion.
     */
    public CompletableFuture<Boolean> refreshOverallPlacementsNow() {
        CompletableFuture<Boolean> result = new CompletableFuture<>();
        exec.execute(() -> {
            List<String> failures = new ArrayList<>();
            refreshOverallPlacements(failures);
            if (!failures.isEmpty()) {
                failedEndpoints = failures.stream().distinct().toList();
            }
            result.complete(failures.isEmpty());
        });
        return result;
    }

    /**
     * Replaces the set of players whose tiers this client needs. The public API is queried only
     * for these names, rather than downloading the complete ranking database.
     */
    public void setActivePlayerNames(Collection<String> playerNames) {
        List<String> normalized = normalizeActivePlayerNames(playerNames);
        if (normalized.equals(activePlayerNames)) return;
        activePlayerNames = normalized;
        if (normalized.isEmpty()) return;
        // Player-info packets can arrive over several ticks. Coalesce that short burst, but do
        // not apply the old multi-second jitter that left newly joined worlds without tags.
        if (!activePlayerRefreshScheduled.compareAndSet(false, true)) return;
        exec.schedule(() -> {
            activePlayerRefreshScheduled.set(false);
            refresh();
        }, 250, TimeUnit.MILLISECONDS);
    }

    public void reschedule() {
        loadFromConfig();
        synchronized (scheduleLock) {
            if (!started) return;
            if (scheduledRefresh != null) scheduledRefresh.cancel(false);
            scheduleLocked();
        }
    }

    private void scheduleLocked() {
        long generation = nextScheduleGeneration(scheduleGeneration);
        scheduleGeneration = generation;
        long interval = Math.min(refreshMillis, MANIFEST_INTERVAL_MILLIS);
        nextRefreshMillis = System.currentTimeMillis() + interval;
        scheduledRefresh = exec.scheduleWithFixedDelay(
                () -> runScheduledRefresh(generation, interval),
                interval,
                interval,
                TimeUnit.MILLISECONDS
        );
    }

    private void runScheduledRefresh(long generation, long interval) {
        if (!isCurrentSchedule(generation, scheduleGeneration)) return;
        nextRefreshMillis = 0;
        try {
            refresh();
        } finally {
            if (isCurrentSchedule(generation, scheduleGeneration)) {
                nextRefreshMillis = System.currentTimeMillis() + interval;
            }
        }
    }

    public SyncStatus getSyncStatus() {
        DataSnapshot current = snapshot;
        Set<String> loadedActivePlayers = new HashSet<>();
        for (String name : activePlayerNames) {
            String key = name.toLowerCase(Locale.ROOT);
            if (current.nameToKits.containsKey(key)
                    || current.nameToRetiredKits.containsKey(key)
                    || current.nameToPeakKits.containsKey(key)) {
                loadedActivePlayers.add(key);
            }
        }
        return new SyncStatus(
                lastSuccessfulUpdateMillis,
                failedEndpoints,
                loadedActivePlayers.size(),
                activePlayerNames.size(),
                lastSuccessfulUpdateMillis == 0 ? -1 : Math.max(0, System.currentTimeMillis() - lastSuccessfulUpdateMillis),
                nextRefreshMillis,
                refreshInProgress.get()
        );
    }

    public String getBestLabelForName(String name) {
        // Returns the tier+kit, e.g., "HT2 Sword" (kit name decoded for display)
        if (name == null) return null;
        Best b = snapshot.nameToBest.get(name.toLowerCase(Locale.ROOT));
        if (b == null) return null;
        String kitDisp = displayTabNameForUser(decodeTabName(b.kit));
        return b.tierCode + " " + kitDisp;
    }

    public String getBestTierCodeForName(String name) {
        if (name == null) return null;
        Best b = snapshot.nameToBest.get(name.toLowerCase(Locale.ROOT));
        return b == null ? null : b.tierCode;
    }

    public String getBestKitNameForName(String name) {
        if (name == null) return null;
        Best b = snapshot.nameToBest.get(name.toLowerCase(Locale.ROOT));
        return b == null ? null : displayTabNameForUser(decodeTabName(b.kit));
    }

    public Map<String, String> getAllKitTiersForName(String name) {
        if (name == null) return Map.of();
        Map<String, String> m = snapshot.nameToKits.get(name.toLowerCase(Locale.ROOT));
        return m == null ? Map.of() : m;
    }

    private void refresh() {
        if (!refreshInProgress.compareAndSet(false, true)) return;
        List<String> players = activePlayerNames;
        List<String> failures = new ArrayList<>();
        try {
            if (players.isEmpty()) return;
            try {
                refreshManifestIfDue();
            } catch (IOException | InterruptedException | RuntimeException e) {
                recordFailure(failures, MANIFEST_ENDPOINT, e);
            }
            // A temporary manifest failure must not prevent uncached players from loading.
            // Each batch is also isolated so one failure cannot omit every later player.
            fetchProfiles(players, failures, false);
            failedEndpoints = failures.stream().distinct().toList();
            rebuildSnapshotFromProfileCache();
        } finally {
            refreshInProgress.set(false);
        }
    }

    private long fetchManifestVersion() throws IOException, InterruptedException {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(MANIFEST_ENDPOINT))
                .header("Accept", "application/json")
                .timeout(Duration.ofSeconds(20))
                .GET();
        if (manifestEtag != null) builder.header("If-None-Match", manifestEtag);
        HttpResponse<String> resp = http.send(builder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (resp.statusCode() == 304) return manifestVersion;
        if (resp.statusCode() < 200 || resp.statusCode() >= 300) throw new IOException("HTTP " + resp.statusCode());
        manifestEtag = resp.headers().firstValue("ETag").orElse(null);
        JsonElement version = JsonParser.parseString(resp.body()).getAsJsonObject().get("player_ranks_version");
        if (version == null) throw new IOException("Manifest has no player_ranks_version");
        return version.getAsLong();
    }

    private void refreshManifestIfDue() throws IOException, InterruptedException {
        long now = System.currentTimeMillis();
        if (lastManifestCheckMillis > 0 && now - lastManifestCheckMillis < MANIFEST_INTERVAL_MILLIS) return;
        // Limit player-list churn to one manifest request per minute. The manifest
        // itself is cached for 60 seconds by the service, so checking more often
        // cannot provide newer information.
        lastManifestCheckMillis = now;
        long refreshedVersion = fetchManifestVersion();
        if (manifestVersion != refreshedVersion) persistentCacheDirty = true;
        manifestVersion = refreshedVersion;
    }

    private void fetchProfiles(List<String> visible, List<String> failures, boolean forceFresh) {
        long now = System.currentTimeMillis();
        List<String> needed = visible.stream().filter(name -> {
            CachedProfile cached = profileCache.get(name.toLowerCase(Locale.ROOT));
            return forceFresh || profileNeedsRefresh(cached, now, manifestVersion);
        }).toList();

        // Start every <=100 player request first.  A 200-player server therefore
        // waits for the slowest of two requests, rather than their combined time.
        List<List<String>> batches = new ArrayList<>();
        List<CompletableFuture<HttpResponse<String>>> requests = new ArrayList<>();
        for (int start = 0; start < needed.size(); start += PLAYER_QUERY_BATCH_SIZE) {
            List<String> batch = List.copyOf(needed.subList(start, Math.min(start + PLAYER_QUERY_BATCH_SIZE, needed.size())));
            batches.add(batch);
            requests.add(requestProfileBatch(batch, forceFresh));
        }
        for (int index = 0; index < batches.size(); index++) {
            try {
                applyProfileBatch(batches.get(index), requests.get(index).get(), now);
            } catch (InterruptedException e) {
                recordFailure(failures, RANK_PROFILES_ENDPOINT, e);
                break;
            } catch (IOException | ExecutionException | RuntimeException e) {
                recordFailure(failures, RANK_PROFILES_ENDPOINT, e);
            }
        }
    }

    private CompletableFuture<HttpResponse<String>> requestProfileBatch(List<String> names, boolean forceFresh) {
        String requestKey = String.join(",", names);
        JsonObject payload = new JsonObject();
        JsonArray requested = new JsonArray();
        names.forEach(requested::add);
        payload.add("names", requested);
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(RANK_PROFILES_ENDPOINT))
                .header("Accept", "application/json").header("Content-Type", "application/json")
                .timeout(Duration.ofSeconds(20)).POST(HttpRequest.BodyPublishers.ofString(payload.toString(), StandardCharsets.UTF_8));
        String etag = forceFresh ? null : batchEtags.get(requestKey);
        if (etag != null) builder.header("If-None-Match", etag);
        if (forceFresh) builder.header("Cache-Control", "no-cache");
        return http.sendAsync(builder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    private void applyProfileBatch(List<String> names, HttpResponse<String> resp, long now) throws IOException {
        String requestKey = String.join(",", names);
        if (resp.statusCode() == 429) throw new IOException("HTTP 429");
        if (resp.statusCode() == 304) {
            names.forEach(n -> touchCachedProfile(n, now, manifestVersion));
            return;
        }
        if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
            throw new IOException("HTTP " + resp.statusCode());
        }
        batchEtags.put(requestKey, resp.headers().firstValue("ETag").orElse(null));
        ParsedProfileResponse parsed = parseRankProfileResponse(resp.body());
        long receivedVersion = parsed.version() >= 0 ? parsed.version() : manifestVersion;
        if (parsed.version() > manifestVersion) {
            manifestVersion = parsed.version();
            persistentCacheDirty = true;
        }
        for (String name : names) {
            String key = name.toLowerCase(Locale.ROOT);
            ProfileTiers tiers = parsed.profiles().get(key);
            // The endpoint is authoritative. An omitted name is an unranked
            // player, so cache an empty profile instead of querying Directus.
            putCachedProfile(key, new CachedProfile(
                    tiers == null ? new ProfileTiers(Map.of(), Map.of(), Map.of()) : tiers,
                    now,
                    receivedVersion
            ));
        }
    }

    /**
     * Loads the server-calculated Overall positions and points for {@code /stt}.
     * This deliberately consumes the public cursor API rather than raw Directus
     * collections, so the client cannot diverge from the website's score/order.
     */
    private void refreshOverallPlacements(List<String> failures) {
        long now = System.currentTimeMillis();
        if (now - overallPlacementCacheFetchedAtMillis < OVERALL_CACHE_MILLIS) return;

        try {
            Map<String, OverallPlacement> received = new LinkedHashMap<>();
            Set<String> seenCursors = new HashSet<>();
            String cursor = null;
            long responseVersion = -1;
            for (int pageNumber = 0; pageNumber < MAX_OVERALL_PAGES; pageNumber++) {
                HttpResponse<String> response = requestOverallPage(cursor).get();
                if (response.statusCode() < 200 || response.statusCode() >= 300) {
                    throw new IOException("HTTP " + response.statusCode());
                }
                OverallPage page = parseOverallPage(response.body());
                if (responseVersion >= 0 && page.version() != responseVersion) {
                    throw new IOException("Overall leaderboard changed while paging");
                }
                responseVersion = page.version();
                for (OverallEntry entry : page.entries()) {
                    received.put(entry.playerKey(), new OverallPlacement(entry.position(), entry.score()));
                }
                cursor = page.nextCursor();
                if (cursor == null) break;
                if (!seenCursors.add(cursor)) throw new IOException("Overall leaderboard returned a repeated cursor");
            }
            if (cursor != null) throw new IOException("Overall leaderboard exceeded " + MAX_OVERALL_PAGES + " pages");
            overallPlacements = Map.copyOf(received);
            overallPlacementCacheFetchedAtMillis = now;
        } catch (IOException | InterruptedException | ExecutionException | RuntimeException e) {
            recordFailure(failures, OVERALL_ENDPOINT, e);
        }
    }

    private CompletableFuture<HttpResponse<String>> requestOverallPage(String cursor) {
        String endpoint = OVERALL_ENDPOINT + "?limit=" + OVERALL_PAGE_SIZE;
        if (cursor != null) {
            endpoint += "&cursor=" + URLEncoder.encode(cursor, StandardCharsets.UTF_8);
        }
        return http.sendAsync(HttpRequest.newBuilder(URI.create(endpoint))
                .header("Accept", "application/json")
                .timeout(Duration.ofSeconds(20))
                .GET()
                .build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    static OverallPage parseOverallPage(String json) {
        JsonElement rootElement = JsonParser.parseString(json);
        if (!rootElement.isJsonObject()) throw new JsonParseException("Overall response must be an object");
        JsonObject root = rootElement.getAsJsonObject();
        JsonElement versionElement = root.get("version");
        JsonElement entriesElement = root.get("entries");
        if (versionElement == null || !versionElement.isJsonPrimitive()) {
            throw new JsonParseException("Overall response must contain a version");
        }
        if (entriesElement == null || !entriesElement.isJsonArray()) {
            throw new JsonParseException("Overall response must contain entries");
        }
        List<OverallEntry> entries = new ArrayList<>();
        for (JsonElement entryElement : entriesElement.getAsJsonArray()) {
            if (!entryElement.isJsonObject()) continue;
            JsonObject entry = entryElement.getAsJsonObject();
            String playerKey = normalizePlayerKey(getString(entry.get("player_name")));
            Integer position = getInteger(entry.get("position"));
            Integer score = getInteger(entry.get("score"));
            if (playerKey == null || position == null || position < 1 || score == null || score < 0) continue;
            entries.add(new OverallEntry(playerKey, position, score));
        }
        return new OverallPage(
                versionElement.getAsLong(),
                List.copyOf(entries),
                trimToNull(getString(root.get("next_cursor")))
        );
    }

    private void touchCachedProfile(String name, long now, long version) {
        String key = name.toLowerCase(Locale.ROOT);
        CachedProfile cached = profileCache.get(key);
        if (cached != null) {
            long refreshedVersion = version >= 0 ? version : cached.version();
            putCachedProfile(key, new CachedProfile(cached.tiers(), now, refreshedVersion));
        }
    }

    private void putCachedProfile(String key, CachedProfile updated) {
        CachedProfile previous = profileCache.put(key, updated);
        if (!updated.equals(previous)) persistentCacheDirty = true;
    }

    private static boolean profileNeedsRefresh(CachedProfile cached, long now, long currentVersion) {
        if (cached == null) return true;
        return profileNeedsRefresh(cached.fetchedAtMillis(), cached.version(), now, currentVersion);
    }

    static boolean profileNeedsRefresh(long fetchedAtMillis, long cachedVersion, long now, long currentVersion) {
        if (now - fetchedAtMillis >= PROFILE_CACHE_MILLIS) return true;
        return currentVersion >= 0 && cachedVersion != currentVersion;
    }

    private void rebuildSnapshotFromProfileCache() {
        Map<String, Best> best = new HashMap<>();
        Map<String, Map<String, String>> current = new LinkedHashMap<>();
        Map<String, Map<String, String>> retired = new LinkedHashMap<>();
        Map<String, Map<String, String>> peaks = new LinkedHashMap<>();
        profileCache.forEach((name, cached) -> {
            if (cached.tiers() == null) return;
            cached.tiers().current().forEach((kit, tier) -> { putKit(current, name, kit, tier); putBest(best, name, tier, kit); });
            cached.tiers().retired().forEach((kit, tier) -> putKit(retired, name, kit, tier));
            cached.tiers().peaks().forEach((kit, tier) -> putKit(peaks, name, kit, tier));
        });
        replaceSnapshot(new DataSnapshot(Map.copyOf(best), immutableOrderedTierSnapshot(current), immutableOrderedTierSnapshot(retired), immutableOrderedTierSnapshot(peaks)));
        persistProfileCache();
    }

    private void loadPersistentCache() {
        Path path = FabricLoader.getInstance().getConfigDir().resolve("tiertagger-rank-profiles.json");
        try {
            if (!Files.isRegularFile(path) || Files.size(path) > MAX_CACHE_BYTES) return;
            ProfileCacheFile file = CACHE_GSON.fromJson(Files.readString(path, StandardCharsets.UTF_8), ProfileCacheFile.class);
            if (file == null || file.schemaVersion() != CACHE_SCHEMA_VERSION || file.profiles() == null) return;
            profileCache.putAll(file.profiles());
            manifestVersion = file.manifestVersion();
            persistentCacheDirty = false;
            rebuildSnapshotFromProfileCache();
        } catch (IOException | RuntimeException ignored) { }
    }

    private void persistProfileCache() {
        if (!persistentCacheDirty) return;
        Path path = FabricLoader.getInstance().getConfigDir().resolve("tiertagger-rank-profiles.json");
        try {
            Path parent = path.toAbsolutePath().getParent();
            if (parent != null) Files.createDirectories(parent);
            Path temporary = path.resolveSibling(path.getFileName() + ".tmp");
            Files.writeString(temporary, CACHE_GSON.toJson(new ProfileCacheFile(CACHE_SCHEMA_VERSION, manifestVersion, Map.copyOf(profileCache))), StandardCharsets.UTF_8);
            try { Files.move(temporary, path, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE); }
            catch (AtomicMoveNotSupportedException ignored) { Files.move(temporary, path, StandardCopyOption.REPLACE_EXISTING); }
            persistentCacheDirty = false;
        } catch (IOException | RuntimeException ignored) { }
    }

    static Map<String, ProfileTiers> parseRankProfiles(String json) {
        return parseRankProfileResponse(json).profiles();
    }

    private static ParsedProfileResponse parseRankProfileResponse(String json) {
        JsonObject root = JsonParser.parseString(json).getAsJsonObject();
        JsonElement profilesElement = root.get("profiles");
        if (profilesElement == null || !profilesElement.isJsonArray()) throw new JsonParseException("rank-profiles response must contain profiles");
        JsonElement versionElement = root.get("version");
        long version = versionElement != null && versionElement.isJsonPrimitive()
                ? versionElement.getAsLong() : -1;
        Map<String, ProfileTiers> result = new LinkedHashMap<>();
        for (JsonElement element : profilesElement.getAsJsonArray()) {
            if (!element.isJsonObject()) continue;
            JsonObject profile = element.getAsJsonObject();
            String name = trimToNull(getString(profile.get("player_name")));
            if (name == null) name = trimToNull(getString(profile.get("name")));
            JsonElement modesElement = profile.get("modes");
            // The public endpoint exposes the compact contract as
            // { name, tiers: { sword: { active, peak, retired } } }. Keep
            // accepting the original modes/placements form for compatibility
            // with cached/test responses from the first endpoint revision.
            if (modesElement == null || !modesElement.isJsonObject()) modesElement = profile.get("tiers");
            if (name == null || modesElement == null || !modesElement.isJsonObject()) continue;
            Map<String, String> current = new LinkedHashMap<>(), retired = new LinkedHashMap<>(), peaks = new LinkedHashMap<>();
            for (Map.Entry<String, JsonElement> mode : modesElement.getAsJsonObject().entrySet()) {
                String kit = kitFromSlug(mode.getKey());
                if (kit == null || !mode.getValue().isJsonObject()) continue;
                JsonObject data = mode.getValue().getAsJsonObject();
                String retiredTier = normalizeRetiredTier(firstString(data, "retired", "retired_tier"));
                if (retiredTier != null) retired.put(kit, retiredTier);
                String peak = normalizeTier(firstString(data, "peak", "peak_tier"));
                if (peak != null) peaks.put(kit, peak);
                String active = normalizeTier(getString(data.get("active")));
                if (active == null) {
                    JsonElement placements = data.get("placements");
                    if (placements != null && placements.isJsonArray() && !placements.getAsJsonArray().isEmpty()) {
                        active = normalizeTier(getString(placements.getAsJsonArray().get(0).getAsJsonObject().get("tier")));
                    }
                }
                if (active != null) current.put(kit, active);
            }
            result.put(name.toLowerCase(Locale.ROOT), new ProfileTiers(Map.copyOf(current), Map.copyOf(retired), Map.copyOf(peaks)));
        }
        return new ParsedProfileResponse(version, Map.copyOf(result));
    }

    private static String firstString(JsonObject object, String preferredKey, String fallbackKey) {
        String preferred = getString(object.get(preferredKey));
        return preferred != null ? preferred : getString(object.get(fallbackKey));
    }

    private void replaceSnapshot(DataSnapshot next) {
        DataSnapshot previous = snapshot;
        RefreshDecision decision = refreshDecision(true, !next.equals(previous));
        if (!decision.commitSnapshot()) return;
        snapshot = next;
        lastSuccessfulUpdateMillis = System.currentTimeMillis();
        if (decision.invalidateDisplayCache()) TierTaggerClient.clearNametagCache();
    }


    private static List<String> normalizeActivePlayerNames(Collection<String> playerNames) {
        if (playerNames == null || playerNames.isEmpty()) return List.of();
        Map<String, String> unique = new TreeMap<>();
        for (String name : playerNames) {
            String trimmed = trimToNull(name);
            if (trimmed == null || !trimmed.matches("[A-Za-z0-9_]{1,16}")) continue;
            unique.putIfAbsent(trimmed.toLowerCase(Locale.ROOT), trimmed);
        }
        return List.copyOf(unique.values());
    }

    private static void recordFailure(List<String> failures, String endpoint, Exception error) {
        failures.add(endpointLabel(endpoint));
        if (error instanceof InterruptedException) Thread.currentThread().interrupt();
    }

    static RefreshDecision refreshDecision(boolean allEndpointsSucceeded, boolean snapshotChanged) {
        return new RefreshDecision(allEndpointsSucceeded, allEndpointsSucceeded && snapshotChanged);
    }

    static long nextScheduleGeneration(long currentGeneration) {
        return currentGeneration + 1;
    }

    static boolean isCurrentSchedule(long scheduledGeneration, long currentGeneration) {
        return scheduledGeneration == currentGeneration;
    }

    private static String endpointLabel(String endpoint) {
        if (endpoint == null) return "unknown";
        int slash = endpoint.lastIndexOf('/');
        return displayTabNameForUser(decodeTabName(slash >= 0 ? endpoint.substring(slash + 1) : endpoint));
    }

    static void parsePlacements(
            String json,
            Map<String, Best> aggregateBest,
            Map<String, Map<String, String>> aggregateKits
    ) {
        for (JsonElement element : directusData(json, "placements")) {
            if (!element.isJsonObject()) continue;
            JsonObject placement = element.getAsJsonObject();
            Integer tier = getInteger(placement.get("tier"));
            String rank = getString(placement.get("rank"));
            String player = nestedString(placement, "player_id", "current_name");
            String kit = kitFromSlug(nestedString(placement, "game_mode_id", "slug"));
            if (tier == null || kit == null || player == null) continue;
            String tierCode = hlToTierCode(rank, tier);
            if (tierCode == null) continue;
            putBest(aggregateBest, player, tierCode, kit);
            putKit(aggregateKits, player, kit, tierCode);
        }
    }

    static ParsedStats parseStats(String json) {
        Map<String, Map<String, String>> retired = new LinkedHashMap<>();
        Map<String, Map<String, String>> peaks = new LinkedHashMap<>();
        for (JsonElement element : directusData(json, "player_mode_stats")) {
            if (!element.isJsonObject()) continue;
            JsonObject stat = element.getAsJsonObject();
            String player = nestedString(stat, "player_id", "current_name");
            String kit = kitFromSlug(nestedString(stat, "game_mode_id", "slug"));
            if (player == null || kit == null) continue;

            String retiredTier = normalizeRetiredTier(getString(stat.get("retired_tier")));
            if (retiredTier != null) putKit(retired, player, kit, retiredTier);
            String peakTier = normalizeTier(getString(stat.get("peak_tier")));
            if (peakTier != null) putKit(peaks, player, kit, peakTier);
        }
        return new ParsedStats(
                immutableOrderedTierSnapshot(retired),
                immutableOrderedTierSnapshot(peaks)
        );
    }

    static Map<String, Map<String, String>> parsePlacementTiers(String json) {
        Map<String, Best> best = new HashMap<>();
        Map<String, Map<String, String>> tiers = new LinkedHashMap<>();
        parsePlacements(json, best, tiers);
        return immutableOrderedTierSnapshot(tiers);
    }

    private static String normalizeRetiredTier(String value) {
        String raw = trimToNull(value);
        if (raw == null) return null;
        if (raw.regionMatches(true, 0, "R", 0, 1)) raw = raw.substring(1);
        String tier = normalizeTier(raw);
        return tier == null ? null : "R" + tier;
    }

    private static JsonArray directusData(String json, String collection) {
        JsonElement root = JsonParser.parseString(json);
        if (!root.isJsonObject()) throw new JsonParseException("Directus response must be an object");
        JsonElement data = root.getAsJsonObject().get("data");
        if (data == null || !data.isJsonArray()) {
            throw new JsonParseException("Directus " + collection + " response must contain a data array");
        }
        return data.getAsJsonArray();
    }

    private static String nestedString(JsonObject object, String relation, String field) {
        JsonElement relationElement = object.get(relation);
        if (relationElement == null || !relationElement.isJsonObject()) return null;
        return trimToNull(getString(relationElement.getAsJsonObject().get(field)));
    }

    private static Integer getInteger(JsonElement element) {
        if (element == null || element.isJsonNull()) return null;
        try {
            return element.getAsInt();
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    private static String kitFromSlug(String slug) {
        if (slug == null) return null;
        return switch (slug.trim().toLowerCase(Locale.ROOT)) {
            case "sword", "beast" -> TierUtils.KIT_SWORD;
            case "axe" -> TierUtils.KIT_AXE;
            case "nethpot" -> TierUtils.KIT_NETHPOT;
            case "uhc" -> TierUtils.KIT_UHC;
            case "diapot" -> TierUtils.KIT_DIAPOT;
            case "crystal" -> TierUtils.KIT_CRYSTAL;
            case "smp" -> TierUtils.KIT_SMP;
            case "mace" -> TierUtils.KIT_MACE;
            default -> null;
        };
    }

    private static String getString(JsonElement e) {
        return (e == null || e.isJsonNull()) ? null : e.getAsString();
    }

    private static String normalizePlayerKey(String name) {
        String trimmed = trimToNull(name);
        return trimmed == null ? null : trimmed.toLowerCase(Locale.ROOT);
    }

    private static String trimToNull(String s) {
        if (s == null) return null;
        String trimmed = s.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static String hlToTierCode(String hOrL, int n) {
        if (hOrL == null || n < 1 || n > 5) return null;
        String x = hOrL.trim();
        if (x.equalsIgnoreCase("H") || x.toLowerCase(Locale.ROOT).startsWith("h")) return "HT" + n;
        if (x.equalsIgnoreCase("L") || x.toLowerCase(Locale.ROOT).startsWith("l")) return "LT" + n;
        return normalizeTier(x); // fallback if already HTn/LTn form
    }

    private static void putBest(Map<String, Best> aggregate, String playerName, String tierCode, String kitNameEncoded) {
        if (playerName == null || playerName.isBlank() || tierCode == null) return;
        int score = TierUtils.tierScore(tierCode);
        if (score == Integer.MAX_VALUE) return;
        String key = playerName.toLowerCase(Locale.ROOT);
        Best existing = aggregate.get(key);
        if (existing == null || score < existing.score) {
            aggregate.put(key, new Best(tierCode, kitNameEncoded, score));
        }
    }

    private static void putKit(Map<String, Map<String, String>> aggregateKits, String playerName, String canonicalKit, String tierCode) {
        if (playerName == null || playerName.isBlank() || canonicalKit == null || canonicalKit.isBlank() || tierCode == null) return;
        aggregateKits.computeIfAbsent(playerName.toLowerCase(Locale.ROOT), k -> new LinkedHashMap<>())
                .put(canonicalKit, tierCode);
    }

    private static String normalizeTier(String s) {
        if (s == null) return null;
        String x = s.trim();
        // Common forms: HT1, LT2, "HT 1", "High Tier 1", "Low Tier 2"
        x = x.replaceAll("(?i)high\\s*tier", "HT");
        x = x.replaceAll("(?i)low\\s*tier", "LT");
        x = x.replaceAll("\\s+", "");
        var m = java.util.regex.Pattern.compile("(?i)^(HT|LT)\s*([1-5])$").matcher(x);
        if (m.find()) {
            return m.group(1).toUpperCase(Locale.ROOT) + m.group(2);
        }
        return null;
    }

    public String getOverallTierForName(String name) {
        OverallBest b = getOverallBestForName(name);
        return b == null ? null : b.tierCode;
    }

    public OverallBest getOverallBestForName(String name) {
        String key = normalizePlayerKey(name);
        if (key == null) return null;
        DataSnapshot current = snapshot;
        return overallBestForTiers(resolveBaselineTiers(
                current.nameToKits.getOrDefault(key, Map.of()),
                current.nameToRetiredKits.getOrDefault(key, Map.of())
        ));
    }
    
    public Map<String, String> getAllRetiredKitTiersForName(String name) {
        String key = normalizePlayerKey(name);
        if (key == null) return Map.of();
        Map<String, String> kitTiers = snapshot.nameToRetiredKits.get(key);
        return kitTiers == null ? Map.of() : kitTiers;
    }

    public Map<String, String> getPeakKitTiersForName(String name) {
        String key = normalizePlayerKey(name);
        if (key == null) return Map.of();
        DataSnapshot current = snapshot;
        Map<String, String> baseline = resolveBaselineTiers(
                current.nameToKits.getOrDefault(key, Map.of()),
                current.nameToRetiredKits.getOrDefault(key, Map.of())
        );
        return visiblePeaks(baseline, current.nameToPeakKits.getOrDefault(key, Map.of()));
    }

    public OverallPlacement getOverallPlacementForName(String name) {
        String key = normalizePlayerKey(name);
        return key == null ? null : overallPlacements.get(key);
    }

    static OverallPlacement overallPlacementForName(
            String name,
            Map<String, Map<String, String>> current,
            Map<String, Map<String, String>> retired,
            Map<String, Map<String, String>> peaks
    ) {
        String playerKey = normalizePlayerKey(name);
        if (playerKey == null) return null;

        Set<String> playerKeys = new LinkedHashSet<>();
        playerKeys.addAll(current.keySet());
        playerKeys.addAll(retired.keySet());
        playerKeys.addAll(peaks.keySet());

        Map<String, Integer> totals = new LinkedHashMap<>();
        for (String key : playerKeys) {
            int total = totalPointsForPlayer(
                    current.getOrDefault(key, Map.of()),
                    retired.getOrDefault(key, Map.of()),
                    peaks.getOrDefault(key, Map.of())
            );
            if (total > 0) totals.put(key, total);
        }

        Integer playerPoints = totals.get(playerKey);
        if (playerPoints == null) return null;

        List<Map.Entry<String, Integer>> ranked = new ArrayList<>(totals.entrySet());
        ranked.sort(Comparator
                .<Map.Entry<String, Integer>>comparingInt(Map.Entry::getValue)
                .reversed());
        for (int i = 0; i < ranked.size(); i++) {
            if (ranked.get(i).getKey().equals(playerKey)) {
                return new OverallPlacement(i + 1, playerPoints);
            }
        }
        return null;
    }

    private static int totalPointsForPlayer(
            Map<String, String> current,
            Map<String, String> retired,
            Map<String, String> peaks
    ) {
        int total = 0;
        for (String kit : SCORING_KITS) {
            int best = Math.max(TierUtils.tierPoints(current.get(kit)), TierUtils.tierPoints(retired.get(kit)));
            best = Math.max(best, TierUtils.tierPoints(peaks.get(kit)));
            total += best;
        }
        return total;
    }

    private static Map<String, Map<String, String>> immutableOrderedTierSnapshot(
            Map<String, Map<String, String>> source
    ) {
        Map<String, Map<String, String>> snapshot = new LinkedHashMap<>();
        source.forEach((player, tiers) -> snapshot.put(
                player,
                Collections.unmodifiableMap(new LinkedHashMap<>(tiers))
        ));
        return Collections.unmodifiableMap(snapshot);
    }

    static Map<String, String> visiblePeaks(Map<String, String> baseline, Map<String, String> sheetPeaks) {
        Map<String, String> visible = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : sheetPeaks.entrySet()) {
            String baselineTier = baseline.get(entry.getKey());
            if (baselineTier == null) continue;
            int baselineScore = TierUtils.tierScore(stripRetiredPrefix(baselineTier));
            int peakScore = TierUtils.tierScore(entry.getValue());
            if (peakScore < baselineScore) visible.put(entry.getKey(), entry.getValue());
        }
        return Map.copyOf(visible);
    }

    static Map<String, String> resolveBaselineTiers(Map<String, String> current, Map<String, String> retired) {
        Map<String, String> resolved = new LinkedHashMap<>(retired);
        resolved.putAll(current);
        return Map.copyOf(resolved);
    }

    static OverallBest overallBestForTiers(Map<String, String> tiers) {
        String bestKit = null;
        String bestTier = null;
        String bestBase = null;
        int bestScore = Integer.MAX_VALUE;
        for (Map.Entry<String, String> entry : tiers.entrySet()) {
            String base = stripRetiredPrefix(entry.getValue());
            int score = TierUtils.tierScore(base);
            if (score < bestScore || (score == bestScore && kitPriority(entry.getKey()) < kitPriority(bestKit))) {
                bestKit = entry.getKey();
                bestTier = entry.getValue();
                bestBase = base;
                bestScore = score;
            }
        }
        return bestKit == null ? null : new OverallBest(bestKit, bestTier, bestBase);
    }

    private static String stripRetiredPrefix(String tier) {
        return tier != null && tier.startsWith("R") ? tier.substring(1) : tier;
    }

    private static String decodeTabName(String enc) {
        if (enc == null) return null;
        try {
            return java.net.URLDecoder.decode(enc, java.nio.charset.StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            return enc;
        }
    }

    private static String displayTabNameForUser(String decodedTabName) {
        if (decodedTabName == null) return null;
        // In-game rename only: keep sheet tab names unchanged, but display Sword instead of Beast
        if (decodedTabName.contains("Beast")) return decodedTabName.replace("Beast", "Sword");
        if (decodedTabName.contains("beast")) return decodedTabName.replace("beast", "sword");
        return decodedTabName;
    }

    static Map<String, Map<String, String>> parseTierMatrix(String json, MatrixKind kind) {
        JsonElement root = JsonParser.parseString(json);
        if (!root.isJsonArray()) throw new JsonParseException("Tier sheet response must be an array");

        Map<String, Map<String, String>> mutable = new LinkedHashMap<>();
        for (JsonElement element : root.getAsJsonArray()) {
            if (!element.isJsonObject()) continue;
            JsonObject row = element.getAsJsonObject();
            Iterator<Map.Entry<String, JsonElement>> entries = row.entrySet().iterator();
            if (!entries.hasNext()) continue;
            String playerKey = normalizePlayerKey(getString(entries.next().getValue()));
            if (playerKey == null) continue;

            Map<String, String> playerTiers = mutable.computeIfAbsent(playerKey, ignored -> new LinkedHashMap<>());
            for (Map.Entry<String, JsonElement> cell : row.entrySet()) {
                String kit = matrixHeaderToKit(cell.getKey());
                if (kit == null) continue;
                String tier = trimToNull(getString(cell.getValue()));
                if (tier == null) continue;
                tier = tier.toUpperCase(Locale.ROOT);
                if (kind.accepts(tier)) playerTiers.put(kit, tier);
            }
        }

        Map<String, Map<String, String>> result = new LinkedHashMap<>();
        for (Map.Entry<String, Map<String, String>> entry : mutable.entrySet()) {
            if (!entry.getValue().isEmpty()) result.put(entry.getKey(), Map.copyOf(entry.getValue()));
        }
        return immutableOrderedTierSnapshot(result);
    }

    private static String matrixHeaderToKit(String header) {
        if (header == null) return null;
        return switch (header.trim().toLowerCase(Locale.ROOT)) {
            case "sword" -> TierUtils.KIT_SWORD;
            case "axe" -> TierUtils.KIT_AXE;
            case "nethpot" -> TierUtils.KIT_NETHPOT;
            case "uhc" -> TierUtils.KIT_UHC;
            case "diapot" -> TierUtils.KIT_DIAPOT;
            case "crystal" -> TierUtils.KIT_CRYSTAL;
            case "smp" -> TierUtils.KIT_SMP;
            case "mace" -> TierUtils.KIT_MACE;
            default -> null;
        };
    }

    enum MatrixKind {
        RETIRED("R[HL]T[1-5]"),
        PEAK("[HL]T[1-5]");

        private final java.util.regex.Pattern tierPattern;

        MatrixKind(String pattern) {
            this.tierPattern = java.util.regex.Pattern.compile(pattern);
        }

        boolean accepts(String tier) {
            return tier != null && tierPattern.matcher(tier).matches();
        }
    }

    private static int kitPriority(String kit) {
        if (kit == null) return Integer.MAX_VALUE;
        return switch (kit) {
            case TierUtils.KIT_SWORD   -> 1;
            case TierUtils.KIT_AXE     -> 2;
            case TierUtils.KIT_NETHPOT -> 3;
            case TierUtils.KIT_UHC     -> 4;
            case TierUtils.KIT_DIAPOT  -> 5;
            case TierUtils.KIT_CRYSTAL -> 6;
            case TierUtils.KIT_SMP     -> 7;
            case TierUtils.KIT_MACE    -> 8;
            default -> 999;
        };
    }

    private record Best(String tierCode, String kit, int score) {}

    record ProfileTiers(Map<String, String> current, Map<String, String> retired, Map<String, String> peaks) {}
    private record CachedProfile(ProfileTiers tiers, long fetchedAtMillis, long version) {}
    private record ParsedProfileResponse(long version, Map<String, ProfileTiers> profiles) {}
    private record ProfileCacheFile(int schemaVersion, long manifestVersion, Map<String, CachedProfile> profiles) {}

    record ParsedStats(
            Map<String, Map<String, String>> retired,
            Map<String, Map<String, String>> peaks
    ) {}

    private record DataSnapshot(
            Map<String, Best> nameToBest,
            Map<String, Map<String, String>> nameToKits,
            Map<String, Map<String, String>> nameToRetiredKits,
            Map<String, Map<String, String>> nameToPeakKits
    ) {
        private static DataSnapshot empty() {
            return new DataSnapshot(Map.of(), Map.of(), Map.of(), Map.of());
        }
    }

    public record SyncStatus(
            long lastSuccessfulUpdateMillis,
            List<String> failedEndpoints,
            int loadedPlayerCount,
            int activePlayerCount,
            long dataAgeMillis,
            long nextRefreshMillis,
            boolean refreshInProgress
    ) {}

    record RefreshDecision(boolean commitSnapshot, boolean invalidateDisplayCache) {}

    public static final class OverallBest {
        public final String kit; // canonical kit name (Sword, Axe, ...)
        public final String tierCode; // may include leading R (e.g., RHT2)
        public final String baseTierCode; // without R (e.g., HT2)
        public OverallBest(String kit, String tierCode, String baseTierCode) {
            this.kit = kit; this.tierCode = tierCode; this.baseTierCode = baseTierCode;
        }
    }

    public record OverallPlacement(int placement, int points) {}
    record OverallEntry(String playerKey, int position, int score) {}
    record OverallPage(long version, List<OverallEntry> entries, String nextCursor) {}
}
