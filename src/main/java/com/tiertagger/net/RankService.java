package com.tiertagger.net;

import com.google.gson.*;
import com.tiertagger.TierTaggerClient;
import com.tiertagger.util.TierUtils;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.net.URI;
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
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

/**
 * Fetches rank data for players currently visible to the client from the public Suomi Tier List API.
 */
public final class RankService {
    private static final String API_BASE = "https://data.suomitierlist.com/leaderboard/";
    private static final int PLAYER_QUERY_BATCH_SIZE = 100;
    private static final long PROFILE_CACHE_MILLIS = Duration.ofHours(24).toMillis();
    private static final long MANIFEST_INTERVAL_MILLIS = Duration.ofMinutes(1).toMillis();
    private static final long REFRESH_INTERVAL_MILLIS = MANIFEST_INTERVAL_MILLIS;
    // Schema 6 adds the server-calculated Overall position/points and its
    // leaderboard version to each cached rank profile.
    private static final int CACHE_SCHEMA_VERSION = 6;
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
            TierUtils.KIT_MACE,
            TierUtils.KIT_SPEAR
    );

    private static final RankService INSTANCE = new RankService(
            API_BASE,
            () -> FabricLoader.getInstance().getConfigDir().resolve("tiertagger-rank-profiles.json"),
            TierTaggerClient::clearNametagCache);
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
    private final String manifestEndpoint;
    private final String rankProfilesEndpoint;
    private final Supplier<Path> cacheFile;
    private final Runnable onTiersChanged;
    private final AtomicBoolean started = new AtomicBoolean(false);
    private final AtomicBoolean refreshInProgress = new AtomicBoolean(false);
    private volatile long lastSuccessfulUpdateMillis = 0;
    private volatile long nextRefreshMillis = 0;
    private volatile List<String> failedEndpoints = List.of();
    private volatile List<String> activePlayerNames = List.of();
    private final Map<String, CachedProfile> profileCache = new LinkedHashMap<>();
    private final Map<String, String> batchEtags = new HashMap<>();
    // The cache is rebuilt for every refresh so the in-memory snapshot stays current,
    // but the on-disk file only needs replacing when its persisted content changed.
    // All access is confined to the single RankService executor.
    private boolean persistentCacheDirty = false;
    private volatile long manifestVersion = -1;
    private volatile long leaderboardVersion = -1;
    private volatile String manifestEtag;
    private long lastManifestCheckMillis = 0;
    private boolean manifestCheckFailed = false;
    /** When the server last answered a request properly. Confined to the executor like the cache. */
    private long lastContactMillis = 0;
    private final AtomicReference<CompletableFuture<Boolean>> forcedRefresh = new AtomicReference<>();
    private final AtomicBoolean activePlayerRefreshScheduled = new AtomicBoolean(false);

    RankService(String apiBase, Supplier<Path> cacheFile, Runnable onTiersChanged) {
        this.manifestEndpoint = apiBase + "manifest";
        this.rankProfilesEndpoint = apiBase + "rank-profiles";
        this.cacheFile = cacheFile;
        this.onTiersChanged = onTiersChanged;
    }

    public void start() {
        if (!started.compareAndSet(false, true)) return;
        // Loading the on-disk cache must happen before the first world scan, but an
        // empty refresh can otherwise occupy this single worker for the request
        // timeout and make the first join look stalled.
        exec.execute(this::loadPersistentCache);
        nextRefreshMillis = System.currentTimeMillis() + REFRESH_INTERVAL_MILLIS;
        exec.scheduleWithFixedDelay(this::runScheduledRefresh,
                REFRESH_INTERVAL_MILLIS, REFRESH_INTERVAL_MILLIS, TimeUnit.MILLISECONDS);
    }

    /**
     * Downloads every visible player again, whatever the cache says. Calls made while one is still
     * running share its result, so repeated clicks do not pile up requests.
     *
     * @return whether everything was fetched
     */
    public CompletableFuture<Boolean> refreshNow() {
        CompletableFuture<Boolean> result = new CompletableFuture<>();
        CompletableFuture<Boolean> running = forcedRefresh.compareAndExchange(null, result);
        if (running != null) return running;
        exec.execute(() -> {
            boolean success = false;
            try {
                success = refresh(true);
            } finally {
                forcedRefresh.set(null);
                result.complete(success);
            }
        });
        return result;
    }

    public enum LookupOutcome { OK, INVALID_NAME, FAILED }

    /**
     * Ensures one player has current API data, including players outside the current world. A current
     * cached profile is reused. After {@link LookupOutcome#FAILED} an older cached profile may still exist.
     */
    public CompletableFuture<LookupOutcome> refreshPlayerNow(String playerName) {
        List<String> names = normalizeActivePlayerNames(List.of(playerName == null ? "" : playerName));
        if (names.isEmpty()) return CompletableFuture.completedFuture(LookupOutcome.INVALID_NAME);

        CompletableFuture<LookupOutcome> result = new CompletableFuture<>();
        exec.execute(() -> {
            LookupOutcome outcome = LookupOutcome.FAILED;
            try {
                List<String> failures = new ArrayList<>();
                // After a failed check, a lookup is worth a new attempt at once.
                checkManifest(manifestCheckFailed, failures);
                CachedProfile cached = profileCache.get(names.get(0).toLowerCase(Locale.ROOT));
                if (profileNeedsRefresh(cached, System.currentTimeMillis(), manifestVersion, leaderboardVersion)) {
                    // The profile itself is what counts here, not whether the version check worked.
                    failures.clear();
                    fetchProfiles(names, failures, false);
                    rebuildSnapshotFromProfileCache();
                }
                if (failures.isEmpty()) outcome = LookupOutcome.OK;
            } finally {
                result.complete(outcome);
            }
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
            refresh(false);
        }, 250, TimeUnit.MILLISECONDS);
    }

    private void runScheduledRefresh() {
        nextRefreshMillis = 0;
        try {
            refresh(false);
        } finally {
            nextRefreshMillis = System.currentTimeMillis() + REFRESH_INTERVAL_MILLIS;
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

    private boolean refresh(boolean force) {
        List<String> players = activePlayerNames;
        if (players.isEmpty() && !force) return true;
        refreshInProgress.set(true);
        List<String> failures = new ArrayList<>();
        try {
            // A temporary manifest failure must not prevent uncached players from loading.
            // Each batch is also isolated so one failure cannot omit every later player.
            checkManifest(force, failures);
            fetchProfiles(players, failures, force);
            failedEndpoints = failures.stream().distinct().toList();
            if (failures.isEmpty()) lastSuccessfulUpdateMillis = lastContactMillis;
            rebuildSnapshotFromProfileCache();
            return failures.isEmpty();
        } finally {
            refreshInProgress.set(false);
        }
    }

    private ManifestVersions fetchManifestVersions() throws IOException, InterruptedException {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(manifestEndpoint))
                .header("Accept", "application/json")
                .timeout(Duration.ofSeconds(20))
                .GET();
        if (manifestEtag != null) builder.header("If-None-Match", manifestEtag);
        HttpResponse<String> resp = http.send(builder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (resp.statusCode() == 304) return new ManifestVersions(manifestVersion, leaderboardVersion);
        if (resp.statusCode() < 200 || resp.statusCode() >= 300) throw new IOException("HTTP " + resp.statusCode());
        manifestEtag = resp.headers().firstValue("ETag").orElse(null);
        JsonObject manifest = JsonParser.parseString(resp.body()).getAsJsonObject();
        JsonElement playerRanks = manifest.get("player_ranks_version");
        JsonElement leaderboard = manifest.get("leaderboard_version");
        if (playerRanks == null) throw new IOException("Manifest has no player_ranks_version");
        return new ManifestVersions(
                playerRanks.getAsLong(),
                leaderboard != null && leaderboard.isJsonPrimitive() ? leaderboard.getAsLong() : -1
        );
    }

    private void checkManifest(boolean force, List<String> failures) {
        long now = System.currentTimeMillis();
        if (!force && now - lastManifestCheckMillis < MANIFEST_INTERVAL_MILLIS) {
            // Skipping the check says nothing about the server, so an earlier failure still stands.
            if (manifestCheckFailed) failures.add(endpointLabel(manifestEndpoint));
            return;
        }
        // Limit player-list churn to one manifest request per minute. The manifest
        // itself is cached for 60 seconds by the service, so checking more often
        // cannot provide newer information.
        lastManifestCheckMillis = now;
        try {
            ManifestVersions refreshed = fetchManifestVersions();
            if (manifestVersion != refreshed.playerRanksVersion()
                    || leaderboardVersion != refreshed.leaderboardVersion()) {
                persistentCacheDirty = true;
            }
            manifestVersion = refreshed.playerRanksVersion();
            leaderboardVersion = refreshed.leaderboardVersion();
            manifestCheckFailed = false;
            lastContactMillis = now;
        } catch (IOException | InterruptedException | RuntimeException e) {
            manifestCheckFailed = true;
            recordFailure(failures, manifestEndpoint, e);
        }
    }

    private void fetchProfiles(List<String> visible, List<String> failures, boolean forceFresh) {
        long now = System.currentTimeMillis();
        List<String> needed = visible.stream().filter(name -> {
            CachedProfile cached = profileCache.get(name.toLowerCase(Locale.ROOT));
            return forceFresh || profileNeedsRefresh(cached, now, manifestVersion, leaderboardVersion);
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
                lastContactMillis = now;
            } catch (InterruptedException e) {
                recordFailure(failures, rankProfilesEndpoint, e);
                break;
            } catch (IOException | ExecutionException | RuntimeException e) {
                recordFailure(failures, rankProfilesEndpoint, e);
            }
        }
    }

    private CompletableFuture<HttpResponse<String>> requestProfileBatch(List<String> names, boolean forceFresh) {
        String requestKey = String.join(",", names);
        JsonObject payload = new JsonObject();
        JsonArray requested = new JsonArray();
        names.forEach(requested::add);
        payload.add("names", requested);
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(rankProfilesEndpoint))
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
            names.forEach(n -> touchCachedProfile(n, now, manifestVersion, leaderboardVersion));
            return;
        }
        if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
            throw new IOException("HTTP " + resp.statusCode());
        }
        batchEtags.put(requestKey, resp.headers().firstValue("ETag").orElse(null));
        ParsedProfileResponse parsed = parseRankProfileResponse(resp.body());
        long receivedVersion = parsed.version() >= 0 ? parsed.version() : manifestVersion;
        long receivedLeaderboardVersion = parsed.leaderboardVersion() >= 0
                ? parsed.leaderboardVersion() : leaderboardVersion;
        if (parsed.version() > manifestVersion) {
            manifestVersion = parsed.version();
            persistentCacheDirty = true;
        }
        if (parsed.leaderboardVersion() > leaderboardVersion) {
            leaderboardVersion = parsed.leaderboardVersion();
            persistentCacheDirty = true;
        }
        for (String name : names) {
            String key = name.toLowerCase(Locale.ROOT);
            ProfileTiers tiers = parsed.profiles().get(key);
            // The endpoint is authoritative. An omitted name is an unranked
            // player, so cache an empty profile instead of querying Directus.
            putCachedProfile(key, new CachedProfile(
                    tiers == null ? new ProfileTiers(Map.of(), Map.of(), Map.of(), null) : tiers,
                    now,
                    receivedVersion,
                    receivedLeaderboardVersion
            ));
        }
    }

    private void touchCachedProfile(String name, long now, long version, long currentLeaderboardVersion) {
        String key = name.toLowerCase(Locale.ROOT);
        CachedProfile cached = profileCache.get(key);
        if (cached != null) {
            long refreshedVersion = version >= 0 ? version : cached.version();
            long refreshedLeaderboardVersion = currentLeaderboardVersion >= 0
                    ? currentLeaderboardVersion : cached.leaderboardVersion();
            putCachedProfile(key, new CachedProfile(cached.tiers(), now, refreshedVersion, refreshedLeaderboardVersion));
        }
    }

    private void putCachedProfile(String key, CachedProfile updated) {
        CachedProfile previous = profileCache.put(key, updated);
        if (!updated.equals(previous)) persistentCacheDirty = true;
    }

    private static boolean profileNeedsRefresh(
            CachedProfile cached,
            long now,
            long currentVersion,
            long currentLeaderboardVersion
    ) {
        if (cached == null || cached.tiers() == null) return true;
        return profileNeedsRefresh(
                cached.fetchedAtMillis(), cached.version(), cached.leaderboardVersion(),
                now, currentVersion, currentLeaderboardVersion
        );
    }

    static boolean profileNeedsRefresh(long fetchedAtMillis, long cachedVersion, long now, long currentVersion) {
        if (now - fetchedAtMillis >= PROFILE_CACHE_MILLIS) return true;
        return currentVersion >= 0 && cachedVersion != currentVersion;
    }

    static boolean profileNeedsRefresh(
            long fetchedAtMillis,
            long cachedVersion,
            long cachedLeaderboardVersion,
            long now,
            long currentVersion,
            long currentLeaderboardVersion
    ) {
        return profileNeedsRefresh(fetchedAtMillis, cachedVersion, now, currentVersion)
                || currentLeaderboardVersion >= 0
                && cachedLeaderboardVersion != currentLeaderboardVersion;
    }

    private void rebuildSnapshotFromProfileCache() {
        Map<String, Best> best = new HashMap<>();
        Map<String, Map<String, String>> current = new LinkedHashMap<>();
        Map<String, Map<String, String>> retired = new LinkedHashMap<>();
        Map<String, Map<String, String>> peaks = new LinkedHashMap<>();
        Map<String, OverallPlacement> overall = new LinkedHashMap<>();
        profileCache.forEach((name, cached) -> {
            if (cached.tiers() == null) return;
            cached.tiers().current().forEach((kit, tier) -> { putKit(current, name, kit, tier); putBest(best, name, tier, kit); });
            cached.tiers().retired().forEach((kit, tier) -> putKit(retired, name, kit, tier));
            cached.tiers().peaks().forEach((kit, tier) -> putKit(peaks, name, kit, tier));
            if (cached.tiers().overall() != null) overall.put(name, cached.tiers().overall());
        });
        replaceSnapshot(new DataSnapshot(
                Map.copyOf(best),
                immutableOrderedTierSnapshot(current),
                immutableOrderedTierSnapshot(retired),
                immutableOrderedTierSnapshot(peaks),
                Map.copyOf(overall)
        ));
        persistProfileCache();
    }

    private void loadPersistentCache() {
        Path path = cacheFile.get();
        try {
            if (!Files.isRegularFile(path) || Files.size(path) > MAX_CACHE_BYTES) return;
            ProfileCacheFile file = CACHE_GSON.fromJson(Files.readString(path, StandardCharsets.UTF_8), ProfileCacheFile.class);
            if (file == null || file.schemaVersion() != CACHE_SCHEMA_VERSION || file.profiles() == null) return;
            profileCache.putAll(file.profiles());
            manifestVersion = file.manifestVersion();
            leaderboardVersion = file.leaderboardVersion();
            persistentCacheDirty = false;
            lastSuccessfulUpdateMillis = file.profiles().values().stream()
                    .mapToLong(CachedProfile::fetchedAtMillis).max().orElse(0);
            rebuildSnapshotFromProfileCache();
        } catch (IOException | RuntimeException ignored) { }
    }

    private void persistProfileCache() {
        if (!persistentCacheDirty) return;
        Path path = cacheFile.get();
        try {
            Path parent = path.toAbsolutePath().getParent();
            if (parent != null) Files.createDirectories(parent);
            Path temporary = path.resolveSibling(path.getFileName() + ".tmp");
            Files.writeString(temporary, CACHE_GSON.toJson(new ProfileCacheFile(
                    CACHE_SCHEMA_VERSION,
                    manifestVersion,
                    leaderboardVersion,
                    Map.copyOf(profileCache)
            )), StandardCharsets.UTF_8);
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
        JsonElement leaderboardVersionElement = root.get("leaderboard_version");
        long responseLeaderboardVersion = leaderboardVersionElement != null && leaderboardVersionElement.isJsonPrimitive()
                ? leaderboardVersionElement.getAsLong() : -1;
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
            OverallPlacement overall = parseProfileOverall(profile.get("overall"));
            result.put(name.toLowerCase(Locale.ROOT), new ProfileTiers(
                    Map.copyOf(current), Map.copyOf(retired), Map.copyOf(peaks), overall
            ));
        }
        return new ParsedProfileResponse(version, responseLeaderboardVersion, Map.copyOf(result));
    }

    private static OverallPlacement parseProfileOverall(JsonElement element) {
        if (element == null || !element.isJsonObject()) return null;
        JsonObject overall = element.getAsJsonObject();
        Integer position = getInteger(overall.get("position"));
        Integer points = getInteger(overall.get("points"));
        if (position == null || position < 1 || points == null || points < 0) return null;
        return new OverallPlacement(position, points);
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
        if (decision.invalidateDisplayCache()) onTiersChanged.run();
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
            case "spear" -> TierUtils.KIT_SPEAR;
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
        return key == null ? null : snapshot.nameToOverallPlacements.get(key);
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
            case "spear" -> TierUtils.KIT_SPEAR;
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
            case TierUtils.KIT_SPEAR   -> 9;
            default -> 999;
        };
    }

    private record Best(String tierCode, String kit, int score) {}

    record ProfileTiers(
            Map<String, String> current,
            Map<String, String> retired,
            Map<String, String> peaks,
            OverallPlacement overall
    ) {
        ProfileTiers(Map<String, String> current, Map<String, String> retired, Map<String, String> peaks) {
            this(current, retired, peaks, null);
        }
    }
    private record CachedProfile(
            ProfileTiers tiers,
            long fetchedAtMillis,
            long version,
            long leaderboardVersion
    ) {}
    private record ParsedProfileResponse(
            long version,
            long leaderboardVersion,
            Map<String, ProfileTiers> profiles
    ) {}
    private record ProfileCacheFile(
            int schemaVersion,
            long manifestVersion,
            long leaderboardVersion,
            Map<String, CachedProfile> profiles
    ) {}
    private record ManifestVersions(long playerRanksVersion, long leaderboardVersion) {}

    record ParsedStats(
            Map<String, Map<String, String>> retired,
            Map<String, Map<String, String>> peaks
    ) {}

    private record DataSnapshot(
            Map<String, Best> nameToBest,
            Map<String, Map<String, String>> nameToKits,
            Map<String, Map<String, String>> nameToRetiredKits,
            Map<String, Map<String, String>> nameToPeakKits,
            Map<String, OverallPlacement> nameToOverallPlacements
    ) {
        private static DataSnapshot empty() {
            return new DataSnapshot(Map.of(), Map.of(), Map.of(), Map.of(), Map.of());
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
}
