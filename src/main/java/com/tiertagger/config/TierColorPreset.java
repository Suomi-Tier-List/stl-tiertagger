package com.tiertagger.config;

import java.util.LinkedHashMap;
import java.util.Map;

public enum TierColorPreset {
    DEFAULT("Default", new String[]{
            "#990000", "#990000", "#FF0000", "#FF0000", "#FF9900", "#FF9900",
            "#FFCC00", "#FFCC00", "#FFFF00", "#FFFF00"
    }),
    MCTIERS("MCTiers", new String[]{
            "#E8BA3A", "#D5B355", "#C4D3E7", "#A0A7B2", "#F89F5A", "#C67B42",
            "#81749A", "#655B79", "#8F82A8", "#655B79"
    }),
    PVPTIERS("PvPTiers", new String[]{
            "#F5CE4D", "#F5CE4D", "#BFCDD6", "#BFCDD6", "#B06453", "#B06453",
            "#A0323D", "#A0323D", "#BCBBC1", "#BCBBC1"
    });

    private final String label;
    private final Map<String, String> colors;

    TierColorPreset(String label, String[] values) {
        this.label = label;
        Map<String, String> entries = new LinkedHashMap<>();
        for (int i = 0; i < values.length; i++) {
            entries.put((i % 2 == 0 ? "HT" : "LT") + (i / 2 + 1), values[i]);
        }
        this.colors = Map.copyOf(entries);
    }

    public String label() {
        return label;
    }

    public Map<String, String> colors() {
        return colors;
    }
}
