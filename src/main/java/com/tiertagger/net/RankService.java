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
    private volatile Map<String, Map<String, String>> nameToKits = new ConcurrentHashMap<>(); // per-player canonicalKit -> tierCode
    private volatile Map<String, OverallBest> nameToOverall = new ConcurrentHashMap<>(); // per-player best overall (kit + tier, may include R)
    private volatile Map<String, Map<String, String>> nameToRetiredKits = new ConcurrentHashMap<>();
    private volatile Map<String, Map<String, String>> nameToPeakKits = new ConcurrentHashMap<>();
    private volatile Map<String, Integer> nameToOverallPlacement = new ConcurrentHashMap<>();
    private volatile Map<String, Integer> nameToOverallPoints = new ConcurrentHashMap<>();
    private volatile List<String> activeSourceOrder = List.of();
    private volatile List<String> retiredSourceOrder = List.of();
    private volatile List<String> peakSourceOrder = List.of();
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
        boolean tierDataChanged = false;
        Map<String, Map<String, String>> retired = fetchSplitTierSheet(retiredEndpoint, true);
        if (retired != null) {
            tierDataChanged |= !retired.equals(nameToRetiredKits);
            nameToRetiredKits = immutableTierMap(retired);
            retiredSourceOrder = List.copyOf(retired.keySet());
        }
        Map<String, Map<String, String>> peaks = fetchSplitTierSheet(peakTierEndpoint, false);
        if (peaks != null) {
            tierDataChanged |= !peaks.equals(nameToPeakKits);
            nameToPeakKits = immutableTierMap(peaks);
            peakSourceOrder = List.copyOf(peaks.keySet());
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
            nameToKits = new ConcurrentHashMap<>(aggregateKits);
            activeSourceOrder = List.copyOf(aggregateKits.keySet());
        }
        Map<String, OverallBest> overall = computeOverall(nameToKits, nameToRetiredKits);
        nameToOverall = new ConcurrentHashMap<>(overall);
        nameToOverallPlacement = new ConcurrentHashMap<>(computeOverallPlacements(
                nameToKits, nameToRetiredKits, nameToPeakKits,
                activeSourceOrder, retiredSourceOrder, peakSourceOrder));
        nameToOverallPoints = new ConcurrentHashMap<>(computeOverallPointTotals(
                nameToKits, nameToRetiredKits, nameToPeakKits,
                activeSourceOrder, retiredSourceOrder, peakSourceOrder));
        if (tierDataChanged) TierTaggerClient.clearNametagCache();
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

    private Map<String, Map<String, String>> fetchSplitTierSheet(String endpoint, boolean retired) {
        if (endpoint == null) return null;
        try {
            HttpRequest req = HttpRequest.newBuilder(URI.create(endpoint)).header("Accept", "application/json")
                    .timeout(Duration.ofSeconds(20)).GET().build();
            HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (resp.statusCode() < 200 || resp.statusCode() >= 300) return null;
            return parseSplitTierSheet(resp.body(), retired);
        } catch (IOException | InterruptedException | RuntimeException e) {
            if (e instanceof InterruptedException) Thread.currentThread().interrupt();
            return null;
        }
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

    private static int tierScore(String tier) {
        return TierUtils.tierScore(tier != null && tier.startsWith("R") ? tier.substring(1) : tier);
    }

    static Map<String, Map<String, String>> parseSplitTierSheet(String json, boolean retired) {
        JsonElement root = JsonParser.parseString(json);
        if (!root.isJsonArray()) throw new JsonParseException("Split tier sheet must be a JSON array");
        Map<String, Map<String, String>> out = new LinkedHashMap<>();
        for (JsonElement element : root.getAsJsonArray()) parseSplitTierRow(element, retired, out);
        return out;
    }

    private static void parseSplitTierRow(JsonElement element, boolean retired,
                                          Map<String, Map<String, String>> out) {
        if (!element.isJsonObject()) return;
        List<Map.Entry<String, JsonElement>> columns = new ArrayList<>(element.getAsJsonObject().entrySet());
        if (columns.isEmpty()) return;
        String name = normalizePlayerKey(getString(columns.getFirst().getValue()));
        if (name == null) return;
        for (int i = 1; i < columns.size(); i++) {
            String kit = splitSheetKit(columns.get(i).getKey());
            if (kit == null) continue;
            String value = trimToNull(getString(columns.get(i).getValue()));
            if (value == null) continue;
            String tier = value.toUpperCase(Locale.ROOT).replace(" ", "");
            if (!(retired ? tier.matches("R[HL]T[1-5]") : tier.matches("[HL]T[1-5]"))) continue;
            out.computeIfAbsent(name, ignored -> new LinkedHashMap<>()).put(kit, tier);
        }
    }

    private static String splitSheetKit(String header) {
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

    private static Map<String, Map<String, String>> immutableTierMap(Map<String, Map<String, String>> source) {
        Map<String, Map<String, String>> copy = new HashMap<>();
        source.forEach((name, tiers) -> copy.put(name, Map.copyOf(tiers)));
        return new ConcurrentHashMap<>(copy);
    }

    private static Map<String, OverallBest> computeOverall(Map<String, Map<String, String>> main,
                                                            Map<String, Map<String, String>> retired) {
        Set<String> names = new HashSet<>(main.keySet());
        names.addAll(retired.keySet());
        Map<String, OverallBest> out = new HashMap<>();
        for (String name : names) computeOverallForName(name, main, retired, out);
        return out;
    }

    private static void computeOverallForName(String name, Map<String, Map<String, String>> main,
                                               Map<String, Map<String, String>> retired,
                                               Map<String, OverallBest> out) {
        Map<String, String> resolved = new HashMap<>(retired.getOrDefault(name, Map.of()));
        resolved.putAll(main.getOrDefault(name, Map.of()));
        String bestKit = null, bestTier = null;
        int bestScore = Integer.MAX_VALUE;
        for (var entry : resolved.entrySet()) {
            int score = tierScore(entry.getValue());
            if (score < bestScore || (score == bestScore && kitPriority(entry.getKey()) < kitPriority(bestKit))) {
                bestKit = entry.getKey(); bestTier = entry.getValue(); bestScore = score;
            }
        }
        if (bestKit != null) out.put(name, new OverallBest(bestKit, bestTier,
                bestTier.startsWith("R") ? bestTier.substring(1) : bestTier));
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
        if (name == null) return null;
        OverallBest b = nameToOverall.get(name.toLowerCase(Locale.ROOT));
        return b == null ? null : b.tierCode; // may include leading R
    }

    public OverallBest getOverallBestForName(String name) {
        if (name == null) return null;
        return nameToOverall.get(name.toLowerCase(Locale.ROOT));
    }

    public Integer getOverallPlacementForName(String name) {
        if (name == null) return null;
        return nameToOverallPlacement.get(name.toLowerCase(Locale.ROOT));
    }

    public Integer getOverallPointsForName(String name) {
        if (name == null) return null;
        return nameToOverallPoints.get(name.toLowerCase(Locale.ROOT));
    }
    
    public Map<String, String> getAllRetiredKitTiersForName(String name) {
        if (name == null) return Map.of();
        Map<String, String> kitTiers = nameToRetiredKits.get(name.toLowerCase(Locale.ROOT));
        return kitTiers == null ? Map.of() : kitTiers;
    }

    public Map<String, String> getPeakKitTiersForName(String name) {
        if (name == null) return Map.of();
        String key = name.toLowerCase(Locale.ROOT);

        Map<String, String> current = nameToKits.getOrDefault(key, Map.of());
        Map<String, String> retired = nameToRetiredKits.getOrDefault(key, Map.of());
        Map<String, String> sheetPeaks = nameToPeakKits.getOrDefault(key, Map.of());
        Map<String, String> peaks = new HashMap<>();
        for (var entry : sheetPeaks.entrySet()) {
            String resolved = current.getOrDefault(entry.getKey(), retired.get(entry.getKey()));
            if (resolved == null || tierScore(entry.getValue()) < tierScore(resolved)) {
                peaks.put(entry.getKey(), entry.getValue());
            }
        }
        return Map.copyOf(peaks);
    }

    static Map<String, Integer> computeOverallPlacements(
            Map<String, Map<String, String>> active,
            Map<String, Map<String, String>> retired,
            Map<String, Map<String, String>> peaks,
            List<String> activeOrder,
            List<String> retiredOrder,
            List<String> peakOrder) {
        List<PlacementEntry> entries = new ArrayList<>();
        Set<String> added = new HashSet<>();
        addPlacementEntries(entries, added, activeOrder, 0, active, retired, peaks);
        addPlacementEntries(entries, added, retiredOrder, 1, active, retired, peaks);
        addPlacementEntries(entries, added, peakOrder, 2, active, retired, peaks);

        entries.sort(Comparator.comparingInt(PlacementEntry::points).reversed()
                .thenComparingInt(PlacementEntry::category)
                .thenComparingInt(PlacementEntry::sourceIndex));

        Map<String, Integer> placements = new HashMap<>();
        for (int i = 0; i < entries.size(); i++) {
            placements.put(entries.get(i).name(), i + 1);
        }
        return placements;
    }

    private static Map<String, Integer> computeOverallPointTotals(
            Map<String, Map<String, String>> active,
            Map<String, Map<String, String>> retired,
            Map<String, Map<String, String>> peaks,
            List<String> activeOrder,
            List<String> retiredOrder,
            List<String> peakOrder) {
        Map<String, Integer> totals = new HashMap<>();
        Set<String> names = new LinkedHashSet<>();
        names.addAll(activeOrder);
        names.addAll(retiredOrder);
        names.addAll(peakOrder);
        for (String name : names) {
            totals.put(name, overallPoints(name, active, retired, peaks));
        }
        return totals;
    }

    private static void addPlacementEntries(
            List<PlacementEntry> entries,
            Set<String> added,
            List<String> sourceOrder,
            int category,
            Map<String, Map<String, String>> active,
            Map<String, Map<String, String>> retired,
            Map<String, Map<String, String>> peaks) {
        for (int sourceIndex = 0; sourceIndex < sourceOrder.size(); sourceIndex++) {
            String name = sourceOrder.get(sourceIndex);
            if (!added.add(name)) continue;
            entries.add(new PlacementEntry(name, overallPoints(name, active, retired, peaks), category, sourceIndex));
        }
    }

    private static int overallPoints(
            String name,
            Map<String, Map<String, String>> active,
            Map<String, Map<String, String>> retired,
            Map<String, Map<String, String>> peaks) {
        Map<String, String> bestByKit = new HashMap<>();
        mergeBestTiers(bestByKit, active.getOrDefault(name, Map.of()));
        mergeBestTiers(bestByKit, retired.getOrDefault(name, Map.of()));
        mergeBestTiers(bestByKit, peaks.getOrDefault(name, Map.of()));
        return bestByKit.values().stream().mapToInt(RankService::tierPoints).sum();
    }

    private static void mergeBestTiers(Map<String, String> bestByKit, Map<String, String> candidateTiers) {
        candidateTiers.forEach((kit, tier) -> bestByKit.merge(kit, tier,
                (current, candidate) -> tierPoints(candidate) > tierPoints(current) ? candidate : current));
    }

    private static int tierPoints(String tier) {
        String base = tier != null && tier.startsWith("R") ? tier.substring(1) : tier;
        return switch (base == null ? "" : base.toUpperCase(Locale.ROOT)) {
            case "HT1" -> 60;
            case "LT1" -> 45;
            case "HT2" -> 30;
            case "LT2" -> 20;
            case "HT3" -> 10;
            case "LT3" -> 6;
            case "HT4" -> 4;
            case "LT4" -> 3;
            case "HT5" -> 2;
            case "LT5" -> 1;
            default -> 0;
        };
    }

    private record PlacementEntry(String name, int points, int category, int sourceIndex) {}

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

    private Map<String, OverallBest> parseObsoleteOverall(String json) {
        Map<String, OverallBest> out = new HashMap<>();
        JsonElement root = JsonParser.parseString(json);
        if (!root.isJsonArray()) return out;
        JsonArray arr = root.getAsJsonArray();
        
        
        for (JsonElement el : arr) {
            if (!el.isJsonObject()) continue;
            JsonObject obj = el.getAsJsonObject();
            // Name is typically 2nd column
            String name = null;
            List<String> keys = new ArrayList<>();
            for (Map.Entry<String, JsonElement> e : obj.entrySet()) keys.add(e.getKey());
            if (keys.size() >= 2) {
                JsonElement ne = obj.get(keys.get(1));
                if (ne != null && !ne.isJsonNull()) name = ne.getAsString();
            }
            if (name == null || name.isBlank()) continue;
            
            // Scan columns 3.. for R?HTn/R?LTn values and pick best by tierScore (ignoring R for comparison)
            String bestTier = null; // include R if present for display
            String bestBase = null; // HTn/LTn without R for color/score
            String bestKit = null;
            int bestScore = Integer.MAX_VALUE;
            for (int i = 3; i < keys.size(); i++) {
                JsonElement ve = obj.get(keys.get(i));
                if (ve == null || ve.isJsonNull()) continue;
                String v = ve.getAsString();
                if (v == null) continue;
                String up = v.trim().toUpperCase(Locale.ROOT);
                if (!up.matches("R?[HL]T[1-5]")) continue;
                String base = up.startsWith("R") ? up.substring(1) : up; // drop R
                int sc = TierUtils.tierScore(base);
                String kit = obsoleteIndexToKit(i);
                
                
                if (sc < bestScore) {
                    bestScore = sc;
                    bestTier = up; // keep R if present
                    bestBase = base;
                    bestKit = kit;
                } else if (sc == bestScore) {
                    // tie-break by priority order
                    if (kitPriority(kit) < kitPriority(bestKit)) {
                        bestTier = up;
                        bestBase = base;
                        bestKit = kit;
                    }
                }
            }
            if (bestTier != null && bestKit != null) {
                out.put(name.toLowerCase(Locale.ROOT), new OverallBest(bestKit, bestTier, bestBase));
            }
        }
        return out;
    }

    private static String obsoleteIndexToKit(int index) {
        // Columns are typically: 0:A,1:B(name), 2+:C.. mapped as below
        // Note: Made more flexible to handle different column orders
        return switch (index) {
            case 2 -> TierUtils.KIT_SWORD;  // Sometimes starts at column 2
            case 3 -> TierUtils.KIT_SWORD;
            case 4 -> TierUtils.KIT_AXE;
            case 5 -> TierUtils.KIT_NETHPOT;
            case 6 -> TierUtils.KIT_UHC;
            case 7 -> TierUtils.KIT_DIAPOT;
            case 8 -> TierUtils.KIT_CRYSTAL;
            case 9 -> TierUtils.KIT_SMP;
            case 10 -> TierUtils.KIT_MACE;
            case 11 -> TierUtils.KIT_MACE;  // Alternative position for Mace
            case 12 -> TierUtils.KIT_MACE;  // Even more alternative position for Mace
            default -> {
                if (index >= 10) {
                    yield TierUtils.KIT_MACE;
                }
                yield null;
            }
        };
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
}
