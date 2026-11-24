package com.tiertagger.mixin;

import com.tiertagger.TierTaggerClient;
import com.tiertagger.config.ConfigManager;
import com.tiertagger.net.RankService;
import com.tiertagger.render.TierDisplayResolver;
import com.tiertagger.render.TierTextFormatter;
import com.tiertagger.util.ChatPlayerExtractor;
import com.tiertagger.util.GameProfileCompat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

@Mixin(ChatComponent.class)
public abstract class ChatHudMixin {

    @ModifyVariable(
            method = "addMessage(Lnet/minecraft/network/chat/Component;Lnet/minecraft/network/chat/MessageSignature;Lnet/minecraft/client/multiplayer/chat/GuiMessageSource;Lnet/minecraft/client/multiplayer/chat/GuiMessageTag;)V",
            at = @At("HEAD"),
            argsOnly = true
    )
    private Component tiertagger$injectChatIcon(Component message) {
        if (ConfigManager.isDisabled() || !ConfigManager.isShowChatTiers() || message == null) return message;

        List<String> onlineNames = collectOnlinePlayerNames();
        String name = ChatPlayerExtractor.extractSender(message.getString(), onlineNames);
        if (name == null) return message;

        ConfigManager.ConfigData config = ConfigManager.get();
        boolean showPeak = ConfigManager.isShowPeakInNametag();
        String cacheKey = "chat:" + name.toLowerCase(Locale.ROOT) + ":" + config.selectedKit + ":" + showPeak;

        Component prefix = TierTaggerClient.nametagCache.get(cacheKey);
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

        return Component.empty().append(prefix).append(Component.literal(" ")).append(message);
    }

    private static List<String> collectOnlinePlayerNames() {
        Minecraft client = Minecraft.getInstance();
        if (client == null || client.getConnection() == null) return List.of();
        List<String> names = new ArrayList<>();
        for (var entry : client.getConnection().getOnlinePlayers()) {
            String n = GameProfileCompat.getName(entry.getProfile());
            if (n != null && !n.isBlank()) names.add(n);
        }
        return names;
    }
}
