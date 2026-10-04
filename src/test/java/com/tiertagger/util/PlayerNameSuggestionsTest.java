package com.tiertagger.util;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.suggestion.Suggestion;
import com.mojang.brigadier.suggestion.Suggestions;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

import static com.mojang.brigadier.builder.LiteralArgumentBuilder.literal;
import static com.mojang.brigadier.builder.RequiredArgumentBuilder.argument;
import static org.junit.jupiter.api.Assertions.assertEquals;

class PlayerNameSuggestionsTest {
    private Suggestions complete(String input) {
        CommandDispatcher<Object> dispatcher = new CommandDispatcher<>();
        dispatcher.register(literal("stt")
                .then(argument("player", StringArgumentType.greedyString())
                        .suggests((ctx, builder) -> PlayerNameSuggestions.suggest(
                                Arrays.asList("Alice", "Alex", "Bob", "IcePlayer", "", " ", null), builder))
                        .executes(ctx -> 1))
                .then(literal("refresh").executes(ctx -> 1))
                .then(literal("status").executes(ctx -> 1)));
        return dispatcher.getCompletionSuggestions(dispatcher.parse(input, new Object())).join();
    }

    @Test
    void partialNameCompletesOnlyMatchingPlayersAndPreservesCommand() {
        Suggestions suggestions = complete("stt aL");
        assertEquals(List.of("Alex", "Alice"), suggestions.getList().stream().map(Suggestion::getText).toList());
        assertEquals(List.of("stt Alex", "stt Alice"), suggestions.getList().stream()
                .map(suggestion -> suggestion.apply("stt aL")).toList());
    }

    @Test
    void emptyPrefixIncludesPlayersAndSubcommands() {
        assertEquals(List.of("Alex", "Alice", "Bob", "IcePlayer", "refresh", "status"),
                complete("stt ").getList().stream().map(Suggestion::getText).toList());
    }

    @Test
    void unmatchedPrefixDoesNotSuggestUnrelatedPlayers() {
        assertEquals(List.of(), complete("stt Nobody").getList());
    }

    @Test
    void matchingDoesNotDependOnSystemLocale() {
        Locale original = Locale.getDefault();
        try {
            Locale.setDefault(Locale.forLanguageTag("tr-TR"));
            assertEquals(List.of("IcePlayer"), complete("stt i").getList().stream().map(Suggestion::getText).toList());
        } finally {
            Locale.setDefault(original);
        }
    }
}
