package com.tiertagger.util;

import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;

import java.util.Collection;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;

public final class PlayerNameSuggestions {
    private PlayerNameSuggestions() {}

    public static CompletableFuture<Suggestions> suggest(Collection<String> names, SuggestionsBuilder builder) {
        String prefix = builder.getRemainingLowerCase();
        for (String name : names) {
            if (name != null && !name.isBlank() && name.toLowerCase(Locale.ROOT).startsWith(prefix)) {
                builder.suggest(name);
            }
        }
        return builder.buildFuture();
    }
}
