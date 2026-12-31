package com.tiertagger.mixin;

import com.tiertagger.TierTaggerClient;
import com.tiertagger.config.ConfigManager;
import com.tiertagger.net.RankService;
import com.tiertagger.render.TierDisplayResolver;
import com.tiertagger.render.TierTextFormatter;
import com.tiertagger.util.GameProfileCompat;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.Locale;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.text.MutableText;
import net.minecraft.text.Text;

@Mixin(PlayerEntity.class)
public abstract class PlayerEntityMixin {

    @ModifyReturnValue(method = "getDisplayName", at = @At("RETURN"))
    private Text tiertagger$appendTierLabel(Text original) {
        if (ConfigManager.isDisabled() || !ConfigManager.isShowWorldNametags()) return original;
        if (original == null) return null;

        // In singleplayer and LAN games this also runs for the server's players. Changing those names would
        // send tiers in chat and death messages to everyone, including guests without the mod.
        PlayerEntity self = (PlayerEntity) (Object) this;
        if (!self.getEntityWorld().isClient()) return original;

        ConfigManager.ConfigData config = ConfigManager.get();
        MinecraftClient client = MinecraftClient.getInstance();
        if (client != null && client.player != null
                && self.getUuid().equals(client.player.getUuid())
                && Boolean.FALSE.equals(config.showSelf)) {
            return original;
        }

        String name = GameProfileCompat.getName(self.getGameProfile());
        if (name == null || name.isBlank()) name = original.getString();
        if (name == null || name.isBlank()) return original;

        ConfigManager.SlotPosition position = ConfigManager.getSlotAPosition();
        if (position == ConfigManager.SlotPosition.OFF) return original;
        ConfigManager.SeparatorMode separatorMode = ConfigManager.getSeparatorMode();
        boolean showPeak = ConfigManager.isShowPeakInNametag();
        String cacheKey = "tier:" + name.toLowerCase(Locale.ROOT) + ":" + config.selectedKit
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
            if (tierText == null) return original;
            TierTaggerClient.putNametagCache(cacheKey, tierText.copy());
        }

        MutableText result = Text.empty();
        if (position == ConfigManager.SlotPosition.LEFT) result.append(tierText);
        result.append(original);
        if (position == ConfigManager.SlotPosition.RIGHT) result.append(tierText);
        return result;
    }
}
