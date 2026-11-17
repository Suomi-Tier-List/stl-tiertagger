package com.tiertagger.util;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TierUtilsTest {
    @Test
    void tierPointsMatchOverallRankingTable() {
        Map<String, Integer> expected = Map.of(
                "HT1", 60,
                "LT1", 45,
                "HT2", 30,
                "LT2", 20,
                "HT3", 10,
                "LT3", 6,
                "HT4", 4,
                "LT4", 3,
                "HT5", 2,
                "LT5", 1
        );

        expected.forEach((tier, points) -> {
            assertEquals(points.intValue(), TierUtils.tierPoints(tier));
            assertEquals(points.intValue(), TierUtils.tierPoints("R" + tier));
        });
        assertEquals(0, TierUtils.tierPoints(null));
        assertEquals(0, TierUtils.tierPoints(""));
        assertEquals(0, TierUtils.tierPoints("HT6"));
    }

    @Test
    void canonicalKitRecognizesSpear() {
        assertEquals(TierUtils.KIT_SPEAR, TierUtils.canonicalKit("spear"));
        assertEquals(TierUtils.KIT_SPEAR, TierUtils.canonicalKit("Spear"));
    }
}
