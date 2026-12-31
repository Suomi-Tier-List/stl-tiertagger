package com.tiertagger.ui;

import java.util.function.BooleanSupplier;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.narration.NarrationMessageBuilder;
import net.minecraft.client.gui.widget.PressableWidget;
import net.minecraft.client.input.AbstractInput;
import net.minecraft.text.MutableText;
import net.minecraft.text.Text;
import org.jetbrains.annotations.Nullable;

/** Clickable control for every screen of the mod. The look comes from a painter; focus, sound and narration come from vanilla. */
public final class HudButton extends PressableWidget {
    @FunctionalInterface
    public interface Painter {
        /** @param on how far the control has moved towards its "on" state, 0 to 1 */
        void paint(DrawContext ctx, HudButton button, float on);
    }

    private final Painter painter;
    private final Runnable action;
    private final @Nullable BooleanSupplier state;
    private float on;
    private long lastFrameNanos;
    private boolean narrateState = true;

    public HudButton(int x, int y, int width, int height, Text message,
                     @Nullable BooleanSupplier state, Painter painter, Runnable action) {
        super(x, y, width, height, message);
        this.painter = painter;
        this.action = action;
        this.state = state;
        this.on = isOn() ? 1f : 0f;
    }

    /** For buttons whose state only changes their look, such as Save while there is nothing to save. */
    public HudButton withoutStateNarration() {
        narrateState = false;
        return this;
    }

    public boolean isOn() {
        return state != null && state.getAsBoolean();
    }

    @Override
    public void onPress(AbstractInput input) {
        action.run();
    }

    @Override
    protected void drawIcon(DrawContext ctx, int mouseX, int mouseY, float delta) {
        long now = System.nanoTime();
        on = UiMotion.damp(on, isOn() ? 1f : 0f, 24f, UiMotion.deltaSeconds(lastFrameNanos, now));
        lastFrameNanos = now;
        painter.paint(ctx, this, on);
        if (isFocused() && MinecraftClient.getInstance().getNavigationType().isKeyboard()) {
            ctx.drawStrokedRectangle(getX(), getY(), getWidth(), getHeight(), HudTheme.ICE);
        }
    }

    @Override
    protected MutableText getNarrationMessage() {
        if (state == null || !narrateState) return super.getNarrationMessage();
        return getNarrationMessage(Text.empty().append(getMessage()).append(": ")
                .append(Text.translatable(isOn() ? "tt.state.on" : "tt.state.off")));
    }

    @Override
    protected void appendClickableNarrations(NarrationMessageBuilder output) {
        appendDefaultNarrations(output);
    }
}
