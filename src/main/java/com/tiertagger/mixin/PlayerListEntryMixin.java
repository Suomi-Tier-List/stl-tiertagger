package com.tiertagger.mixin;

import com.tiertagger.TierTaggerClient;
import com.tiertagger.config.ConfigManager;
import com.tiertagger.net.RankService;
import com.tiertagger.render.TierDisplayResolver;
import com.tiertagger.render.TierTextFormatter;
import com.tiertagger.util.GameProfileCompat;
import net.minecraft.client.network.PlayerListEntry;
import net.minecraft.scoreboard.Team;
import net.minecraft.text.MutableText;
import net.minecraft.text.PlainTextContent;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Locale;
import java.util.regex.Pattern;

@Mixin(PlayerListEntry.class)
public abstract class PlayerListEntryMixin {
    private static final Pattern PAPI_PATTERN = Pattern.compile("%\\w+%");

    @Inject(method = "getDisplayName", at = @At("RETURN"), cancellable = true)
    private void tiertagger$appendTierToTabList(CallbackInfoReturnable<Text> cir) {
        if (ConfigManager.isDisabled() || !ConfigManager.isShowTabTiers()) return;
        Text original = cir.getReturnValue();
        PlayerListEntry self = (PlayerListEntry) (Object) this;
        String name = GameProfileCompat.getName(self.getProfile());
        if ((name == null || name.isBlank()) && original != null) name = original.getString();
        if (name == null || name.isBlank()) return;

        ConfigManager.ConfigData config = ConfigManager.get();
        ConfigManager.SlotPosition position = ConfigManager.getSlotAPosition();
        if (position == ConfigManager.SlotPosition.OFF) return;
        ConfigManager.SeparatorMode separatorMode = ConfigManager.getSeparatorMode();
        boolean showPeak = ConfigManager.isShowPeakInNametag();
        String cacheKey = "tabtier:" + name.toLowerCase(Locale.ROOT) + ":" + config.selectedKit
                + ":" + position.name() + ":" + separatorMode.name() + ":" + showPeak;

        Text cached = TierTaggerClient.nametagCache.get(cacheKey);
        MutableText tierText;
        if (cached != null) {
            tierText = cached.copy();
        } else {
            RankService ranks = RankService.getInstance();
            TierDisplayResolver.TierDisplay display = TierDisplayResolver.resolve(
                    config.selectedKit,
                    ranks.getAllKitTiersForName(name),
                    ranks.getAllRetiredKitTiersForName(name),
                    ranks.getPeakKitTiersForName(name),
                    showPeak
            );
            tierText = TierTextFormatter.formatNametag(display, position, separatorMode, ConfigManager::colorFor);
            if (tierText == null) return;
            TierTaggerClient.putNametagCache(cacheKey, tierText.copy());
        }

        Text baseName = original != null
                ? stripPapiPlaceholders(original)
                : formatTeamName(self.getScoreboardTeam(), name);
        MutableText result = Text.empty();
        if (position == ConfigManager.SlotPosition.LEFT) result.append(tierText);
        result.append(baseName);
        if (position == ConfigManager.SlotPosition.RIGHT) result.append(tierText);
        cir.setReturnValue(result);
    }

    private static Text stripPapiPlaceholders(Text text) {
        return text.getString().contains("%") ? rebuildStripped(text) : text;
    }

    private static Text formatTeamName(Team team, String name) {
        MutableText literal = Text.literal(name);
        return team != null ? team.decorateName(literal) : literal;
    }

    private static MutableText rebuildStripped(Text text) {
        MutableText result;
        if (text.getContent() instanceof PlainTextContent plain) {
            String raw = plain.string();
            String cleaned = PAPI_PATTERN.matcher(raw).replaceAll("");
            if (!cleaned.equals(raw)) cleaned = cleaned.strip();
            result = Text.literal(cleaned).setStyle(text.getStyle());
        } else {
            result = MutableText.of(text.getContent()).setStyle(text.getStyle());
        }
        for (Text sibling : text.getSiblings()) result.append(rebuildStripped(sibling));
        return result;
    }
}
