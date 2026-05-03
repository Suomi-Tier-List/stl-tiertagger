package com.tiertagger.net;

import com.google.gson.*;
import com.tiertagger.config.ConfigManager;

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
    private volatile Map<String, Map<String, String>> nameToLeaderboardKits = new ConcurrentHashMap<>();
    private volatile Map<String, String> nameToCustomNameplateText = new ConcurrentHashMap<>();
    // In-memory only — never cleared, only updated when a better tier appears
    private final Map<String, Map<String, String>> nameToKitPeaks = new ConcurrentHashMap<>();
    private volatile int consecutiveRefreshFailures = 0;
    private volatile List<String> kitEndpoints = new ArrayList<>();
    private volatile String leaderboardEndpoint = null;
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
        for (String rawTab : cfg.kitTabs) {
            String tab = normalizeTabName(rawTab);
            String url = "https://opensheet.elk.sh/" + cfg.sheetId + "/" + encodeTab(tab);
            eps.add(url);
        }
        this.kitEndpoints = eps;
        if (cfg.leaderboardTab != null && !cfg.leaderboardTab.isBlank()) {
            String lbTab = normalizeTabName(cfg.leaderboardTab);
            this.leaderboardEndpoint = "https://opensheet.elk.sh/" + cfg.sheetId + "/" + encodeTab(lbTab);
        } else {
            this.leaderboardEndpoint = null;
        }
        this.nameplateTextEndpoint = "https://opensheet.elk.sh/" + cfg.sheetId + "/" + encodeTab(NAMEPLATE_TEXT_TAB);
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
        Map<String, Map<String, String>> aggregateKits = new HashMap<>();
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
        // Fetch leaderboard overall (optional)
        if (leaderboardEndpoint != null) {
            try {
                HttpRequest req = HttpRequest.newBuilder(URI.create(leaderboardEndpoint))
                        .header("Accept", "application/json")
                        .timeout(Duration.ofSeconds(20))
                        .GET()
                        .build();
                HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
                if (resp.statusCode() >= 200 && resp.statusCode() < 300) {
                    String body = resp.body();
                    Map<String, OverallBest> overall = parseLeaderboardOverall(body);
                    Map<String, Map<String, String>> leaderboardKits = parseLeaderboardKitTiers(body);
                    if (!overall.isEmpty()) {
                        nameToOverall = new ConcurrentHashMap<>(overall);
                    }
                    if (!leaderboardKits.isEmpty()) {
                        nameToLeaderboardKits = new ConcurrentHashMap<>(leaderboardKits);
                    }
                }
            } catch (IOException | InterruptedException e) {
                // ignore leaderboard for now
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
            nameToKits = new ConcurrentHashMap<>(aggregateKits);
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

    private void mergeInto(Map<String, Best> aggregateBest, Map<String, Map<String, String>> aggregateKits, String json, String kitNameEncoded) {
        JsonElement root = JsonParser.parseString(json);
        if (!root.isJsonArray()) return;
        JsonArray arr = root.getAsJsonArray();
        
        String decodedKitName = decodeTabName(kitNameEncoded);
        String kitCanonical = canonicalKit(decodedKitName);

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
        int score = tierScore(tierCode);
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
        // Keep whichever tier has the lowest score (best) seen across all refreshes this session
        nameToKitPeaks.computeIfAbsent(playerName.toLowerCase(Locale.ROOT), k -> new ConcurrentHashMap<>())
                .merge(canonicalKit, tierCode, (existing, incoming) -> {
                    String existingBase = existing.startsWith("R") ? existing.substring(1) : existing;
                    String incomingBase = incoming.startsWith("R") ? incoming.substring(1) : incoming;
                    return tierScore(existingBase) <= tierScore(incomingBase) ? existing : incoming;
                });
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

    private int tierScore(String tier) {
        if (tier == null) return Integer.MAX_VALUE;
        return switch (tier.toUpperCase(Locale.ROOT)) {
            case "HT1" -> 1;
            case "LT1" -> 2;
            case "HT2" -> 3;
            case "LT2" -> 4;
            case "HT3" -> 5;
            case "LT3" -> 6;
            case "HT4" -> 7;
            case "LT4" -> 8;
            case "HT5" -> 9;
            case "LT5" -> 10;
            default -> Integer.MAX_VALUE;
        };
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
    
    public Map<String, String> getAllLeaderboardKitTiersForName(String name) {
        if (name == null) return Map.of();
        Map<String, String> kitTiers = nameToLeaderboardKits.get(name.toLowerCase(Locale.ROOT));
        return kitTiers == null ? Map.of() : kitTiers;
    }

    public Map<String, String> getPeakKitTiersForName(String name) {
        if (name == null) return Map.of();
        String key = name.toLowerCase(Locale.ROOT);

        Map<String, String> current     = nameToKits.getOrDefault(key, Map.of());
        Map<String, String> leaderboard = nameToLeaderboardKits.getOrDefault(key, Map.of());
        Map<String, String> session     = nameToKitPeaks.getOrDefault(key, Map.of());

        Set<String> allKits = new HashSet<>();
        allKits.addAll(current.keySet());
        allKits.addAll(leaderboard.keySet());
        allKits.addAll(session.keySet());

        Map<String, String> peaks = new HashMap<>();
        for (String kit : allKits) {
            String cur = current.get(kit);
            String curBase = cur != null && cur.startsWith("R") ? cur.substring(1) : cur;
            int curScore = curBase != null ? tierScore(curBase) : Integer.MAX_VALUE;

            String bestPeak = null;
            int bestScore = Integer.MAX_VALUE;

            // R-prefix on current tier = retired, the R-tier itself is the historical peak
            if (cur != null && cur.startsWith("R")) {
                bestPeak = cur;
                bestScore = tierScore(curBase);
            }

            // Leaderboard tier is always treated as a peak candidate
            String lb = leaderboard.get(kit);
            if (lb != null) {
                String lbBase = lb.startsWith("R") ? lb.substring(1) : lb;
                int lbScore = tierScore(lbBase);
                if (lbScore < bestScore) { bestPeak = lb; bestScore = lbScore; }
            }

            // Session-accumulated best across refreshes
            String sess = session.get(kit);
            if (sess != null) {
                String sessBase = sess.startsWith("R") ? sess.substring(1) : sess;
                int sessScore = tierScore(sessBase);
                if (sessScore < bestScore) { bestPeak = sess; bestScore = sessScore; }
            }

            // Only surface the peak when it is strictly better than the current non-R tier
            if (bestPeak != null && bestScore < curScore) {
                peaks.put(kit, bestPeak);
            }
        }
        return Map.copyOf(peaks);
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

    private Map<String, OverallBest> parseLeaderboardOverall(String json) {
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
                int sc = tierScore(base);
                String kit = leaderboardIndexToKit(i);
                
                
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

    private static String leaderboardIndexToKit(int index) {
        // Columns are typically: 0:A,1:B(name), 2+:C.. mapped as below
        // Note: Made more flexible to handle different column orders
        return switch (index) {
            case 2 -> "Sword";  // Sometimes starts at column 2
            case 3 -> "Sword";
            case 4 -> "Axe";
            case 5 -> "NethPot";
            case 6 -> "UHC";
            case 7 -> "DiaPot";
            case 8 -> "Crystal";
            case 9 -> "SMP";
            case 10 -> "Mace";
            case 11 -> "Mace";  // Alternative position for Mace
            case 12 -> "Mace";  // Even more alternative position for Mace
            default -> {
                // Try to map other positions to Mace as fallback for newer columns
                if (index >= 10) {
                    yield "Mace";
                }
                yield null;
            }
        };
    }

    private static int kitPriority(String kit) {
        if (kit == null) return Integer.MAX_VALUE;
        return switch (kit) {
            case "Sword" -> 1;
            case "Axe" -> 2;
            case "NethPot" -> 3;
            case "UHC" -> 4;
            case "DiaPot" -> 5;
            case "Crystal" -> 6;
            case "SMP" -> 7;
            case "Mace" -> 8;
            default -> 999;
        };
    }

    private static String canonicalKit(String displayTabName) {
        if (displayTabName == null) return null;
        String s = displayTabName;
        // Strip leading emoji and extra spaces
        int i = 0;
        while (i < s.length() && !Character.isLetterOrDigit(s.charAt(i))) i++;
        s = s.substring(i).trim();
        
        // Handle common variations and ensure consistent naming
        String lower = s.toLowerCase(Locale.ROOT);
        // In-game rename only: treat the Beast sheet/tab as the Sword kit
        if (lower.contains("beast") || lower.contains("sword")) return "Sword";
        if (lower.contains("axe")) return "Axe";
        if (lower.contains("neth")) return "NethPot";
        if (lower.contains("dia") && lower.contains("pot")) return "DiaPot";
        if (lower.contains("uhc")) return "UHC";
        if (lower.contains("crystal")) return "Crystal";
        if (lower.contains("smp")) return "SMP";
        if (lower.contains("mace")) return "Mace";
        
        
        // Return original cleaned string if no match
        return s;
    }

    private static final class Best {
        final String tierCode;
        final String kit; // URL-encoded stored, decode for display when needed
        final int score;
        Best(String tierCode, String kit, int score) { this.tierCode = tierCode; this.kit = kit; this.score = score; }
    }

    private Map<String, Map<String, String>> parseLeaderboardKitTiers(String json) {
        Map<String, Map<String, String>> out = new HashMap<>();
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

            String normalizedName = normalizePlayerKey(name);
            if (normalizedName == null) continue;

            Map<String, String> kitTiers = new HashMap<>();
            // Extract all kit tiers from columns 3+
            for (int i = 3; i < keys.size(); i++) {
                JsonElement ve = obj.get(keys.get(i));
                if (ve == null || ve.isJsonNull()) continue;
                String v = ve.getAsString();
                if (v == null || v.trim().isEmpty()) continue;
                
                String up = v.trim().toUpperCase(Locale.ROOT);
                if (!up.matches("R?[HL]T[1-5]")) continue;
                
                String kit = leaderboardIndexToKit(i);
                if (kit != null) {
                    kitTiers.put(kit, up);
                }
            }

            if (!kitTiers.isEmpty()) {
                out.put(normalizedName, Map.copyOf(kitTiers));
            }
        }
        return out;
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
