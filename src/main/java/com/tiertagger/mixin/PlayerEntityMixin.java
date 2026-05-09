package com.tiertagger.mixin;

import com.tiertagger.TierTaggerClient;
import com.tiertagger.config.ConfigManager;
import com.tiertagger.net.RankService;
import com.tiertagger.util.TierUtils;
import com.tiertagger.util.GameProfileCompat;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.TextColor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Map;

// TODO(Ravel): can not resolve target class Player
// TODO(Ravel): can not resolve target class Player
@Mixin(Player.class)
public abstract class PlayerEntityMixin {

    // TODO(Ravel): no target class
// TODO(Ravel): no target class
    @Inject(method = "getDisplayName", at = @At("RETURN"), cancellable = true)
    private void tiertagger$appendTierLabel(CallbackInfoReturnable<Component> cir) {
        if (ConfigManager.isDisabled()) return;
        Component original = cir.getReturnValue();
        if (original == null) return;

        var cfg = ConfigManager.get();
        Minecraft client = Minecraft.getInstance();
        if (client != null && client.player != null) {
            Player self = (Player) (Object) this;
            if (self.getUUID().equals(client.player.getUUID()) && cfg.showSelf != null && !cfg.showSelf) return;
        }

        Player self = (Player) (Object) this;
        String name = GameProfileCompat.getName(self.getGameProfile());
        if (name == null || name.isBlank()) name = original.getString();
        if (name == null || name.isBlank()) return;

        ConfigManager.SlotPosition slotAPos = ConfigManager.getSlotAPosition();
        if (slotAPos == ConfigManager.SlotPosition.OFF) return;
        ConfigManager.SeparatorMode sepMode = ConfigManager.getSeparatorMode();
        boolean showPeak = ConfigManager.isShowPeakInNametag();

        // Cache tier component only — not the full result — so server display name changes are reflected live
        String cacheKey = "tier:" + name.toLowerCase(java.util.Locale.ROOT) + ":" + cfg.selectedKit + ":" + slotAPos.name();
        Component cachedTier = TierTaggerClient.nametagCache.get(cacheKey);

        MutableComponent slotA;
        if (cachedTier != null) {
            slotA = cachedTier.copy();
        } else {
            RankService rankService = RankService.getInstance();
            var kits   = rankService.getAllKitTiersForName(name);
            var lbKits = rankService.getAllLeaderboardKitTiersForName(name);
            var peaks  = rankService.getPeakKitTiersForName(name);
            boolean hasTierData = (kits != null && !kits.isEmpty()) || (lbKits != null && !lbKits.isEmpty());
            if (!hasTierData) return;

            String slotAKit = null, slotATier = null;
            String canonical = canonicalKitName(cfg.selectedKit);
            if ("All".equalsIgnoreCase(canonical)) {
                Map<String, String> pool = new java.util.LinkedHashMap<>();
                java.util.Set<String> allKits = new java.util.HashSet<>();
                if (kits != null) allKits.addAll(kits.keySet());
                allKits.addAll(lbKits.keySet());
                for (String kit : allKits) {
                    String currentTier = (kits != null) ? kits.get(kit) : null;
                    String lbTier = lbKits.get(kit);
                    if (currentTier == null) {
                        if (lbTier != null) pool.put(kit, lbTier);
                    } else if (showPeak && lbTier != null) {
                        String lbBase  = lbTier.startsWith("R")      ? lbTier.substring(1)      : lbTier;
                        String curBase = currentTier.startsWith("R") ? currentTier.substring(1) : currentTier;
                        pool.put(kit, TierUtils.tierScore(lbBase) < TierUtils.tierScore(curBase) ? lbTier : currentTier);
                    } else {
                        pool.put(kit, currentTier);
                    }
                }
                String[] best = pickBestKit(pool);
                if (best != null) { slotAKit = best[0]; slotATier = best[1]; }
            } else {
                slotAKit  = canonical;
                slotATier = (kits != null) ? kits.get(canonical) : null;
                if (slotATier == null) slotATier = lbKits.get(canonical);
            }

            slotA = buildSlotText(slotAKit, slotATier, peaks, showPeak, sepMode,
                    slotAPos == ConfigManager.SlotPosition.LEFT ? "left" : "right");
            if (slotA == null) return;
            TierTaggerClient.putNametagCache(cacheKey, slotA.copy());
        }

        MutableComponent result = Component.empty();
        if (slotAPos == ConfigManager.SlotPosition.LEFT)  result.append(slotA);
        result.append(original);
        if (slotAPos == ConfigManager.SlotPosition.RIGHT) result.append(slotA);
        cir.setReturnValue(result);
    }

    private MutableComponent buildSlotText(String kit, String tier, Map<String, String> peaks,
                                       boolean showPeak, ConfigManager.SeparatorMode sepMode, String separatorSide) {
        if (tier == null || tier.isBlank()) return null;
        String base   = tier.startsWith("R") ? tier.substring(1) : tier;
        int tierRgb   = ConfigManager.colorFor(base);
        String sep    = " | ";

        MutableComponent t = Component.empty();
        if ("right".equals(separatorSide)) {
            if (sepMode != ConfigManager.SeparatorMode.OFF) {
                int sepRgb = sepMode == ConfigManager.SeparatorMode.ADAPTIVE ? tierRgb : ConfigManager.colorFor("SEPARATOR_STATIC");
                t.append(Component.literal(sep).setStyle(Style.EMPTY.withColor(TextColor.fromRgb(sepRgb))));
            } else {
                t.append(Component.literal(" "));
            }
        }

        if (kit != null) {
            String icon = iconForCanonicalKit(kit);
            if (icon != null) {
                net.minecraft.resources.Identifier iconFont = net.minecraft.resources.Identifier.fromNamespaceAndPath("minecraft", "tiertagger-icons-sm");
                t.append(Component.literal(icon).setStyle(Style.EMPTY.withFont(new net.minecraft.network.chat.FontDescription.Resource(iconFont))));
                t.append(Component.literal(" "));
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
        int displayRgb = ConfigManager.colorFor(displayBase);
        t.append(Component.literal(displayTier).setStyle(Style.EMPTY.withColor(TextColor.fromRgb(displayRgb))));

        if ("left".equals(separatorSide)) {
            if (sepMode != ConfigManager.SeparatorMode.OFF) {
                int sepRgb = sepMode == ConfigManager.SeparatorMode.ADAPTIVE ? tierRgb : ConfigManager.colorFor("SEPARATOR_STATIC");
                t.append(Component.literal(sep).setStyle(Style.EMPTY.withColor(TextColor.fromRgb(sepRgb))));
            } else {
                t.append(Component.literal(" "));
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
