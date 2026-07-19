package com.tiertagger.mixin;

import com.tiertagger.TierTaggerClient;
import com.tiertagger.config.ConfigManager;
import com.tiertagger.net.RankService;
import com.tiertagger.util.TierUtils;
import net.minecraft.client.gui.hud.ChatHud;
import net.minecraft.client.gui.hud.MessageIndicator;
import net.minecraft.network.message.MessageSignatureData;
import net.minecraft.text.MutableText;
import net.minecraft.text.ClickEvent;
import net.minecraft.text.Style;
import net.minecraft.text.Text;
import net.minecraft.text.TextColor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Mixin(ChatHud.class)
public abstract class ChatHudMixin {

    private static final Pattern NAME_PATTERN = Pattern.compile("<([A-Za-z0-9_]{1,16})>");

    @ModifyVariable(method = "addMessage(Lnet/minecraft/text/Text;Lnet/minecraft/network/message/MessageSignatureData;Lnet/minecraft/client/gui/hud/MessageIndicator;)V",
            at = @At("HEAD"), argsOnly = true)
    private Text tiertagger$injectChatIcon(Text message) {
        if (ConfigManager.isDisabled()) return message;
        if (!ConfigManager.isShowChatTiers()) return message;
        if (message == null) return message;

        String raw = message.getString();
        Matcher m = NAME_PATTERN.matcher(raw);
        if (!m.find()) return message;
        String name = m.group(1);

        String cacheKey = "chat:" + name.toLowerCase(java.util.Locale.ROOT) + ":" + ConfigManager.get().selectedKit
                + ":" + ConfigManager.isShowIcons() + ":" + ConfigManager.isShowRetiredPrefix()
                + ":" + ConfigManager.isShowPeakInNametag();
        Text hit = TierTaggerClient.nametagCache.get(cacheKey);

        Text iconPrefix;
        if (hit != null) {
            iconPrefix = hit;
        } else {
            RankService rankService = RankService.getInstance();
            var kits = rankService.getAllKitTiersForName(name);
            var retiredKits = rankService.getAllRetiredKitTiersForName(name);
            var peaks = rankService.getPeakKitTiersForName(name);
            boolean hasTier = (kits != null && !kits.isEmpty()) || (retiredKits != null && !retiredKits.isEmpty());
            if (!hasTier) return message;

            var cfg = ConfigManager.get();
            String canonical = canonicalKitName(cfg.selectedKit);
            String kit = null, tier = null;
            boolean showPeak = ConfigManager.isShowPeakInNametag();
            if ("All".equalsIgnoreCase(canonical)) {
                Map<String, String> pool = new java.util.LinkedHashMap<>();
                java.util.Set<String> allKits = new java.util.HashSet<>();
                if (kits != null) allKits.addAll(kits.keySet());
                if (retiredKits != null) allKits.addAll(retiredKits.keySet());
                for (String candidateKit : allKits) {
                    String current = kits == null ? null : kits.get(candidateKit);
                    String retired = retiredKits == null ? null : retiredKits.get(candidateKit);
                    String baseline = current != null ? current : retired;
                    if (baseline == null) continue;
                    String peak = showPeak ? peaks.get(candidateKit) : null;
                    String base = baseline.startsWith("R") ? baseline.substring(1) : baseline;
                    pool.put(candidateKit, peak != null && TierUtils.tierScore(peak) < TierUtils.tierScore(base)
                            ? peak : baseline);
                }
                String[] best = pickBestKit(pool);
                if (best != null) { kit = best[0]; tier = best[1]; }
            } else {
                kit = canonical; tier = kits.get(canonical);
                if (tier == null && retiredKits != null) tier = retiredKits.get(canonical);
                String peak = showPeak ? peaks.get(canonical) : null;
                String base = tier != null && tier.startsWith("R") ? tier.substring(1) : tier;
                if (peak != null && base != null && TierUtils.tierScore(peak) < TierUtils.tierScore(base)) tier = peak;
            }
            if (tier == null || tier.isBlank()) return message;

            iconPrefix = buildIconText(kit, tier);
            TierTaggerClient.putNametagCache(cacheKey, iconPrefix);
        }

        ClickEvent.RunCommand openProfile = new ClickEvent.RunCommand("/stt " + name);
        Text clickableTier = iconPrefix.copy().styled(style -> style.withClickEvent(openProfile).withUnderline(true));
        Text clickableMessage = message.copy().styled(style -> style.withClickEvent(openProfile));
        MutableText result = Text.empty().append(clickableTier).append(Text.literal(" ")).append(clickableMessage);
        return result;
    }

    private Text buildIconText(String kit, String tier) {
        String base = tier.startsWith("R") ? tier.substring(1) : tier;
        int rgb = ConfigManager.colorFor(base);
        MutableText t = Text.empty();
        if (ConfigManager.isShowIcons() && kit != null) {
            String icon = iconForCanonicalKit(kit);
            if (icon != null) {
                net.minecraft.util.Identifier iconFont = net.minecraft.util.Identifier.of("minecraft", "tiertagger-icons-sm");
                t.append(Text.literal(icon).setStyle(Style.EMPTY.withFont(new net.minecraft.text.StyleSpriteSource.Font(iconFont))));
            }
        }
        String displayTier = !ConfigManager.isShowRetiredPrefix() && tier.startsWith("R")
                ? tier.substring(1) : tier;
        t.append(Text.literal(displayTier).setStyle(Style.EMPTY.withColor(TextColor.fromRgb(rgb))));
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
