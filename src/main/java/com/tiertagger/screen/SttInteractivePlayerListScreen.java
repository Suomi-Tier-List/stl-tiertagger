package com.tiertagger.screen;

import com.tiertagger.util.GameProfileCompat;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.input.KeyInput;
import net.minecraft.client.network.PlayerListEntry;
import net.minecraft.text.Text;
import net.minecraft.world.GameMode;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Non-pausing replacement for vanilla tab overlay. Vanilla PlayerListHud only draws text and has
 * no mouse input path, so this screen provides real hit targets while Tab is held.
 */
public final class SttInteractivePlayerListScreen extends Screen {
    private static final int MAX_ENTRIES = 80;
    private static final int MAX_ROWS = 20;
    private static final int ROW_HEIGHT = 12;
    private static final int COLUMN_GAP = 5;
    private static final int MAX_COLUMN_WIDTH = 240;

    private List<PlayerListEntry> entries = List.of();

    public SttInteractivePlayerListScreen() {
        super(Text.literal("Suomi Tier Tagger - pelaajat"));
    }

    @Override
    protected void init() {
        refreshEntries();
    }

    private void refreshEntries() {
        if (client == null || client.getNetworkHandler() == null) {
            entries = List.of();
            return;
        }

        List<PlayerListEntry> sorted = new ArrayList<>(client.getNetworkHandler().getListedPlayerListEntries());
        sorted.sort(Comparator
                .comparing((PlayerListEntry entry) -> entry.getGameMode() == GameMode.SPECTATOR)
                .thenComparing(entry -> entry.getScoreboardTeam() == null
                        ? "" : entry.getScoreboardTeam().getName(), String.CASE_INSENSITIVE_ORDER)
                .thenComparing(entry -> {
                    String name = GameProfileCompat.getName(entry.getProfile());
                    return name == null ? "" : name.toLowerCase(Locale.ROOT);
                }));
        entries = List.copyOf(sorted.subList(0, Math.min(MAX_ENTRIES, sorted.size())));
    }

    @Override
    public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) {
        // Custom translucent overlay keeps world visible and avoids vanilla blur.
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        context.fill(0, 0, width, height, 0x66000000);
        context.drawCenteredTextWithShadow(textRenderer,
                Text.literal("Pelaajat — klikkaa nimeä tai tieriä"), width / 2, 7, 0xFFFFFFFF);

        Grid grid = grid();
        for (int i = 0; i < entries.size(); i++) {
            PlayerListEntry entry = entries.get(i);
            Bounds bounds = boundsFor(i, grid);
            boolean hovered = inside(mouseX, mouseY, bounds);
            int background = hovered ? 0xAA355A75 : (i % 2 == 0 ? 0x88000000 : 0x88404040);
            context.fill(bounds.x, bounds.y, bounds.x + bounds.width, bounds.y + ROW_HEIGHT - 1, background);

            Text text = client.inGameHud.getPlayerListHud().getPlayerName(entry);
            context.enableScissor(bounds.x + 2, bounds.y, bounds.x + bounds.width - 2, bounds.y + ROW_HEIGHT);
            context.drawTextWithShadow(textRenderer, text, bounds.x + 3, bounds.y + 2, 0xFFFFFFFF);
            context.disableScissor();
        }

        if (entries.isEmpty()) {
            context.drawCenteredTextWithShadow(textRenderer, Text.literal("Ei pelaajia"),
                    width / 2, height / 2, 0xFFAAAAAA);
        }
        super.render(context, mouseX, mouseY, delta);
    }

    @Override
    public boolean mouseClicked(Click click, boolean doubled) {
        if (click.button() == 0) {
            Grid grid = grid();
            for (int i = 0; i < entries.size(); i++) {
                if (inside(click.x(), click.y(), boundsFor(i, grid))) {
                    openProfile(entries.get(i));
                    return true;
                }
            }
        }
        return super.mouseClicked(click, doubled);
    }

    @Override
    public boolean keyReleased(KeyInput input) {
        if (client != null && client.options.playerListKey.matchesKey(input)) {
            close();
            return true;
        }
        return super.keyReleased(input);
    }

    private void openProfile(PlayerListEntry entry) {
        if (client == null) return;
        String name = GameProfileCompat.getName(entry.getProfile());
        SttPlayerLookupScreen.ResultData result = SttPlayerLookupScreen.buildResult(client, name);
        client.setScreen(new SttPlayerLookupScreen(result));
    }

    private Grid grid() {
        int count = Math.max(1, entries.size());
        int columns = Math.max(1, (count + MAX_ROWS - 1) / MAX_ROWS);
        int rows = Math.max(1, (count + columns - 1) / columns);
        int availableWidth = Math.max(100, width - 20 - COLUMN_GAP * (columns - 1));
        int columnWidth = Math.max(80, Math.min(MAX_COLUMN_WIDTH, availableWidth / columns));
        int totalWidth = columnWidth * columns + COLUMN_GAP * (columns - 1);
        int startX = (width - totalWidth) / 2;
        int startY = Math.max(24, (height - rows * ROW_HEIGHT) / 2);
        return new Grid(columns, rows, columnWidth, startX, startY);
    }

    private Bounds boundsFor(int index, Grid grid) {
        int column = index / grid.rows;
        int row = index % grid.rows;
        return new Bounds(
                grid.startX + column * (grid.columnWidth + COLUMN_GAP),
                grid.startY + row * ROW_HEIGHT,
                grid.columnWidth
        );
    }

    private static boolean inside(double x, double y, Bounds bounds) {
        return x >= bounds.x && x < bounds.x + bounds.width
                && y >= bounds.y && y < bounds.y + ROW_HEIGHT;
    }

    @Override
    public boolean shouldPause() {
        return false;
    }

    @Override
    public void close() {
        if (client != null) client.setScreen(null);
    }

    private record Grid(int columns, int rows, int columnWidth, int startX, int startY) {}
    private record Bounds(int x, int y, int width) {}
}
