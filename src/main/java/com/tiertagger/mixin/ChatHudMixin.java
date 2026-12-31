package com.tiertagger.mixin;

import com.tiertagger.TierTaggerClient;
import com.tiertagger.config.ConfigManager;
import com.tiertagger.net.RankService;
import com.tiertagger.render.TierDisplayResolver;
import com.tiertagger.render.TierTextFormatter;
import com.tiertagger.util.ChatPlayerExtractor;
import com.tiertagger.util.GameProfileCompat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.hud.ChatHud;
import net.minecraft.text.Text;

@Mixin(ChatHud.class)
public abstract class ChatHudMixin {

    @ModifyVariable(
            method = "addMessage(Lnet/minecraft/text/Text;Lnet/minecraft/network/message/MessageSignatureData;Lnet/minecraft/client/gui/hud/MessageIndicator;)V",
            at = @At("HEAD"),
            argsOnly = true
    )
    private Text tiertagger$injectChatIcon(Text message) {
        if (ConfigManager.isDisabled() || !ConfigManager.isShowChatTiers() || message == null) return message;

        List<String> onlineNames = collectOnlinePlayerNames();
        String name = ChatPlayerExtractor.extractSender(message.getString(), onlineNames);
        if (name == null) return message;

        ConfigManager.ConfigData config = ConfigManager.get();
        boolean showPeak = ConfigManager.isShowPeakInNametag();
        String cacheKey = "chat:" + name.toLowerCase(Locale.ROOT) + ":" + config.selectedKit + ":" + showPeak;

        Text prefix = TierTaggerClient.nametagCache.get(cacheKey);
        if (prefix == null) {
            RankService ranks = RankService.getInstance();
            TierDisplayResolver.TierDisplay display = TierDisplayResolver.resolve(
                    config.selectedKit,
                    ranks.getAllKitTiersForName(name),
                    ranks.getAllRetiredKitTiersForName(name),
                    ranks.getPeakKitTiersForName(name),
                    showPeak
            );
            prefix = TierTextFormatter.formatChat(display, ConfigManager::colorFor);
            if (prefix == null) return message;
            TierTaggerClient.putNametagCache(cacheKey, prefix.copy());
        }

        return Text.empty().append(prefix).append(Text.literal(" ")).append(message);
    }

    private static List<String> collectOnlinePlayerNames() {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null || client.getNetworkHandler() == null) return List.of();
        List<String> names = new ArrayList<>();
        for (var entry : client.getNetworkHandler().getPlayerList()) {
            String n = GameProfileCompat.getName(entry.getProfile());
            if (n != null && !n.isBlank()) names.add(n);
        }
        return names;
    }
}
