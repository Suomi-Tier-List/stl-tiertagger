package com.tiertagger.mixin;

import com.tiertagger.TierTaggerClient;
import com.tiertagger.config.ConfigManager;
import com.tiertagger.net.RankService;
import com.tiertagger.util.TierUtils;
import com.tiertagger.util.GameProfileCompat;
import net.minecraft.client.network.PlayerListEntry;
import net.minecraft.scoreboard.Team;
import net.minecraft.text.MutableText;
import net.minecraft.text.PlainTextContent;
import net.minecraft.text.Style;
import net.minecraft.text.Text;
import net.minecraft.text.TextColor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Map;
import java.util.regex.Pattern;

@Mixin(PlayerListEntry.class)
public abstract class PlayerListEntryMixin {

    private static final Pattern PAPI_PATTERN = Pattern.compile("%\\w+%");

    @Inject(method = "getDisplayName", at = @At("RETURN"), cancellable = true)
    private void tiertagger$appendTierToTabList(CallbackInfoReturnable<Text> cir) {
        if (ConfigManager.isDisabled()) return;
        if (!ConfigManager.isShowTabTiers()) return;
        Text original = cir.getReturnValue();

        PlayerListEntry self = (PlayerListEntry) (Object) this;
        String name = GameProfileCompat.getName(self.getProfile());
        if (name == null || name.isBlank()) {
            if (original != null) name = original.getString();
        }
        if (name == null || name.isBlank()) return;

        var cfg = ConfigManager.get();
        ConfigManager.SlotPosition slotAPos = ConfigManager.getSlotAPosition();
        if (slotAPos == ConfigManager.SlotPosition.OFF) return;
        ConfigManager.SeparatorMode sepMode  = ConfigManager.getSeparatorMode();
        boolean showPeak                     = ConfigManager.isShowPeakInNametag();

        // Cache tier component only — server display name fetched live each render to avoid stale prefix/suffix
        String cacheKey = "tabtier:" + name.toLowerCase(java.util.Locale.ROOT) + ":" + cfg.selectedKit
                + ":" + slotAPos.name() + ":" + sepMode.name() + ":" + showPeak
                + ":" + ConfigManager.isShowIcons() + ":" + ConfigManager.isShowRetiredPrefix();
        Text cachedTier = TierTaggerClient.nametagCache.get(cacheKey);

        MutableText slotA;
        if (cachedTier != null) {
            slotA = cachedTier.copy();
        } else {
            RankService rankService = RankService.getInstance();
            var kits    = rankService.getAllKitTiersForName(name);
            var retiredKits = rankService.getAllRetiredKitTiersForName(name);
            var peaks   = rankService.getPeakKitTiersForName(name);
            boolean hasTierData = (kits != null && !kits.isEmpty()) || (retiredKits != null && !retiredKits.isEmpty());
            if (!hasTierData) return;

            String slotAKit = null, slotATier = null;
            String canonical = canonicalKitName(cfg.selectedKit);
            if ("All".equalsIgnoreCase(canonical)) {
                Map<String, String> pool = new java.util.LinkedHashMap<>();
                java.util.Set<String> allKits = new java.util.HashSet<>();
                if (kits != null) allKits.addAll(kits.keySet());
                if (retiredKits != null) allKits.addAll(retiredKits.keySet());
                for (String kit : allKits) {
                    String currentTier = (kits != null) ? kits.get(kit) : null;
                    String retiredTier = (retiredKits != null) ? retiredKits.get(kit) : null;
                    String baselineTier = currentTier != null ? currentTier : retiredTier;
                    if (baselineTier == null) continue;
                    String peakTier = showPeak ? peaks.get(kit) : null;
                    String base = baselineTier.startsWith("R") ? baselineTier.substring(1) : baselineTier;
                    pool.put(kit, peakTier != null && TierUtils.tierScore(peakTier) < TierUtils.tierScore(base)
                            ? peakTier : baselineTier);
                }
                String[] best = pickBestKit(pool);
                if (best != null) { slotAKit = best[0]; slotATier = best[1]; }
            } else {
                slotAKit  = canonical;
                slotATier = (kits != null) ? kits.get(canonical) : null;
                if (slotATier == null && retiredKits != null) slotATier = retiredKits.get(canonical);
            }

            slotA = buildSlotText(slotAKit, slotATier, peaks, showPeak, sepMode,
                    slotAPos == ConfigManager.SlotPosition.LEFT ? "left" : "right");
            if (slotA == null) return;
            TierTaggerClient.putNametagCache(cacheKey, slotA.copy());
        }

        Text baseName = (original != null)
                ? stripPapiPlaceholders(original)
                : formatTeamName(self.getScoreboardTeam(), name);
        MutableText result = Text.empty();
        if (slotAPos == ConfigManager.SlotPosition.LEFT)  result.append(slotA);
        result.append(baseName);
        if (slotAPos == ConfigManager.SlotPosition.RIGHT) result.append(slotA);
        cir.setReturnValue(result);
    }

    private static Text stripPapiPlaceholders(Text text) {
        if (!text.getString().contains("%")) return text;
        return rebuildStripped(text);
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
            // Only strip surrounding whitespace when a placeholder was actually removed — never strip clean nodes
            if (!cleaned.equals(raw)) cleaned = cleaned.strip();
            result = Text.literal(cleaned).setStyle(text.getStyle());
        } else {
            result = MutableText.of(text.getContent()).setStyle(text.getStyle());
        }
        for (Text sibling : text.getSiblings()) {
            result.append(rebuildStripped(sibling));
        }
        return result;
    }

    private MutableText buildSlotText(String kit, String tier, Map<String, String> peaks,
                                       boolean showPeak, ConfigManager.SeparatorMode sepMode, String separatorSide) {
        if (tier == null || tier.isBlank()) return null;
        String base  = tier.startsWith("R") ? tier.substring(1) : tier;
        int tierRgb  = ConfigManager.colorFor(base);
        String sep   = " | ";

        MutableText t = Text.empty();
        if ("right".equals(separatorSide)) {
            if (sepMode != ConfigManager.SeparatorMode.OFF) {
                int sepRgb = sepMode == ConfigManager.SeparatorMode.ADAPTIVE ? tierRgb : ConfigManager.colorFor("SEPARATOR_STATIC");
                t.append(Text.literal(sep).setStyle(Style.EMPTY.withColor(TextColor.fromRgb(sepRgb))));
            } else {
                t.append(Text.literal(" "));
            }
        }

        if (ConfigManager.isShowIcons() && kit != null) {
            String icon = iconForCanonicalKit(kit);
            if (icon != null) {
                net.minecraft.util.Identifier iconFont = net.minecraft.util.Identifier.of("minecraft", "tiertagger-icons-md");
                t.append(Text.literal(icon).setStyle(Style.EMPTY.withFont(new net.minecraft.text.StyleSpriteSource.Font(iconFont))));
                t.append(Text.literal(" "));
            }
        }

        String displayTier = tier;
        if (showPeak && kit != null && peaks != null) {
            String peak = peaks.get(kit);
            if (peak != null && !peak.isBlank()) {
                String peakBase = peak.startsWith("R") ? peak.substring(1) : peak;
                if (TierUtils.tierScore(peakBase) < TierUtils.tierScore(base)) {
                    displayTier = peak;
                }
            }
        }
        String displayBase = displayTier.startsWith("R") ? displayTier.substring(1) : displayTier;
        if (!ConfigManager.isShowRetiredPrefix() && displayTier.startsWith("R")) {
            displayTier = displayTier.substring(1);
        }
        int displayRgb = ConfigManager.colorFor(displayBase);
        t.append(Text.literal(displayTier).setStyle(Style.EMPTY.withColor(TextColor.fromRgb(displayRgb))));

        if ("left".equals(separatorSide)) {
            if (sepMode != ConfigManager.SeparatorMode.OFF) {
                int sepRgb = sepMode == ConfigManager.SeparatorMode.ADAPTIVE ? tierRgb : ConfigManager.colorFor("SEPARATOR_STATIC");
                t.append(Text.literal(sep).setStyle(Style.EMPTY.withColor(TextColor.fromRgb(sepRgb))));
            } else {
                t.append(Text.literal(" "));
            }
        }

        return t;
    }

    private String iconForCanonicalKit(String kit) {
        if (kit == null) return null;
        return switch (kit) {
            case "Axe"     -> "";
            case "Mace"    -> "";
            case "NethPot" -> "";
            case "DiaPot"  -> "";
            case "SMP"     -> "";
            case "Sword"   -> "";
            case "UHC"     -> "";
            case "Crystal" -> "";
            default -> null;
        };
    }

    private String canonicalKitName(String raw) {
        if (raw == null || raw.isBlank()) return "All";
        return switch (raw.toLowerCase(java.util.Locale.ROOT)) {
            case "sword", "beast" -> "Sword";
            case "axe"            -> "Axe";
            case "nethpot", "nethop" -> "NethPot";
            case "uhc"            -> "UHC";
            case "diapot"         -> "DiaPot";
            case "crystal"        -> "Crystal";
            case "smp"            -> "SMP";
            case "mace"           -> "Mace";
            case "all"            -> "All";
            default               -> raw;
        };
    }

    private static String[] pickBestKit(Map<String, String> kits) {
        String bestKit = null; String bestTier = null; int bestScore = Integer.MAX_VALUE;
        for (var e : kits.entrySet()) {
            String b = e.getValue().startsWith("R") ? e.getValue().substring(1) : e.getValue();
            int s = TierUtils.tierScore(b);
            if (s < bestScore) { bestScore = s; bestKit = e.getKey(); bestTier = e.getValue(); }
        }
        return bestKit != null ? new String[]{bestKit, bestTier} : null;
    }
}
