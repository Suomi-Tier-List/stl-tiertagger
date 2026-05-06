package com.tiertagger.util;

import com.tiertagger.config.AdvancedConfigScreen;
import com.tiertagger.config.ColorPickerScreen;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.minecraft.client.gui.screens.Screen;

public final class ScreenMouseEventsCompat {
    private ScreenMouseEventsCompat() {
    }

    public static void attach(Screen screen) {
        if (!(screen instanceof AdvancedConfigScreen)
                && !(screen instanceof ColorPickerScreen)) {
            return;
        }

        ScreenMouseEvents.afterMouseClick(screen).register((current, click, consumed) -> {
            boolean handled = false;

            if (current instanceof AdvancedConfigScreen advanced) {
                handled = advanced.handleMouseClicked(click.x(), click.y(), click.button());
            } else if (current instanceof ColorPickerScreen picker) {
                handled = picker.handleMouseClicked(click.x(), click.y(), click.button());
            }

            return consumed || handled;
        });

        if (screen instanceof ColorPickerScreen picker) {
            ScreenMouseEvents.afterMouseDrag(screen).register((current, click, dx, dy, consumed) ->
                    consumed || picker.handleMouseDragged(click.x(), click.y(), click.button(), dx, dy));
            ScreenMouseEvents.afterMouseRelease(screen).register((current, click, consumed) -> {
                picker.handleMouseReleased(click.x(), click.y(), click.button());
                return consumed;
            });
        }
    }
}
