package com.tiertagger.config;

import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.screen.Screen;

public class AdvancedConfigScreen extends AdvancedConfigScreenBase {
    public AdvancedConfigScreen(Screen parent) {
        super(parent);
    }

    @Override
    public boolean mouseDragged(Click click, double deltaX, double deltaY) {
        if (handleScrollbarDragged(click.y())) {
            return true;
        }
        return super.mouseDragged(click, deltaX, deltaY);
    }

    @Override
    public boolean mouseReleased(Click click) {
        finishScrollbarDrag();
        return super.mouseReleased(click);
    }
}
