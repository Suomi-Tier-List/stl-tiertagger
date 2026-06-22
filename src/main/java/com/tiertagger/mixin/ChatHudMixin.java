package com.tiertagger.mixin;

import com.tiertagger.TierTaggerClient;
import com.tiertagger.config.ConfigManager;
import com.tiertagger.net.RankService;
import com.tiertagger.util.TierUtils;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.TextColor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

// TODO(Ravel): can not resolve target class ChatHud
// TODO(Ravel): can not resolve target class ChatHud
@Mixin(ChatComponent.class)
public abstract class ChatHudMixin {

    private static final Pattern NAME_PATTERN = Pattern.compile("<([A-Za-z0-9_]{1,16})>");

    // TODO(Ravel): no target class
// TODO(Ravel): no target class
    @ModifyVariable(method = "addMessage", at = @At("HEAD"), argsOnly = true)
    private Component tiertagger$injectChatIcon(Component message) {
        if (ConfigManager.isDisabled()) return message;
        if (message == null) return message;

        String raw = message.getString();
        Matcher m = NAME_PATTERN.matcher(raw);
        if (!m.find()) return message;
        String name = m.group(1);

        String cacheKey = "chat:" + name.toLowerCase(java.util.Locale.ROOT) + ":" + com.tiertagger.config.ConfigManager.get().selectedKit;
        Component hit = TierTaggerClient.nametagCache.get(cacheKey);

        Component iconPrefix;
        if (hit != null) {
            iconPrefix = hit;
        } else {
            RankService rankService = RankService.getInstance();
            var kits = rankService.getAllKitTiersForName(name);
            var retired = rankService.getAllRetiredKitTiersForName(name);
            var overall = rankService.getOverallBestForName(name);
            boolean hasTier = !kits.isEmpty() || !retired.isEmpty() || overall != null;
            if (!hasTier) return message;

            var cfg = ConfigManager.get();
            String canonical = canonicalKitName(cfg.selectedKit);
            String kit = null, tier = null;
            if ("All".equalsIgnoreCase(canonical)) {
                if (overall != null && overall.tierCode != null && !overall.tierCode.isBlank()) {
                    kit = overall.kit; tier = overall.tierCode;
                } else if (kits != null && !kits.isEmpty()) {
                    String[] best = pickBestKit(kits);
                    if (best != null) { kit = best[0]; tier = best[1]; }
                }
            } else if (kits != null) {
                kit = canonical; tier = kits.get(canonical);
                if (tier == null) tier = retired.get(canonical);
            }
            if (tier == null || tier.isBlank()) return message;

            iconPrefix = buildIconText(kit, tier);
            TierTaggerClient.putNametagCache(cacheKey, iconPrefix);
        }

        MutableComponent result = Component.empty().append(iconPrefix).append(Component.literal(" ")).append(message);
        return result;
    }

    private Component buildIconText(String kit, String tier) {
        String base = tier.startsWith("R") ? tier.substring(1) : tier;
        int rgb = ConfigManager.colorFor(base);
        MutableComponent t = Component.empty();
        if (kit != null) {
            String icon = iconForCanonicalKit(kit);
            if (icon != null) {
                net.minecraft.resources.Identifier iconFont = net.minecraft.resources.Identifier.fromNamespaceAndPath("minecraft", "tiertagger-icons-sm");
                t.append(Component.literal(icon).setStyle(Style.EMPTY.withFont(new net.minecraft.network.chat.FontDescription.Resource(iconFont))));
            }
        }
        t.append(Component.literal(tier).setStyle(Style.EMPTY.withColor(TextColor.fromRgb(rgb))));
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
