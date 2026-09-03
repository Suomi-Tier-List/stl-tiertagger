package com.tiertagger.net;

import com.google.gson.JsonParseException;
import com.tiertagger.util.TierUtils;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class RankServiceTest {
    @Test
    void parsesPublicRankProfiles() {
        Map<String, RankService.ProfileTiers> profiles = RankService.parseRankProfiles("""
                {"version":7,"profiles":[{"player_name":"Alice","modes":{"sword":{"placements":[{"tier":"HT2"}],"peak_tier":"HT1","retired_tier":null},"axe":{"placements":[],"peak_tier":null,"retired_tier":"RLT3"}}}]}
                """);

        RankService.ProfileTiers alice = profiles.get("alice");
        assertEquals("HT2", alice.current().get(TierUtils.KIT_SWORD));
        assertEquals("HT1", alice.peaks().get(TierUtils.KIT_SWORD));
        assertEquals("RLT3", alice.retired().get(TierUtils.KIT_AXE));
    }

    @Test
    void parsesLiveCompactRankProfiles() {
        Map<String, RankService.ProfileTiers> profiles = RankService.parseRankProfiles("""
                {"version":35166,"profiles":[{"uuid":"example","name":"kanasose","tiers":{"sword":{"active":"HT3","peak":"HT2","retired":null},"axe":{"active":null,"peak":null,"retired":"LT4"}}}]}
                """);

        RankService.ProfileTiers player = profiles.get("kanasose");
        assertEquals("HT3", player.current().get(TierUtils.KIT_SWORD));
        assertEquals("HT2", player.peaks().get(TierUtils.KIT_SWORD));
        assertEquals("RLT4", player.retired().get(TierUtils.KIT_AXE));
    }

    @Test
    void buildsProfilesForPlayersOmittedByRankProfilesEndpoint() {
        Map<String, RankService.ProfileTiers> profiles = RankService.fallbackProfiles(
                List.of("Vanha", "Unranked"),
                """
                        {"data":[
                          {"tier":1,"rank":"H","player_id":{"current_name":"Vanha"},"game_mode_id":{"slug":"sword"}},
                          {"tier":3,"rank":"L","player_id":{"current_name":"Vanha"},"game_mode_id":{"slug":"crystal"}}
                        ]}
                        """,
                """
                        {"data":[
                          {"peak_tier":"HT1","retired_tier":null,"player_id":{"current_name":"Vanha"},"game_mode_id":{"slug":"crystal"}}
                        ]}
                        """);

        assertEquals(Set.of("vanha"), profiles.keySet());
        assertEquals("HT1", profiles.get("vanha").current().get(TierUtils.KIT_SWORD));
        assertEquals("LT3", profiles.get("vanha").current().get(TierUtils.KIT_CRYSTAL));
        assertEquals("HT1", profiles.get("vanha").peaks().get(TierUtils.KIT_CRYSTAL));
    }

    @Test
    void targetedFallbackUsesDirectusItemsEndpoint() {
        String endpoint = RankService.filteredEndpoint(
                "placements",
                "tier,player_id.current_name",
                List.of("PlayerOne", "PlayerTwo"));

        assertTrue(endpoint.startsWith("https://data.suomitierlist.com/items/placements?"));
        assertTrue(endpoint.contains("PlayerOne%2CPlayerTwo"));
    }

    @Test
    void refreshesRecentlyCachedProfilesWhenManifestVersionChanges() {
        long now = 2_000_000L;

        assertFalse(RankService.profileNeedsRefresh(now - 1_000L, 41L, now, 41L));
        assertTrue(RankService.profileNeedsRefresh(now - 1_000L, 41L, now, 42L));
    }

    @Test
    void refreshesExpiredProfilesEvenWhenManifestIsUnavailable() {
        long now = java.time.Duration.ofHours(25).toMillis();

        assertTrue(RankService.profileNeedsRefresh(0L, 41L, now, -1L));
    }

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
}
