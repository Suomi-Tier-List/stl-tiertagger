package com.tiertagger.mixin;

import com.tiertagger.TierTaggerClient;
import com.tiertagger.config.ConfigManager;
import com.tiertagger.net.RankService;
import com.tiertagger.render.TierDisplayResolver;
import com.tiertagger.render.TierTextFormatter;
import net.minecraft.client.gui.hud.ChatHud;
import net.minecraft.client.gui.hud.MessageIndicator;
import net.minecraft.network.message.MessageSignatureData;
import net.minecraft.text.MutableText;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Mixin(ChatHud.class)
public abstract class ChatHudMixin {
    private static final Pattern NAME_PATTERN = Pattern.compile("<([A-Za-z0-9_]{1,16})>");

    @ModifyVariable(
            method = "addMessage(Lnet/minecraft/text/Text;Lnet/minecraft/network/message/MessageSignatureData;Lnet/minecraft/client/gui/hud/MessageIndicator;)V",
            at = @At("HEAD"),
            argsOnly = true
    )
    private Text tiertagger$injectChatIcon(Text message) {
        if (ConfigManager.isDisabled() || !ConfigManager.isShowChatTiers() || message == null) return message;

        Matcher matcher = NAME_PATTERN.matcher(message.getString());
        if (!matcher.find()) return message;
        String name = matcher.group(1);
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

        MutableText result = Text.empty().append(prefix).append(Text.literal(" ")).append(message);
        return result;
    }
}
