package com.tiertagger.net;

import com.google.gson.*;
import com.tiertagger.TierTaggerClient;
import com.tiertagger.config.ConfigManager;
import com.tiertagger.util.TierUtils;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;

/**
 * Fetches rank data from a public Google Sheet JSON (via opensheet) and provides name->rank lookup.
 */
public final class RankService {
    private static final long DEFAULT_REFRESH_MILLIS = Duration.ofMinutes(5).toMillis();
    private static final String SHEET_ID = "1DffW3V7NLXyvgm8pdgT4FrItol2Gnp3gj_R5AVNYvgo";
    private static final List<String> KIT_TABS = List.of(
            "⚔️ Beast", "🪓 Axe", "🍖 NethPot", "🍎 UHC", "🍷 DiaPot", "🌄 Crystal", "🛡️ SMP", "🔨Mace"
    );
    private static final String RETIRED_TAB = "Retired";
    private static final String PEAK_TIER_TAB = "Peak Tier";
    private static final String NAMEPLATE_TEXT_TAB = "NimiAPI";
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
    private final Gson gson = new GsonBuilder().create();
    private final ScheduledExecutorService exec = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "TierTagger-RankService");
        t.setDaemon(true);
        return t;
    });

    private volatile Map<String, Best> nameToBest = new ConcurrentHashMap<>();
    private volatile Map<String, Map<String, String>> nameToKits = Map.of(); // per-player canonicalKit -> tierCode
    private volatile Map<String, Map<String, String>> nameToRetiredKits = Map.of();
    private volatile Map<String, Map<String, String>> nameToPeakKits = Map.of();
    private volatile Map<String, String> nameToCustomNameplateText = new ConcurrentHashMap<>();
    private volatile int consecutiveRefreshFailures = 0;
    private volatile List<String> kitEndpoints = new ArrayList<>();
    private volatile String retiredEndpoint = null;
    private volatile String peakTierEndpoint = null;
    private volatile String nameplateTextEndpoint = null;
    private volatile long refreshMillis = DEFAULT_REFRESH_MILLIS;
    private volatile boolean started = false;

    private RankService() {}

    private static String encodeTab(String tab) {
        String enc = URLEncoder.encode(tab, StandardCharsets.UTF_8);
        return enc.replace("+", "%20");
    }

    private void loadFromConfig() {
        var cfg = ConfigManager.get();
        this.refreshMillis = Duration.ofMinutes(cfg.refreshMinutes).toMillis();
        List<String> eps = new ArrayList<>();
        for (String rawTab : KIT_TABS) {
            String tab = normalizeTabName(rawTab);
            String url = "https://opensheet.elk.sh/" + SHEET_ID + "/" + encodeTab(tab);
            eps.add(url);
        }
        this.kitEndpoints = eps;
        this.retiredEndpoint = "https://opensheet.elk.sh/" + SHEET_ID + "/" + encodeTab(RETIRED_TAB);
        this.peakTierEndpoint = "https://opensheet.elk.sh/" + SHEET_ID + "/" + encodeTab(PEAK_TIER_TAB);
        this.nameplateTextEndpoint = "https://opensheet.elk.sh/" + SHEET_ID + "/" + encodeTab(NAMEPLATE_TEXT_TAB);
    }

    private static String normalizeTabName(String tab) {
        if (tab == null) return null;
        String t = tab.trim();
        // Only special-case the Mace tab: some sheets are named "🔨Mace" (no space) while
        // configs may have "🔨 Mace" (with space). Do NOT alter other tabs.
        if (t.equals("🔨 Mace")) return "🔨Mace";
        return t;
    }

    public void start() {
        loadFromConfig();
        exec.execute(this::refresh);
        if (!started) {
            started = true;
            exec.scheduleAtFixedRate(this::refresh, refreshMillis, refreshMillis, TimeUnit.MILLISECONDS);
        }
    }

    public String getBestLabelForName(String name) {
        // Returns the tier+kit, e.g., "HT2 Sword" (kit name decoded for display)
        if (name == null) return null;
        Best b = nameToBest.get(name.toLowerCase(Locale.ROOT));
        if (b == null) return null;
        String kitDisp = displayTabNameForUser(decodeTabName(b.kit));
        return b.tierCode + " " + kitDisp;
    }

    public String getBestTierCodeForName(String name) {
        if (name == null) return null;
        Best b = nameToBest.get(name.toLowerCase(Locale.ROOT));
        return b == null ? null : b.tierCode;
    }

    public String getBestKitNameForName(String name) {
        if (name == null) return null;
        Best b = nameToBest.get(name.toLowerCase(Locale.ROOT));
        return b == null ? null : displayTabNameForUser(decodeTabName(b.kit));
    }

    public Map<String, String> getAllKitTiersForName(String name) {
        if (name == null) return Map.of();
        Map<String, String> m = nameToKits.get(name.toLowerCase(Locale.ROOT));
        return m == null ? Map.of() : m;
    }

    public String getCustomNameplateValueForName(String name) {
        String key = normalizePlayerKey(name);
        if (key == null) return null;
        return nameToCustomNameplateText.get(key);
    }

    public String getCustomNameplateDisplayTextForName(String name) {
        return getCustomNameplateValueForName(name);
    }

    private void refresh() {
        Map<String, Best> aggregateBest = new HashMap<>();
        Map<String, Map<String, String>> aggregateKits = new LinkedHashMap<>();
        boolean tierDataChanged = false;
        for (String endpoint : kitEndpoints) {
            try {
                String kitName = endpoint.substring(endpoint.lastIndexOf('/') + 1);
                HttpRequest req = HttpRequest.newBuilder(URI.create(endpoint))
                        .header("Accept", "application/json")
                        .timeout(Duration.ofSeconds(20))
                        .GET()
                        .build();
                HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
                if (resp.statusCode() >= 200 && resp.statusCode() < 300) {
                    mergeInto(aggregateBest, aggregateKits, resp.body(), kitName);
                } else {
                    // skip on HTTP error
                }
            } catch (IOException | InterruptedException e) {
                // skip on error
            }
        }
        if (retiredEndpoint != null) {
            try {
                Map<String, Map<String, String>> retired = fetchTierMatrix(retiredEndpoint, MatrixKind.RETIRED);
                if (retired != null) {
                    tierDataChanged |= !retired.equals(nameToRetiredKits);
                    nameToRetiredKits = immutableOrderedTierSnapshot(retired);
                }
            } catch (IOException | InterruptedException | RuntimeException e) {
                if (e instanceof InterruptedException) Thread.currentThread().interrupt();
                // Keep previous successful retired data.
            }
        }
        if (peakTierEndpoint != null) {
            try {
                Map<String, Map<String, String>> peaks = fetchTierMatrix(peakTierEndpoint, MatrixKind.PEAK);
                if (peaks != null) {
                    tierDataChanged |= !peaks.equals(nameToPeakKits);
                    nameToPeakKits = immutableOrderedTierSnapshot(peaks);
                }
            } catch (IOException | InterruptedException | RuntimeException e) {
                if (e instanceof InterruptedException) Thread.currentThread().interrupt();
                // Keep previous successful peak data.
            }
        }
        if (nameplateTextEndpoint != null) {
            try {
                HttpRequest req = HttpRequest.newBuilder(URI.create(nameplateTextEndpoint))
                        .header("Accept", "application/json")
                        .timeout(Duration.ofSeconds(20))
                        .GET()
                        .build();
                HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
                if (resp.statusCode() >= 200 && resp.statusCode() < 300) {
                    Map<String, String> customText = parseCustomNameplateText(resp.body());
                    nameToCustomNameplateText = new ConcurrentHashMap<>(customText);
                }
            } catch (IOException | InterruptedException | RuntimeException e) {
                // keep previous successful custom text data on error
            }
        }
        if (!aggregateBest.isEmpty()) {
            nameToBest = new ConcurrentHashMap<>(aggregateBest);
        }
        if (!aggregateKits.isEmpty()) {
            tierDataChanged |= !aggregateKits.equals(nameToKits);
            nameToKits = immutableOrderedTierSnapshot(aggregateKits);
        }
        if (tierDataChanged) {
            TierTaggerClient.clearNametagCache();
        }
        if (!aggregateBest.isEmpty()) {
            consecutiveRefreshFailures = 0;
        } else {
            consecutiveRefreshFailures++;
            if (consecutiveRefreshFailures > 1) {
                // Back off: 15s, 30s, 60s, 120s max
                long backoffMs = Math.min(120_000L, 15_000L * (1L << Math.min(consecutiveRefreshFailures - 1, 3)));
                try { Thread.sleep(backoffMs); } catch (InterruptedException ignored) { Thread.currentThread().interrupt(); }
            }
        }
    }

    private Map<String, Map<String, String>> fetchTierMatrix(String endpoint, MatrixKind kind)
            throws IOException, InterruptedException {
        HttpRequest req = HttpRequest.newBuilder(URI.create(endpoint))
                .header("Accept", "application/json")
                .timeout(Duration.ofSeconds(20))
                .GET()
                .build();
        HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (resp.statusCode() < 200 || resp.statusCode() >= 300) return null;
        return parseTierMatrix(resp.body(), kind);
    }

    private void mergeInto(Map<String, Best> aggregateBest, Map<String, Map<String, String>> aggregateKits, String json, String kitNameEncoded) {
        JsonElement root = JsonParser.parseString(json);
        if (!root.isJsonArray()) return;
        JsonArray arr = root.getAsJsonArray();
        
        String decodedKitName = decodeTabName(kitNameEncoded);
        String kitCanonical = TierUtils.canonicalKit(decodedKitName);

        for (JsonElement el : arr) {
            if (!el.isJsonObject()) continue;
            JsonObject obj = el.getAsJsonObject();

            // First, handle the sheet schema like:
            //  "Tier 1 Rank": "H" | "L",  "Tier 1": "PlayerName",
            //  "Tier 2 Rank": "H" | "L",  "Tier 2": "PlayerName", ...
            boolean anyPair = false;
            for (int n = 1; n <= 5; n++) {
                String rankKey = "Tier " + n + " Rank";
                String nameKey = "Tier " + n;
                if (obj.has(rankKey) || obj.has(nameKey)) {
                    String rankVal = getString(obj.get(rankKey));
                    String nameVal = getString(obj.get(nameKey));
                    if (nameVal != null && !nameVal.isBlank() && rankVal != null && !rankVal.isBlank()) {
                        String code = hlToTierCode(rankVal, n);
                        if (code != null) {
                            for (String player : splitPlayers(nameVal)) {
                                putBest(aggregateBest, player, code, kitNameEncoded);
                                putKit(aggregateKits, player, kitCanonical, code);
                                anyPair = true;
                            }
                        }
                    }
                }
            }
            if (anyPair) continue; // handled via paired columns

            // Generic heuristic fallback (older assumptions)
            String name = null;
            String tierCode = null;
            for (Map.Entry<String, JsonElement> entry : obj.entrySet()) {
                String key = entry.getKey();
                String val = getString(entry.getValue());
                if (val == null || val.isBlank()) continue;
                String lk = key.toLowerCase(Locale.ROOT);
                if (name == null && (lk.contains("name") || lk.contains("player"))) {
                    name = val;
                }
                if (tierCode == null && (lk.contains("tier") || lk.contains("rank"))) {
                    String t = normalizeTier(val);
                    if (t != null) tierCode = t;
                }
            }
            if (name == null || tierCode == null) {
                int idx = 0;
                for (Map.Entry<String, JsonElement> entry : obj.entrySet()) {
                    String val = getString(entry.getValue());
                    if (val == null || val.isBlank()) { idx++; continue; }
                    if (idx == 1 && name == null) name = val; // 2nd column
                    if (tierCode == null) {
                        String t = normalizeTier(val);
                        if (t != null) tierCode = t;
                    }
                    idx++;
                }
            }
            if (name != null && !name.isBlank() && tierCode != null) {
                putBest(aggregateBest, name, tierCode, kitNameEncoded);
                putKit(aggregateKits, name, kitCanonical, tierCode);
            }
        }
    }

    private static String getString(JsonElement e) {
        return (e == null || e.isJsonNull()) ? null : e.getAsString();
    }

    private static List<String> splitPlayers(String s) {
        // Split on commas or newlines; trim entries
        String[] parts = s.split("[\n,]+");
        List<String> out = new ArrayList<>();
        for (String p : parts) {
            String x = p.trim();
            if (!x.isEmpty()) out.add(x);
        }
        return out;
    }

    private Map<String, String> parseCustomNameplateText(String json) {
        Map<String, String> out = new LinkedHashMap<>();
        JsonElement root = JsonParser.parseString(json);
        if (!root.isJsonArray()) return out;
        JsonArray arr = root.getAsJsonArray();

        for (JsonElement el : arr) {
            if (!el.isJsonObject()) continue;
            JsonObject obj = el.getAsJsonObject();

            String name = trimToNull(getAsStringIgnoreCase(obj, "Nimi"));
            String text = trimToNull(getAsStringIgnoreCase(obj, "Teksti"));
            if (name == null || text == null) continue;

            String key = normalizePlayerKey(name);
            if (key != null) {
                out.put(key, text);
            }
        }
        return out;
    }

    private static String getAsStringIgnoreCase(JsonObject obj, String key) {
        if (obj == null || key == null) return null;

        JsonElement e = obj.get(key);
        if (e == null) {
            for (Map.Entry<String, JsonElement> entry : obj.entrySet()) {
                if (entry.getKey() != null && entry.getKey().equalsIgnoreCase(key)) {
                    e = entry.getValue();
                    break;
                }
            }
        }
        return getString(e);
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

    private void putBest(Map<String, Best> aggregate, String playerName, String tierCode, String kitNameEncoded) {
        if (playerName == null || playerName.isBlank() || tierCode == null) return;
        int score = TierUtils.tierScore(tierCode);
        if (score == Integer.MAX_VALUE) return;
        String key = playerName.toLowerCase(Locale.ROOT);
        Best existing = aggregate.get(key);
        if (existing == null || score < existing.score) {
            aggregate.put(key, new Best(tierCode, kitNameEncoded, score));
        }
    }

    private void putKit(Map<String, Map<String, String>> aggregateKits, String playerName, String canonicalKit, String tierCode) {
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
        return overallBestForTiers(resolveBaselineTiers(
                nameToKits.getOrDefault(key, Map.of()),
                nameToRetiredKits.getOrDefault(key, Map.of())
        ));
    }
    
    public Map<String, String> getAllRetiredKitTiersForName(String name) {
        String key = normalizePlayerKey(name);
        if (key == null) return Map.of();
        Map<String, String> kitTiers = nameToRetiredKits.get(key);
        return kitTiers == null ? Map.of() : kitTiers;
    }

    public Map<String, String> getPeakKitTiersForName(String name) {
        String key = normalizePlayerKey(name);
        if (key == null) return Map.of();
        Map<String, String> baseline = resolveBaselineTiers(
                nameToKits.getOrDefault(key, Map.of()),
                nameToRetiredKits.getOrDefault(key, Map.of())
        );
        return visiblePeaks(baseline, nameToPeakKits.getOrDefault(key, Map.of()));
    }

    public OverallPlacement getOverallPlacementForName(String name) {
        Map<String, Map<String, String>> current = nameToKits;
        Map<String, Map<String, String>> retired = nameToRetiredKits;
        Map<String, Map<String, String>> peaks = nameToPeakKits;
        return overallPlacementForName(name, current, retired, peaks);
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

    private static final class Best {
        final String tierCode;
        final String kit; // URL-encoded stored, decode for display when needed
        final int score;
        Best(String tierCode, String kit, int score) { this.tierCode = tierCode; this.kit = kit; this.score = score; }
    }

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
