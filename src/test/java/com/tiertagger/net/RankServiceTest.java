package com.tiertagger.net;

import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.tiertagger.util.TierUtils;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.net.http.HttpRequest;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class RankServiceTest {
    @TempDir
    Path temporaryDirectory;

    @Test
    void parsesDirectusPlacementsIntoCanonicalKitTiers() {
        String json = """
                {"data":[
                  {"tier":1,"rank":"H","player_id":{"current_name":" Alice "},"game_mode_id":{"slug":"sword"}},
                  {"tier":2,"rank":"L","player_id":{"current_name":"Bob"},"game_mode_id":{"slug":"nethpot"}},
                  {"tier":9,"rank":"H","player_id":{"current_name":"Ignored"},"game_mode_id":{"slug":"axe"}},
                  {"tier":1,"rank":"H","player_id":null,"game_mode_id":{"slug":"axe"}}
                ]}
                """;

        Map<String, Map<String, String>> parsed = RankService.parsePlacementTiers(json);

        assertEquals("HT1", parsed.get("alice").get(TierUtils.KIT_SWORD));
        assertEquals("LT2", parsed.get("bob").get(TierUtils.KIT_NETHPOT));
        assertFalse(parsed.containsKey("ignored"));
    }

    @Test
    void parsesDirectusPeakAndRetiredStats() {
        String json = """
                {"data":[
                  {"peak_tier":"HT1","retired_tier":"RLT2","player_id":{"current_name":"Alice"},"game_mode_id":{"slug":"sword"}},
                  {"peak_tier":"invalid","retired_tier":"ht3","player_id":{"current_name":"Bob"},"game_mode_id":{"slug":"mace"}}
                ]}
                """;

        RankService.ParsedStats parsed = RankService.parseStats(json);

        assertEquals("HT1", parsed.peaks().get("alice").get(TierUtils.KIT_SWORD));
        assertEquals("RLT2", parsed.retired().get("alice").get(TierUtils.KIT_SWORD));
        assertEquals("RHT3", parsed.retired().get("bob").get(TierUtils.KIT_MACE));
        assertFalse(parsed.peaks().containsKey("bob"));
    }

    @Test
    void rejectsInvalidDirectusEnvelope() {
        assertThrows(JsonParseException.class, () -> RankService.parsePlacementTiers("[]"));
        assertThrows(JsonParseException.class, () -> RankService.parseStats("{\"data\":{}}"));
    }

    @Test
    void parsesRetiredMatrixByHeadersAndUsesLastValidDuplicate() {
        String json = """
                [
                  {"Player":" Alice ","Sword":"rht3","Axe":"RLT2","NethPot":"HT1","Unknown":"RHT1"},
                  {"Player":"alice","Sword":"RLT2","Mace":"RHT5"},
                  {"Player":"Blank","Sword":"","Axe":"invalid"}
                ]
                """;

        Map<String, Map<String, String>> parsed = RankService.parseTierMatrix(json, RankService.MatrixKind.RETIRED);

        assertEquals("RLT2", parsed.get("alice").get(TierUtils.KIT_SWORD));
        assertEquals("RLT2", parsed.get("alice").get(TierUtils.KIT_AXE));
        assertEquals("RHT5", parsed.get("alice").get(TierUtils.KIT_MACE));
        assertFalse(parsed.get("alice").containsKey(TierUtils.KIT_NETHPOT));
        assertFalse(parsed.containsKey("blank"));
    }

    @Test
    void parsesPeakMatrixAndRejectsRetiredValues() {
        String json = """
                [{"Name":"Bob","Sword":"HT2","Axe":"rlt1","Crystal":"LT3","SMP":"HT6"}]
                """;

        Map<String, Map<String, String>> parsed = RankService.parseTierMatrix(json, RankService.MatrixKind.PEAK);

        assertEquals(Map.of(TierUtils.KIT_SWORD, "HT2", TierUtils.KIT_CRYSTAL, "LT3"), parsed.get("bob"));
    }

    @Test
    void activeTiersOverrideRetiredTiers() {
        Map<String, String> resolved = RankService.resolveBaselineTiers(
                Map.of(TierUtils.KIT_SWORD, "LT3"),
                Map.of(TierUtils.KIT_SWORD, "RHT1", TierUtils.KIT_AXE, "RLT2")
        );

        assertEquals("LT3", resolved.get(TierUtils.KIT_SWORD));
        assertEquals("RLT2", resolved.get(TierUtils.KIT_AXE));
    }

    @Test
    void peakMustHaveBaselineAndBeStrictlyBetter() {
        Map<String, String> visible = RankService.visiblePeaks(
                Map.of(TierUtils.KIT_SWORD, "RLT2", TierUtils.KIT_AXE, "HT2"),
                Map.of(TierUtils.KIT_SWORD, "HT2", TierUtils.KIT_AXE, "HT2", TierUtils.KIT_MACE, "HT1")
        );

        assertEquals(Map.of(TierUtils.KIT_SWORD, "HT2"), visible);
    }

    @Test
    void overallIgnoresRetiredPrefixAndUsesKitPriorityForTies() {
        RankService.OverallBest best = RankService.overallBestForTiers(Map.of(
                TierUtils.KIT_AXE, "HT2", TierUtils.KIT_SWORD, "RHT2", TierUtils.KIT_MACE, "HT1"));

        assertNotNull(best);
        assertEquals(TierUtils.KIT_MACE, best.kit);
        assertEquals("HT1", best.tierCode);

        RankService.OverallBest tied = RankService.overallBestForTiers(Map.of(
                TierUtils.KIT_AXE, "HT2", TierUtils.KIT_SWORD, "RHT2"));
        assertEquals(TierUtils.KIT_SWORD, tied.kit);
        assertEquals("RHT2", tied.tierCode);
        assertEquals("HT2", tied.baseTierCode);
    }

    @Test
    void emptyArrayClearsAndInvalidRootFailsParsing() {
        assertTrue(RankService.parseTierMatrix("[]", RankService.MatrixKind.PEAK).isEmpty());
        assertThrows(JsonParseException.class,
                () -> RankService.parseTierMatrix("{}", RankService.MatrixKind.RETIRED));
    }

    @Test
    void overallPlacementUsesBestSourceOncePerKitAndSumsAllKits() {
        Map<String, Map<String, String>> current = Map.of("alice", Map.of(
                TierUtils.KIT_SWORD, "LT2",
                TierUtils.KIT_AXE, "HT3",
                TierUtils.KIT_NETHPOT, "LT5",
                TierUtils.KIT_UHC, "LT5",
                TierUtils.KIT_DIAPOT, "LT5",
                TierUtils.KIT_CRYSTAL, "LT5",
                TierUtils.KIT_SMP, "LT5",
                TierUtils.KIT_MACE, "LT5"
        ));
        Map<String, Map<String, String>> retired = Map.of("alice", Map.of(
                TierUtils.KIT_SWORD, "RHT2",
                TierUtils.KIT_AXE, "RLT2"
        ));
        Map<String, Map<String, String>> peaks = Map.of("alice", Map.of(
                TierUtils.KIT_SWORD, "HT1",
                TierUtils.KIT_AXE, "LT1"
        ));

        RankService.OverallPlacement result = RankService.overallPlacementForName(
                "Alice", current, retired, peaks);

        assertNotNull(result);
        assertEquals(1, result.placement());
        assertEquals(111, result.points());
    }

    @Test
    void placementIncludesHistoricalPlayersAndKeepsSourceOrderForTies() {
        Map<String, Map<String, String>> current = new LinkedHashMap<>();
        current.put("zeta", Map.of(TierUtils.KIT_SWORD, "HT1"));
        current.put("alpha", Map.of(TierUtils.KIT_SWORD, "HT1"));
        current.put("invalid", Map.of(TierUtils.KIT_SWORD, "unknown"));
        Map<String, Map<String, String>> retired = Map.of(
                "beta", Map.of(TierUtils.KIT_SWORD, "RHT1")
        );
        Map<String, Map<String, String>> peaks = Map.of(
                "gamma", Map.of(TierUtils.KIT_SWORD, "LT1")
        );

        RankService.OverallPlacement zeta = RankService.overallPlacementForName("zeta", current, retired, peaks);
        RankService.OverallPlacement alpha = RankService.overallPlacementForName("alpha", current, retired, peaks);
        RankService.OverallPlacement beta = RankService.overallPlacementForName("beta", current, retired, peaks);
        RankService.OverallPlacement gamma = RankService.overallPlacementForName("gamma", current, retired, peaks);

        assertEquals(new RankService.OverallPlacement(1, 60), zeta);
        assertEquals(new RankService.OverallPlacement(2, 60), alpha);
        assertEquals(new RankService.OverallPlacement(3, 60), beta);
        assertEquals(new RankService.OverallPlacement(4, 45), gamma);
        assertNull(RankService.overallPlacementForName("invalid", current, retired, peaks));
        assertNull(RankService.overallPlacementForName("missing", current, retired, peaks));
    }

    @Test
    void partialEndpointFailureKeepsPreviousSnapshotAndDisplayCache() {
        RankService.RefreshDecision decision = RankService.refreshDecision(false, true);

        assertFalse(decision.commitSnapshot());
        assertFalse(decision.invalidateDisplayCache());
    }

    @Test
    void unchangedRefreshKeepsValidDisplayCache() {
        RankService.RefreshDecision decision = RankService.refreshDecision(true, false);

        assertTrue(decision.commitSnapshot());
        assertFalse(decision.invalidateDisplayCache());
    }

    @Test
    void changedRefreshInvalidatesStaleDisplayCache() {
        RankService.RefreshDecision decision = RankService.refreshDecision(true, true);

        assertTrue(decision.commitSnapshot());
        assertTrue(decision.invalidateDisplayCache());
    }

    @Test
    void refreshReschedulingInvalidatesPreviousGeneration() {
        long original = 4;
        long rescheduled = RankService.nextScheduleGeneration(original);

        assertEquals(5, rescheduled);
        assertFalse(RankService.isCurrentSchedule(original, rescheduled));
        assertTrue(RankService.isCurrentSchedule(rescheduled, rescheduled));
    }

    @Test
    void addsStoredEtagToConditionalRequest() throws IOException {
        HttpRequest request = RankService.buildRequest("https://example.com/data", "W/\"snapshot-1\"");

        assertEquals("W/\"snapshot-1\"", request.headers().firstValue("If-None-Match").orElseThrow());
    }

    @Test
    void omitsConditionalHeaderWithoutStoredEtag() throws IOException {
        HttpRequest request = RankService.buildRequest("https://example.com/data", null);

        assertTrue(request.headers().firstValue("If-None-Match").isEmpty());
    }

    @Test
    void reusesCachedResponseBodyAfterNotModifiedResponse() throws IOException {
        String cachedJson = "{\"data\":[{\"tier\":1}]}";

        String actual = RankService.responseJson(
                new RankService.FetchResult(true, null, "etag"),
                new RankService.EndpointCache("etag", cachedJson),
                "placements"
        );

        assertEquals(cachedJson, actual);
    }

    @Test
    void rejectsNotModifiedResponseWithoutCachedBody() {
        IOException error = assertThrows(IOException.class, () -> RankService.responseJson(
                new RankService.FetchResult(true, null, "etag"),
                new RankService.EndpointCache("etag", null),
                "placements"
        ));

        assertEquals("HTTP 304 without cached placements data", error.getMessage());
    }

    @Test
    void persistentCacheRoundTripsEtagsAndApiResponses() throws IOException {
        Path path = temporaryDirectory.resolve("rank-cache.json");
        RankService.PersistentCache expected = new RankService.PersistentCache(
                1,
                123456789L,
                "placements-etag",
                JsonParser.parseString("{\"data\":[{\"tier\":1}]}"),
                "stats-etag",
                JsonParser.parseString("{\"data\":[{\"peak_tier\":\"HT1\"}]}")
        );

        RankService.writePersistentCache(path, expected);
        RankService.PersistentCache actual = RankService.readPersistentCache(path);

        assertEquals(expected, actual);
    }

    @Test
    void rejectsUnsupportedPersistentCacheSchema() throws IOException {
        Path path = temporaryDirectory.resolve("rank-cache.json");
        RankService.writePersistentCache(path, new RankService.PersistentCache(
                999,
                123456789L,
                null,
                JsonParser.parseString("{\"data\":[]}"),
                null,
                JsonParser.parseString("{\"data\":[]}")
        ));

        IOException error = assertThrows(IOException.class, () -> RankService.readPersistentCache(path));
        assertEquals("unsupported cache schema", error.getMessage());
    }
}
