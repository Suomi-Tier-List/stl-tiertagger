package com.tiertagger.net;

import com.google.gson.*;
import com.tiertagger.TierTaggerClient;
import com.tiertagger.config.ConfigManager;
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

/**
 * Fetches rank data from the public Suomi Tier List Directus API and provides name->rank lookup.
 */
public final class RankService {
    private static final long DEFAULT_REFRESH_MILLIS = Duration.ofMinutes(5).toMillis();
    private static final int CACHE_SCHEMA_VERSION = 1;
    private static final long MAX_CACHE_BYTES = 16L * 1024L * 1024L;
    private static final String CACHE_FILE_NAME = "tiertagger-rank-cache.json";
    private static final Gson CACHE_GSON = new Gson();
    private static final String API_BASE = "https://data.suomitierlist.com/items/";
    private static final String PLACEMENTS_ENDPOINT = API_BASE
            + "placements?limit=-1&fields=tier,rank,player_id.current_name,game_mode_id.slug";
    private static final String STATS_ENDPOINT = API_BASE
            + "player_mode_stats?limit=-1&fields=peak_tier,retired_tier,player_id.current_name,game_mode_id.slug";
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
    private EndpointCache placementsCache = EndpointCache.empty();
    private EndpointCache statsCache = EndpointCache.empty();

    private RankService() {}

    private void loadFromConfig() {
        var cfg = ConfigManager.get();
        this.refreshMillis = Duration.ofMinutes(cfg.refreshMinutes).toMillis();
    }

    public void start() {
        loadFromConfig();
        boolean bootstrap = false;
        synchronized (scheduleLock) {
            if (!started) {
                started = true;
                scheduleLocked();
                bootstrap = true;
            }
        }
        if (bootstrap) {
            exec.execute(this::loadCacheThenRefresh);
        } else {
            refreshNow();
        }
    }

    private void loadCacheThenRefresh() {
        loadPersistentCache();
        refresh();
    }

    public void refreshNow() {
        exec.execute(this::refresh);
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
        long interval = refreshMillis;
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
        Set<String> players = new HashSet<>(current.nameToKits.keySet());
        players.addAll(current.nameToRetiredKits.keySet());
        players.addAll(current.nameToPeakKits.keySet());
        return new SyncStatus(
                lastSuccessfulUpdateMillis,
                failedEndpoints,
                players.size(),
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
        List<String> failures = new ArrayList<>();
        FetchResult placementsResult = null;
        FetchResult statsResult = null;
        String placementsJson = null;
        String statsJson = null;
        Map<String, Best> aggregateBest = new HashMap<>();
        Map<String, Map<String, String>> aggregateKits = new LinkedHashMap<>();
        ParsedStats parsedStats = null;

        try {
            try {
                placementsResult = fetchJson(PLACEMENTS_ENDPOINT, placementsCache.etag());
                placementsJson = responseJson(placementsResult, placementsCache, "placements");
                parsePlacements(placementsJson, aggregateBest, aggregateKits);
            } catch (IOException | InterruptedException | RuntimeException e) {
                recordFailure(failures, "placements", e);
            }
            try {
                statsResult = fetchJson(STATS_ENDPOINT, statsCache.etag());
                statsJson = responseJson(statsResult, statsCache, "player mode stats");
                parsedStats = parseStats(statsJson);
            } catch (IOException | InterruptedException | RuntimeException e) {
                recordFailure(failures, "player mode stats", e);
            }
            failedEndpoints = List.copyOf(failures);
            RefreshDecision endpointDecision = refreshDecision(failures.isEmpty(), false);
            if (endpointDecision.commitSnapshot()) {
                DataSnapshot next = new DataSnapshot(
                        Collections.unmodifiableMap(new HashMap<>(aggregateBest)),
                        immutableOrderedTierSnapshot(aggregateKits),
                        parsedStats.retired(),
                        parsedStats.peaks()
                );
                DataSnapshot previous = snapshot;
                RefreshDecision decision = refreshDecision(true, !next.equals(previous));
                if (decision.commitSnapshot()) {
                    snapshot = next;
                    lastSuccessfulUpdateMillis = System.currentTimeMillis();
                    if (decision.invalidateDisplayCache()) TierTaggerClient.clearNametagCache();

                    placementsCache = updatedCache(placementsCache, placementsResult, placementsJson);
                    statsCache = updatedCache(statsCache, statsResult, statsJson);
                    if (!placementsResult.notModified() || !statsResult.notModified()) {
                        persistCache();
                    }
                }
            }
        } finally {
            refreshInProgress.set(false);
        }
    }

    private FetchResult fetchJson(String endpoint, String etag) throws IOException, InterruptedException {
        if (endpoint == null) throw new IOException("Missing endpoint");
        HttpRequest req = buildRequest(endpoint, etag);
        HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (resp.statusCode() == 304) {
            return new FetchResult(true, null, etag);
        }
        if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
            throw new IOException("HTTP " + resp.statusCode());
        }
        return new FetchResult(false, resp.body(), resp.headers().firstValue("ETag").orElse(null));
    }

    static HttpRequest buildRequest(String endpoint, String etag) throws IOException {
        if (endpoint == null) throw new IOException("Missing endpoint");
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(endpoint))
                .header("Accept", "application/json")
                .timeout(Duration.ofSeconds(20))
                .GET();
        if (etag != null && !etag.isBlank()) builder.header("If-None-Match", etag);
        return builder.build();
    }

    static String responseJson(FetchResult result, EndpointCache cached, String endpoint) throws IOException {
        if (!result.notModified()) {
            if (result.body() == null || result.body().isBlank()) throw new IOException("Empty " + endpoint + " response");
            return result.body();
        }
        if (cached.json() == null || cached.json().isBlank()) {
            throw new IOException("HTTP 304 without cached " + endpoint + " data");
        }
        return cached.json();
    }

    private static EndpointCache updatedCache(EndpointCache previous, FetchResult result, String json) {
        return result.notModified() ? previous : new EndpointCache(result.etag(), json);
    }

    private static DataSnapshot snapshotFromJson(String placementsJson, String statsJson) {
        Map<String, Best> aggregateBest = new HashMap<>();
        Map<String, Map<String, String>> aggregateKits = new LinkedHashMap<>();
        parsePlacements(placementsJson, aggregateBest, aggregateKits);
        ParsedStats stats = parseStats(statsJson);
        return new DataSnapshot(
                Collections.unmodifiableMap(new HashMap<>(aggregateBest)),
                immutableOrderedTierSnapshot(aggregateKits),
                stats.retired(),
                stats.peaks()
        );
    }

    private void loadPersistentCache() {
        Path path = cachePath();
        if (!Files.isRegularFile(path)) return;
        try {
            PersistentCache cache = readPersistentCache(path);
            String placementsJson = cache.placements().toString();
            String statsJson = cache.stats().toString();
            DataSnapshot next = snapshotFromJson(placementsJson, statsJson);
            boolean changed = !next.equals(snapshot);
            snapshot = next;
            placementsCache = new EndpointCache(cache.placementsEtag(), placementsJson);
            statsCache = new EndpointCache(cache.statsEtag(), statsJson);
            lastSuccessfulUpdateMillis = Math.min(cache.savedAtMillis(), System.currentTimeMillis());
            failedEndpoints = List.of();
            if (changed) TierTaggerClient.clearNametagCache();
        } catch (IOException | RuntimeException e) {
            System.err.println("[SuomiTierTagger] Rank cache unavailable: " + e.getMessage());
        }
    }

    private void persistCache() {
        try {
            PersistentCache cache = new PersistentCache(
                    CACHE_SCHEMA_VERSION,
                    lastSuccessfulUpdateMillis,
                    placementsCache.etag(),
                    JsonParser.parseString(placementsCache.json()),
                    statsCache.etag(),
                    JsonParser.parseString(statsCache.json())
            );
            writePersistentCache(cachePath(), cache);
        } catch (IOException | RuntimeException e) {
            System.err.println("[SuomiTierTagger] Failed to save rank cache: " + e.getMessage());
        }
    }

    private static Path cachePath() {
        return FabricLoader.getInstance().getConfigDir().resolve(CACHE_FILE_NAME);
    }

    static PersistentCache readPersistentCache(Path path) throws IOException {
        if (!Files.isRegularFile(path)) throw new IOException("cache file missing");
        if (Files.size(path) > MAX_CACHE_BYTES) throw new IOException("cache file too large");
        PersistentCache cache;
        try {
            cache = CACHE_GSON.fromJson(Files.readString(path, StandardCharsets.UTF_8), PersistentCache.class);
        } catch (JsonParseException e) {
            throw new IOException("invalid cache JSON", e);
        }
        if (cache == null || cache.schemaVersion() != CACHE_SCHEMA_VERSION) {
            throw new IOException("unsupported cache schema");
        }
        if (cache.savedAtMillis() <= 0 || cache.placements() == null || cache.stats() == null) {
            throw new IOException("incomplete cache data");
        }
        return cache;
    }

    static void writePersistentCache(Path path, PersistentCache cache) throws IOException {
        Path parent = path.toAbsolutePath().getParent();
        if (parent != null) Files.createDirectories(parent);
        Path temporary = path.resolveSibling(path.getFileName() + ".tmp");
        Files.writeString(temporary, CACHE_GSON.toJson(cache), StandardCharsets.UTF_8);
        try {
            Files.move(temporary, path, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(temporary, path, StandardCopyOption.REPLACE_EXISTING);
        }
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
        DataSnapshot current = snapshot;
        return overallPlacementForName(
                name,
                current.nameToKits,
                current.nameToRetiredKits,
                current.nameToPeakKits
        );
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
            long dataAgeMillis,
            long nextRefreshMillis,
            boolean refreshInProgress
    ) {}

    record RefreshDecision(boolean commitSnapshot, boolean invalidateDisplayCache) {}

    record FetchResult(boolean notModified, String body, String etag) {}

    record EndpointCache(String etag, String json) {
        private static EndpointCache empty() {
            return new EndpointCache(null, null);
        }
    }

    record PersistentCache(
            int schemaVersion,
            long savedAtMillis,
            String placementsEtag,
            JsonElement placements,
            String statsEtag,
            JsonElement stats
    ) {}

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
