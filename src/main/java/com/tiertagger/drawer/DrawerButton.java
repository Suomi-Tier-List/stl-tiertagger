package com.tiertagger.drawer;

import com.tiertagger.ui.HudTheme;
import com.tiertagger.ui.UiMotion;
import java.util.function.BooleanSupplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import org.jetbrains.annotations.Nullable;

/** Clickable drawer control. The look comes from a painter; focus, sound and narration come from vanilla. */
final class DrawerButton extends AbstractButton {
    @FunctionalInterface
    interface Painter {
        /** @param on how far the control has moved towards its "on" state, 0 to 1 */
        void paint(GuiGraphicsExtractor ctx, DrawerButton button, float on);
    }

    private final Painter painter;
    private final Runnable action;
    private final @Nullable BooleanSupplier state;
    private float on;
    private long lastFrameNanos;
    private boolean narrateState = true;

    DrawerButton(int x, int y, int width, int height, Component message,
                 @Nullable BooleanSupplier state, Painter painter, Runnable action) {
        super(x, y, width, height, message);
        this.painter = painter;
        this.action = action;
        this.state = state;
        this.on = isOn() ? 1f : 0f;
    }

    /** For buttons whose state only changes their look, such as Save while there is nothing to save. */
    DrawerButton withoutStateNarration() {
        narrateState = false;
        return this;
    }

    boolean isOn() {
        return state != null && state.getAsBoolean();
    }

    @Override
    public void onPress(InputWithModifiers input) {
        action.run();
    }

    @Override
    protected void extractContents(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float delta) {
        long now = System.nanoTime();
        on = UiMotion.damp(on, isOn() ? 1f : 0f, 24f, UiMotion.deltaSeconds(lastFrameNanos, now));
        lastFrameNanos = now;
        painter.paint(ctx, this, on);
        if (isFocused() && Minecraft.getInstance().getLastInputType().isKeyboard()) {
            ctx.outline(getX(), getY(), getWidth(), getHeight(), HudTheme.ICE);
        }
    }

    @Override
    protected MutableComponent createNarrationMessage() {
        if (state == null || !narrateState) return super.createNarrationMessage();
        return wrapDefaultNarrationMessage(Component.empty().append(getMessage()).append(": ")
                .append(Component.translatable(isOn() ? "tt.state.on" : "tt.state.off")));
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        defaultButtonNarrationText(output);
    }
}
