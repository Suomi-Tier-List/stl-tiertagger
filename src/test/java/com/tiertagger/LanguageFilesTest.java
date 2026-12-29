package com.tiertagger;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class LanguageFilesTest {
    private static final Path LANG = Path.of("src/main/resources/assets/suomitiertagger/lang");
    private static final Pattern KEY = Pattern.compile("\"(tt\\.[a-z0-9_.]+)\"");

    @Test
    void bothLanguagesShowTheSameFinnishTexts() throws IOException {
        assertEquals(read("fi_fi.json"), read("en_us.json"));
    }

    @Test
    void everyKeyUsedInCodeHasAText() throws IOException {
        TreeSet<String> missing = new TreeSet<>();
        try (Stream<Path> files = Files.walk(Path.of("src/main/java"))) {
            for (Path file : files.filter(path -> path.toString().endsWith(".java")).toList()) {
                Matcher matcher = KEY.matcher(Files.readString(file));
                while (matcher.find()) missing.add(matcher.group(1));
            }
        }
        missing.removeAll(read("fi_fi.json").keySet());
        assertEquals(new TreeSet<String>(), missing);
    }

    private static JsonObject read(String name) throws IOException {
        return JsonParser.parseString(Files.readString(LANG.resolve(name))).getAsJsonObject();
    }
}
