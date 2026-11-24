package com.tiertagger.util;

import java.util.Collection;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Extracts a Minecraft player name from vanilla and common multiplayer server chat formats. */
public final class ChatPlayerExtractor {
    private static final Pattern VANILLA_CHAT = Pattern.compile("<([A-Za-z0-9_]{1,16})>");
    private static final Pattern SERVER_CHAT = Pattern.compile(
            "(?:^|[\\s\\]\\)\\|»>])([A-Za-z0-9_]{2,16})\\s*(?:[:»>]|->)");

    private ChatPlayerExtractor() {}

    public static String extractSender(String rawMessage, Collection<String> onlinePlayerNames) {
        if (rawMessage == null || rawMessage.isBlank()) return null;
        String clean = stripFormattingCodes(rawMessage);

        Matcher vanilla = VANILLA_CHAT.matcher(clean);
        if (vanilla.find()) {
            return vanilla.group(1);
        }

        if (onlinePlayerNames == null || onlinePlayerNames.isEmpty()) return null;

        Matcher server = SERVER_CHAT.matcher(clean);
        while (server.find()) {
            String candidate = server.group(1);
            for (String online : onlinePlayerNames) {
                if (online != null && online.equalsIgnoreCase(candidate)) {
                    return online;
                }
            }
        }
        return null;
    }

    private static String stripFormattingCodes(String input) {
        StringBuilder sb = new StringBuilder(input.length());
        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);
            if (c == '§' && i + 1 < input.length()) {
                i++;
                continue;
            }
            sb.append(c);
        }
        return sb.toString();
    }
}
