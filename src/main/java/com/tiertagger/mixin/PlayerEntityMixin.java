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
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.entity.player.Player;

@Mixin(Player.class)
public abstract class PlayerEntityMixin {

    @ModifyReturnValue(method = "getDisplayName", at = @At("RETURN"))
    private Component tiertagger$appendTierLabel(Component original) {
        if (ConfigManager.isDisabled() || !ConfigManager.isShowWorldNametags()) return original;
        if (original == null) return null;

        // In singleplayer and LAN games this also runs for the server's players. Changing those names would
        // send tiers in chat and death messages to everyone, including guests without the mod.
        Player self = (Player) (Object) this;
        if (!self.level().isClientSide()) return original;

        ConfigManager.ConfigData config = ConfigManager.get();
        Minecraft client = Minecraft.getInstance();
        if (client != null && client.player != null
                && self.getUUID().equals(client.player.getUUID())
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

        Component cached = TierTaggerClient.nametagCache.get(cacheKey);
        MutableComponent tierText;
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

        MutableComponent result = Component.empty();
        if (position == ConfigManager.SlotPosition.LEFT) result.append(tierText);
        result.append(original);
        if (position == ConfigManager.SlotPosition.RIGHT) result.append(tierText);
        return result;
    }
}
