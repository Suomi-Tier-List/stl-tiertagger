package com.tiertagger.config;

import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PaletteCodeTest {

    @Test
    void roundTripEncodeAndDecodePreservesAllCanonicalColors() {
        Map<String, String> input = new LinkedHashMap<>();
        input.put("HT1", "#112233");
        input.put("HT2", "#223344");
        input.put("HT3", "#334455");
        input.put("HT4", "#445566");
        input.put("HT5", "#556677");
        input.put("LT1", "#667788");
        input.put("LT2", "#778899");
        input.put("LT3", "#8899AA");
        input.put("LT4", "#99AABB");
        input.put("LT5", "#AABBCC");
        input.put("SEPARATOR_STATIC", "#121314");
        input.put("PEAK_INDICATOR", "#EFEFEF");

        String code = PaletteCode.encode(input);
        assertTrue(code.startsWith("STT1:"));

        Optional<Map<String, String>> decoded = PaletteCode.decode(code);
        assertTrue(decoded.isPresent());
        assertEquals(input, decoded.get());
    }

    @Test
    void decodeAcceptsLowercaseAndCompactFormat() {
        Map<String, String> expected = TierColorPreset.MCTIERS.colors();
        String encoded = PaletteCode.encode(expected);
        String compactLower = encoded.replace("STT1:", "stt1:").replace("-", "").toLowerCase();

        Optional<Map<String, String>> decoded = PaletteCode.decode("  " + compactLower + " \n");
        assertTrue(decoded.isPresent());
        for (Map.Entry<String, String> entry : expected.entrySet()) {
            assertEquals(entry.getValue(), decoded.get().get(entry.getKey()));
        }
    }

    @Test
    void decodeToleratesWrappedDelimitersAndHashesPerPostelsLaw() {
        Map<String, String> expected = TierColorPreset.PVPTIERS.colors();
        String encoded = PaletteCode.encode(expected);
        String hashed = encoded.replace("STT1:", "STT1:#").replace("-", " #");

        Optional<Map<String, String>> decoded = PaletteCode.decode("  `\"" + hashed + "\"`  ");
        assertTrue(decoded.isPresent());
        for (Map.Entry<String, String> entry : expected.entrySet()) {
            assertEquals(entry.getValue(), decoded.get().get(entry.getKey()));
        }
    }

    @Test
    void decodeRejectsMalformedInputsGracefully() {
        assertTrue(PaletteCode.decode(null).isEmpty());
        assertTrue(PaletteCode.decode("").isEmpty());
        assertTrue(PaletteCode.decode("STT2:990000").isEmpty());
        assertTrue(PaletteCode.decode("STT1:990000-FF0000").isEmpty());
        assertTrue(PaletteCode.decode("STT1:" + "ZZZZZZ".repeat(12)).isEmpty());
    }

    @Test
    void encodeFillsMissingKeysWithValidDefaults() {
        String encoded = PaletteCode.encode(Map.of("HT1", "#abcdef"));
        Optional<Map<String, String>> decoded = PaletteCode.decode(encoded);
        assertTrue(decoded.isPresent());
        assertEquals("#ABCDEF", decoded.get().get("HT1"));
        assertEquals(PaletteCode.CANONICAL_KEYS.size(), decoded.get().size());
    }
}
