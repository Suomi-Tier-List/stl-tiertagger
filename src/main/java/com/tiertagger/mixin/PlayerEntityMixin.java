package com.tiertagger.mixin;

import com.tiertagger.TierTaggerClient;
import com.tiertagger.config.ConfigManager;
import com.tiertagger.net.RankService;
import com.tiertagger.util.GameProfileCompat;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.text.MutableText;
import net.minecraft.text.Style;
import net.minecraft.text.Text;
import net.minecraft.text.TextColor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Map;

@Mixin(PlayerEntity.class)
public abstract class PlayerEntityMixin {

    @Inject(method = "getDisplayName", at = @At("RETURN"), cancellable = true)
    private void tiertagger$appendTierLabel(CallbackInfoReturnable<Text> cir) {
        if (ConfigManager.isDisabled()) return;
        Text original = cir.getReturnValue();
        if (original == null) return;

        var cfg = ConfigManager.get();
        MinecraftClient client = MinecraftClient.getInstance();
        if (client != null && client.player != null) {
            PlayerEntity self = (PlayerEntity) (Object) this;
            if (self.getUuid().equals(client.player.getUuid()) && cfg.showSelf != null && !cfg.showSelf) return;
            double d = cfg.drawDistanceBlocks;
            if (self.squaredDistanceTo(client.player) > d * d) return;
        }

        PlayerEntity self = (PlayerEntity) (Object) this;
        String name = GameProfileCompat.getName(self.getGameProfile());
        if (name == null || name.isBlank()) name = original.getString();
        if (name == null || name.isBlank()) return;

        // Cache hit
        String cacheKey = name.toLowerCase(java.util.Locale.ROOT);
        Text hit = TierTaggerClient.nametagCache.get(cacheKey);
        if (hit != null) { cir.setReturnValue(hit); return; }

        RankService rankService = RankService.getInstance();
        var kits                     = rankService.getAllKitTiersForName(name);
        var overallFromLeaderboard   = rankService.getOverallBestForName(name);
        var peaks                    = rankService.getPeakKitTiersForName(name);
        boolean hasTierData          = (kits != null && !kits.isEmpty()) || overallFromLeaderboard != null;
        if (!hasTierData) return;

        ConfigManager.SlotPosition slotAPos = ConfigManager.getSlotAPosition();
        ConfigManager.SeparatorMode sepMode  = ConfigManager.getSeparatorMode();
        boolean showPeak                     = ConfigManager.isShowPeakInNametag();

        // Resolve Slot A (selected kit / All)
        String slotAKit = null, slotATier = null;
        if (hasTierData && slotAPos != ConfigManager.SlotPosition.OFF) {
            String canonical = canonicalKitName(cfg.selectedKit);
            if ("All".equalsIgnoreCase(canonical)) {
                if (overallFromLeaderboard != null && overallFromLeaderboard.tierCode != null && !overallFromLeaderboard.tierCode.isBlank()) {
                    slotAKit  = overallFromLeaderboard.kit;
                    slotATier = overallFromLeaderboard.tierCode;
                } else if (kits != null && !kits.isEmpty()) {
                    String[] best = pickBestKit(kits);
                    if (best != null) { slotAKit = best[0]; slotATier = best[1]; }
                }
            } else if (kits != null) {
                slotAKit  = canonical;
                slotATier = kits.get(canonical);
            }
        }

        MutableText result = Text.empty();
        MutableText slotA = buildSlotText(slotAKit, slotATier, peaks, showPeak, sepMode,
                slotAPos == ConfigManager.SlotPosition.LEFT ? "left" : "right");

        if (slotAPos == ConfigManager.SlotPosition.LEFT  && slotA != null) result.append(slotA);
        result.append(original);
        if (slotAPos == ConfigManager.SlotPosition.RIGHT && slotA != null) result.append(slotA);

        TierTaggerClient.nametagCache.put(cacheKey, result.copy());
        cir.setReturnValue(result);
    }

    private MutableText buildSlotText(String kit, String tier, Map<String, String> peaks,
                                       boolean showPeak, ConfigManager.SeparatorMode sepMode, String separatorSide) {
        if (tier == null || tier.isBlank()) return null;
        String base   = tier.startsWith("R") ? tier.substring(1) : tier;
        int tierRgb   = ConfigManager.colorFor(base);
        String sep    = " | ";

        MutableText t = Text.empty();
        if (sepMode != ConfigManager.SeparatorMode.OFF && "right".equals(separatorSide)) {
            int sepRgb = sepMode == ConfigManager.SeparatorMode.ADAPTIVE ? tierRgb : ConfigManager.colorFor("SEPARATOR_STATIC");
            t.append(Text.literal(sep).setStyle(Style.EMPTY.withColor(TextColor.fromRgb(sepRgb))));
        }

        if (kit != null) {
            String icon = iconForCanonicalKit(kit);
            if (icon != null) {
                net.minecraft.util.Identifier iconFont = net.minecraft.util.Identifier.of("minecraft", "tiertagger-icons-sm");
                t.append(Text.literal(icon).setStyle(Style.EMPTY.withFont(new net.minecraft.text.StyleSpriteSource.Font(iconFont))));
                t.append(Text.literal(" "));
            }
        }
        String displayTier = tier;
        if (showPeak && kit != null && peaks != null) {
            String peak = peaks.get(kit);
            if (peak != null && !peak.isBlank()) {
                String peakBase = peak.startsWith("R") ? peak.substring(1) : peak;
                if (tierScore(peakBase) < tierScore(base)) {
                    displayTier = peak;
                }
            }
        }
        String displayBase = displayTier.startsWith("R") ? displayTier.substring(1) : displayTier;
        int displayRgb = ConfigManager.colorFor(displayBase);
        t.append(Text.literal(displayTier).setStyle(Style.EMPTY.withColor(TextColor.fromRgb(displayRgb))));

        if (sepMode != ConfigManager.SeparatorMode.OFF && "left".equals(separatorSide)) {
            int sepRgb = sepMode == ConfigManager.SeparatorMode.ADAPTIVE ? tierRgb : ConfigManager.colorFor("SEPARATOR_STATIC");
            t.append(Text.literal(sep).setStyle(Style.EMPTY.withColor(TextColor.fromRgb(sepRgb))));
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
            int s = tierScore(b);
            if (s < bestScore) { bestScore = s; bestKit = e.getKey(); bestTier = e.getValue(); }
        }
        return bestKit != null ? new String[]{bestKit, bestTier} : null;
    }

    private static int tierScore(String tier) {
        if (tier == null) return Integer.MAX_VALUE;
        String t = tier.toUpperCase(java.util.Locale.ROOT);
        return switch (t) {
            case "HT1" -> 1;
            case "LT1" -> 2;
            case "HT2" -> 3;
            case "LT2" -> 4;
            case "HT3" -> 5;
            case "LT3" -> 6;
            case "HT4" -> 7;
            case "LT4" -> 8;
            case "HT5" -> 9;
            case "LT5" -> 10;
            default -> Integer.MAX_VALUE;
        };
    }
}
