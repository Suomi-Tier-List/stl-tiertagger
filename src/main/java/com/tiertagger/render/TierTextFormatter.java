package com.tiertagger.render;

import com.tiertagger.util.KitType;
import com.tiertagger.config.ConfigManager;
import java.util.function.ToIntFunction;
import net.minecraft.text.MutableText;
import net.minecraft.text.Style;
import net.minecraft.text.StyleSpriteSource;
import net.minecraft.text.Text;
import net.minecraft.text.TextColor;
import net.minecraft.util.Identifier;

public final class TierTextFormatter {
    private static final Identifier MEDIUM_ICON_FONT = Identifier.of("minecraft", "tiertagger-icons-md");
    private static final Identifier SMALL_ICON_FONT = Identifier.of("minecraft", "tiertagger-icons-sm");
    private static final String SEPARATOR = " | ";

    private TierTextFormatter() {}

    public static MutableText formatNametag(
            TierDisplayResolver.TierDisplay display,
            ConfigManager.SlotPosition position,
            ConfigManager.SeparatorMode separatorMode,
            ToIntFunction<String> colorResolver
    ) {
        if (display == null) return null;
        String baseTier = TierDisplayResolver.baseTier(display.tier());
        int tierColor = colorResolver.applyAsInt(baseTier);
        MutableText result = Text.empty();

        if (position == ConfigManager.SlotPosition.RIGHT) {
            appendSeparator(result, separatorMode, tierColor, colorResolver);
        }
        appendIcon(result, display.kit(), MEDIUM_ICON_FONT, true);
        result.append(colored(display.tier(), tierColor));
        if (position == ConfigManager.SlotPosition.LEFT) {
            appendSeparator(result, separatorMode, tierColor, colorResolver);
        }
        return result;
    }

    public static MutableText formatChat(
            TierDisplayResolver.TierDisplay display,
            ToIntFunction<String> colorResolver
    ) {
        if (display == null) return null;
        MutableText result = Text.empty();
        appendIcon(result, display.kit(), SMALL_ICON_FONT, false);
        result.append(colored(display.tier(), colorResolver.applyAsInt(TierDisplayResolver.baseTier(display.tier()))));
        return result;
    }

    public static String iconForKit(String kit) {
        return KitType.iconForKit(kit);
    }

    private static void appendIcon(MutableText target, String kit, Identifier font, boolean trailingSpace) {
        String icon = iconForKit(kit);
        if (icon == null) return;
        target.append(Text.literal(icon).setStyle(
                Style.EMPTY.withFont(new StyleSpriteSource.Font(font))));
        if (trailingSpace) target.append(Text.literal(" "));
    }

    private static MutableText colored(String value, int color) {
        return Text.literal(value).setStyle(Style.EMPTY.withColor(TextColor.fromRgb(color)));
    }

    private static void appendSeparator(
            MutableText target,
            ConfigManager.SeparatorMode mode,
            int tierColor,
            ToIntFunction<String> colorResolver
    ) {
        if (mode == ConfigManager.SeparatorMode.OFF) {
            target.append(Text.literal(" "));
            return;
        }
        int color = mode == ConfigManager.SeparatorMode.ADAPTIVE
                ? tierColor
                : colorResolver.applyAsInt("SEPARATOR_STATIC");
        target.append(colored(SEPARATOR, color));
    }
}
