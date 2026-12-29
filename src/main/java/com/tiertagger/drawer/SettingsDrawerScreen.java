package com.tiertagger.drawer;

import com.mojang.blaze3d.platform.InputConstants;
import com.tiertagger.TierTaggerClient;
import com.tiertagger.config.ConfigManager;
import com.tiertagger.config.PaletteCode;
import com.tiertagger.config.TierColorPreset;
import com.tiertagger.net.RankService;
import com.tiertagger.render.TierDisplayResolver;
import com.tiertagger.render.TierTextFormatter;
import com.tiertagger.ui.HudButton;
import com.tiertagger.ui.HudPaint;
import com.tiertagger.ui.HudTheme;
import com.tiertagger.ui.KitIcons;
import com.tiertagger.ui.UiMotion;
import com.tiertagger.util.GameProfileCompat;
import com.tiertagger.util.HexColor;
import com.tiertagger.wheel.KitWheelModel;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.IntSupplier;
import java.util.function.Supplier;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.util.FormattedCharSequence;
import org.jetbrains.annotations.Nullable;

/**
 * Settings docked to the right edge with the game still visible. Changes go to a config draft, so nametags,
 * tab list and chat follow them at once; only Save writes them to disk.
 */
public final class SettingsDrawerScreen extends Screen {
    private enum Section { KIT, LAYOUT, COLORS, UPDATES }

    private record Placed(AbstractWidget widget, int y) {}

    private record Label(Supplier<Component> text, int x, int y, IntSupplier color) {}

    private static final int DRAWER_WIDTH = 202;
    private static final int PAD = 10;
    private static final int HEADER_HEIGHT = 70;
    private static final int FOOTER_HEIGHT = 50;
    private static final int ROW = 18;
    private static final float OPEN_SECONDS = 0.16f;
    private static final float MESSAGE_SECONDS = 2.5f;
    private static final List<String> TIER_CODES = List.of(
            "HT1", "HT2", "HT3", "HT4", "HT5", "LT1", "LT2", "LT3", "LT4", "LT5");

    private final List<Placed> content = new ArrayList<>();
    private final List<Label> labels = new ArrayList<>();
    private final List<EditBox> fields = new ArrayList<>();
    private Section openSection;
    private String editedColor = "HT1";
    private String searchText = "";
    private EditBox searchBox;
    private EditBox hexBox;
    private ColorField colorField;
    private int contentHeight;
    private boolean confirmClose;
    private boolean rebuildQueued;
    private boolean revealSection;
    private boolean syncingHex;
    private float scroll;
    private float scrollTarget;
    private float openProgress;
    private long lastFrameNanos;
    private String message = "";
    private boolean messageIsError;
    private float messageSeconds;

    public SettingsDrawerScreen() {
        super(Component.translatable("tt.settings.title"));
    }

    // ---- layout ----

    @Override
    protected void init() {
        ConfigManager.beginDraft();
        content.clear();
        labels.clear();
        fields.clear();
        releaseColorField();
        hexBox = null;

        buildHeader();
        buildFooter();
        buildContent();
        clampScroll();
        placeContent();
    }

    @Override
    protected void setInitialFocus() {
        // Nothing is focused at first, so pressing the menu key again closes the drawer.
    }

    private int left() {
        return width - Math.min(DRAWER_WIDTH, width);
    }

    private int innerLeft() {
        return left() + PAD;
    }

    private int innerWidth() {
        return Math.min(DRAWER_WIDTH, width) - PAD * 2;
    }

    private int viewTop() {
        return HEADER_HEIGHT;
    }

    private int viewBottom() {
        return height - FOOTER_HEIGHT;
    }

    private void buildHeader() {
        addWidget(new HudButton(width - PAD - 16, 5, 20, 18, tr("tt.action.close"), null,
                (ctx, b, on) -> HudPaint.cross(ctx, b.getX() + 6, b.getY() + 5,
                        b.isHoveredOrFocused() ? HudTheme.ICE : HudTheme.MUTED), this::onClose));

        searchBox = field(innerLeft() + 5, 30, innerWidth() - 10, tr("tt.drawer.search"));
        searchBox.setHint(tr("tt.drawer.search").copy().withColor(HudTheme.OFF & 0xFFFFFF));
        searchBox.setMaxLength(32);
        searchBox.setValue(searchText);
        searchBox.setResponder(value -> searchText = value);
        addWidget(searchBox);
    }

    private void buildFooter() {
        int half = (innerWidth() - 6) / 2;
        int y = height - 25;
        if (confirmClose) {
            addWidget(new HudButton(innerLeft(), y, half, ROW, tr("tt.action.discard"), null,
                    HudPaint::secondary, this::discardAndClose));
            addWidget(new HudButton(innerLeft() + half + 6, y, half, ROW, tr("tt.action.save_close"), null,
                    HudPaint::primary, () -> {
                        confirmClose = false;
                        if (save()) closeNow();
                        else rebuildQueued = true;
                    }));
            return;
        }
        addWidget(new HudButton(innerLeft(), y, half, ROW, tr("tt.action.revert"),
                ConfigManager::isDraftChanged, this::paintUndo, this::revert).withoutStateNarration());
        addWidget(new HudButton(innerLeft() + half + 6, y, half, ROW, tr("tt.action.save"),
                ConfigManager::isDraftChanged, this::paintSave, () -> {
                    if (save()) say("tt.toast.saved", false);
                }).withoutStateNarration());
    }

    private void buildContent() {
        int y = 6;
        label("tt.general.visibility", innerLeft(), y, HudTheme.MUTED);
        y += 13;
        y = toggle(y, "tt.general.enabled", () -> !ConfigManager.isDisabled(),
                enabled -> ConfigManager.setDisabled(!enabled));
        y = toggle(y, "tt.general.world", ConfigManager::isShowWorldNametags, ConfigManager::setShowWorldNametags);
        y = toggle(y, "tt.general.tab", ConfigManager::isShowTabTiers, ConfigManager::setShowTabTiers);
        y = toggle(y, "tt.general.chat", ConfigManager::isShowChatTiers, ConfigManager::setShowChatTiers);
        y = toggle(y, "tt.general.self", ConfigManager::isShowSelf, ConfigManager::setShowSelf);
        y += 6;

        y = section(y, Section.KIT, "tt.drawer.kit", () -> kitLabel(selectedKit()));
        if (openSection == Section.KIT) y = buildKits(y);
        y = section(y, Section.LAYOUT, "tt.drawer.layout", () -> I18n.get(position() == ConfigManager.SlotPosition.RIGHT
                ? "tt.position.right" : "tt.position.left"));
        if (openSection == Section.LAYOUT) y = buildLayout(y);
        y = section(y, Section.COLORS, "tt.tab.colors", SettingsDrawerScreen::presetLabel);
        if (openSection == Section.COLORS) y = buildColors(y);
        y = section(y, Section.UPDATES, "tt.drawer.updates", SettingsDrawerScreen::syncLabel);
        if (openSection == Section.UPDATES) y = buildUpdates(y);
        contentHeight = y + 6;
    }

    private int buildKits(int y) {
        int cell = (innerWidth() - 4) / 2;
        for (int i = 0; i < KitWheelModel.KITS.size(); i++) {
            String kit = KitWheelModel.KITS.get(i);
            place(new HudButton(innerLeft() + (i % 2) * (cell + 4), 0, cell, 20, Component.literal(kitLabel(kit)),
                    () -> selectedKit().equals(kit), (ctx, b, on) -> {
                        paintChoice(ctx, b, on);
                        int ink = UiMotion.lerpColor(HudTheme.ICE, HudTheme.INK, on);
                        KitIcons.draw(ctx, kit, b.getX() + 4, b.getY() + 2, 16, ink);
                        ctx.text(font, b.getMessage(), b.getX() + 25, b.getY() + 6, ink, false);
                    }, () -> apply(() -> ConfigManager.setSelectedKit(kit))), y + (i / 2) * 22);
        }
        return y + 5 * 22 + 6;
    }

    private int buildLayout(int y) {
        label("tt.general.position", innerLeft(), y + 1, HudTheme.MUTED);
        y = segments(y + 12, List.of("tt.position.left", "tt.position.right"),
                () -> position() == ConfigManager.SlotPosition.RIGHT ? 1 : 0,
                i -> ConfigManager.setSlotAPosition(
                        i == 1 ? ConfigManager.SlotPosition.RIGHT : ConfigManager.SlotPosition.LEFT));
        label("tt.general.separator", innerLeft(), y + 1, HudTheme.MUTED);
        y = segments(y + 12, List.of("tt.separator.adaptive", "tt.separator.static", "tt.state.off"),
                () -> ConfigManager.getSeparatorMode().ordinal(),
                i -> ConfigManager.setSeparatorMode(ConfigManager.SeparatorMode.values()[i]));
        return toggle(y - 2, "tt.general.peak", ConfigManager::isShowPeakInNametag,
                ConfigManager::setShowPeakInNametag) + 6;
    }

    private int buildColors(int y) {
        TierColorPreset[] presets = TierColorPreset.values();
        int cell = (innerWidth() - 4 * (presets.length - 1)) / presets.length;
        for (int i = 0; i < presets.length; i++) {
            TierColorPreset preset = presets[i];
            place(new HudButton(innerLeft() + i * (cell + 4), 0, cell, 24, Component.literal(preset.label()),
                    () -> matches(preset), (ctx, b, on) -> paintPreset(ctx, b, on, preset), () -> {
                        apply(() -> {
                            Map<String, String> next = new LinkedHashMap<>(ConfigManager.get().tierColors);
                            next.putAll(preset.colors());
                            ConfigManager.setTierColors(next);
                        });
                        rebuildQueued = true;
                    }), y);
        }
        y += 30;

        int chip = (innerWidth() - 4 * 3) / 5;
        for (int i = 0; i < TIER_CODES.size(); i++) {
            String code = TIER_CODES.get(i);
            colorChip(innerLeft() + (i % 5) * (chip + 3), y + (i / 5) * 19, chip, code, Component.literal(code));
        }
        y += 2 * 19;
        int half = (innerWidth() - 3) / 2;
        colorChip(innerLeft(), y, half, "SEPARATOR_STATIC", tr("tt.colors.separator"));
        colorChip(innerLeft() + half + 3, y, half, "PEAK_INDICATOR", tr("tt.colors.peak"));
        y += 24;

        colorField = new ColorField(innerLeft(), 0, innerWidth(), 60, tr("tt.color_picker.title"),
                ConfigManager.colorFor(editedColor), rgb -> {
                    String hex = String.format(Locale.ROOT, "#%06X", rgb);
                    setEditedColor(hex);
                    syncingHex = true;
                    hexBox.setValue(hex);
                    syncingHex = false;
                });
        place(colorField, y);
        y += 66;

        hexBox = field(innerLeft() + 5, 0, 52, Component.literal(editedColor));
        hexBox.setMaxLength(8);
        hexBox.setValue(ConfigManager.get().tierColors.getOrDefault(editedColor, "#FFFFFF"));
        hexBox.setResponder(value -> {
            String hex = HexColor.normalize(value);
            if (syncingHex || hex == null) return;
            setEditedColor(hex);
            colorField.setColor(ConfigManager.colorFor(editedColor));
        });
        place(hexBox, y + 5);
        int resetX = innerLeft() + 68;
        place(new HudButton(resetX, 0, innerLeft() + innerWidth() - resetX, ROW, tr("tt.colors.reset_one"), null,
                HudPaint::secondary, () -> {
                    setEditedColor(PaletteCode.defaultFor(editedColor));
                    rebuildQueued = true;
                }), y);
        y += 22;

        int third = (innerWidth() - 8) / 3;
        place(new HudButton(innerLeft(), 0, third, ROW, tr("tt.colors.copy_code"), null,
                HudPaint::secondary, () -> {
                    minecraft.keyboardHandler.setClipboard(PaletteCode.encode(ConfigManager.get().tierColors));
                    say("tt.colors.copied", false);
                }), y);
        place(new HudButton(innerLeft() + third + 4, 0, third, ROW, tr("tt.colors.import_code"), null,
                HudPaint::secondary, this::importPalette), y);
        place(new HudButton(innerLeft() + (third + 4) * 2, 0, third, ROW, tr("tt.drawer.reset_all"), null,
                HudPaint::secondary, () -> {
                    apply(() -> {
                        Map<String, String> defaults = new LinkedHashMap<>();
                        PaletteCode.CANONICAL_KEYS.forEach(key -> defaults.put(key, PaletteCode.defaultFor(key)));
                        ConfigManager.setTierColors(defaults);
                    });
                    rebuildQueued = true;
                }), y);
        return y + ROW + 8;
    }

    private int buildUpdates(int y) {
        y = toggle(y, "tt.advanced.auto_update", ConfigManager::isAutoUpdateEnabled,
                ConfigManager::setAutoUpdateEnabled) + 4;
        labels.add(new Label(() -> syncFailed() ? tr("tt.advanced.sync_failed") : syncStatus(),
                innerLeft(), y, () -> syncFailed() ? HudTheme.DANGER : HudTheme.MUTED));
        labels.add(new Label(SettingsDrawerScreen::dataAge, innerLeft(), y + 11, () -> HudTheme.MUTED));
        y += 25;
        y = wideButton(y, "tt.advanced.refresh_now", this::refreshRanks);
        y = wideButton(y, "tt.advanced.reset", () -> {
            apply(ConfigManager::resetToDefaults);
            say("tt.drawer.reset_done", false);
            rebuildQueued = true;
        });
        return y + 4;
    }

    // ---- building blocks ----

    private void place(AbstractWidget widget, int y) {
        content.add(new Placed(widget, y));
        addWidget(widget);
    }

    private void label(String key, int x, int y, int color) {
        Component text = tr(key);
        labels.add(new Label(() -> text, x, y, () -> color));
    }

    private EditBox field(int x, int y, int width, Component name) {
        EditBox box = new EditBox(font, x, y, width, 9, name);
        box.setBordered(false);
        box.setTextColor(HudTheme.ICE);
        box.setTextShadow(false);
        fields.add(box);
        return box;
    }

    private int toggle(int y, String key, BooleanSupplier state, Consumer<Boolean> setter) {
        HudButton row = new HudButton(innerLeft() - 4, 0, innerWidth() + 8, ROW, tr(key), state,
                (ctx, b, on) -> {
                    if (b.isHovered()) ctx.fill(b.getX(), b.getY(), b.getRight(), b.getBottom(), HudTheme.HOVER);
                    ctx.text(font, b.getMessage(), b.getX() + 4, b.getY() + 5, HudTheme.ICE, false);
                    int x = b.getRight() - 26;
                    int top = b.getY() + 4;
                    ctx.fill(x, top, x + 22, top + 10, UiMotion.lerpColor(HudTheme.LINE, HudTheme.CRIMSON, on));
                    int knob = x + 1 + Math.round(on * 12);
                    ctx.fill(knob, top + 1, knob + 8, top + 9, UiMotion.lerpColor(HudTheme.OFF, HudTheme.ICE, on));
                }, () -> apply(() -> setter.accept(!state.getAsBoolean())));
        row.setTooltip(Tooltip.create(tr(key + ".help")));
        row.setTooltipDelay(Duration.ofMillis(600));
        place(row, y);
        return y + ROW;
    }

    private int section(int y, Section section, String key, Supplier<String> value) {
        if (revealSection && openSection == section) {
            scrollTarget = y;
            revealSection = false;
        }
        place(new HudButton(left(), 0, innerWidth() + PAD * 2, 22, tr(key), () -> openSection == section,
                (ctx, b, on) -> {
                    ctx.fill(b.getX(), b.getY(), b.getRight(), b.getY() + 1, HudTheme.LINE);
                    if (b.isHovered()) ctx.fill(b.getX(), b.getY() + 1, b.getRight(), b.getBottom(), HudTheme.HOVER);
                    ctx.text(font, b.getMessage(), innerLeft(), b.getY() + 8, HudTheme.ICE, false);
                    String text = value.get();
                    ctx.text(font, text, b.getRight() - PAD - 12 - font.width(text), b.getY() + 8, HudTheme.MUTED, false);
                    drawChevron(ctx, b.getRight() - PAD - 7, b.getY() + 9, b.isOn());
                }, () -> {
                    openSection = openSection == section ? null : section;
                    revealSection = openSection != null;
                    rebuildQueued = true;
                }), y);
        return y + 24;
    }

    private int segments(int y, List<String> keys, Supplier<Integer> selected, Consumer<Integer> onSelect) {
        int textWidth = keys.stream().mapToInt(key -> font.width(I18n.get(key))).sum();
        int gaps = 2 * (keys.size() - 1);
        int slack = innerWidth() - gaps - textWidth;
        int x = innerLeft();
        for (int i = 0; i < keys.size(); i++) {
            int index = i;
            int w = i == keys.size() - 1
                    ? innerLeft() + innerWidth() - x
                    : font.width(I18n.get(keys.get(i))) + slack / keys.size();
            place(new HudButton(x, 0, w, ROW, tr(keys.get(i)), () -> selected.get() == index,
                    (ctx, b, on) -> {
                        paintChoice(ctx, b, on);
                        HudPaint.label(ctx, b, UiMotion.lerpColor(HudTheme.ICE, HudTheme.INK, on));
                    }, () -> apply(() -> onSelect.accept(index))), y);
            x += w + 2;
        }
        return y + ROW + 6;
    }

    private int wideButton(int y, String key, Runnable action) {
        place(new HudButton(innerLeft(), 0, innerWidth(), ROW, tr(key), null, HudPaint::secondary, action), y);
        return y + ROW + 4;
    }

    private void colorChip(int x, int y, int w, String code, Component name) {
        place(new HudButton(x, 0, w, 16, name, () -> editedColor.equals(code), (ctx, b, on) -> {
            int rgb = ConfigManager.colorFor(code);
            ctx.fill(b.getX() + 1, b.getY() + 1, b.getRight() - 1, b.getBottom() - 1, 0xFF000000 | rgb);
            if (b.isOn() || b.isHovered()) {
                ctx.outline(b.getX(), b.getY(), b.getWidth(), b.getHeight(), b.isOn() ? HudTheme.ICE : HudTheme.OFF);
            }
            HudPaint.label(ctx, b, HexColor.inkOn(rgb));
        }, () -> {
            editedColor = code;
            rebuildQueued = true;
        }), y);
    }

    // ---- painting ----

    @Override
    public void extractBackground(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float delta) {
        // No dimming or blur: the world behind the drawer is the live preview.
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float delta) {
        if (rebuildQueued) {
            rebuildQueued = false;
            rebuildKeepingFocus();
        }
        long now = System.nanoTime();
        float dt = UiMotion.deltaSeconds(lastFrameNanos, now);
        lastFrameNanos = now;
        openProgress = Math.min(1f, openProgress + dt / OPEN_SECONDS);
        messageSeconds = Math.max(0f, messageSeconds - dt);
        scroll = Math.abs(scrollTarget - scroll) < 0.5f ? scrollTarget : UiMotion.damp(scroll, scrollTarget, 20f, dt);
        placeContent();

        var pose = ctx.pose();
        pose.pushMatrix();
        pose.translate(Math.round((1f - UiMotion.easeOutCubic(openProgress)) * 40f), 0f);
        ctx.fill(left(), 0, width + 40, height, HudTheme.PANEL);
        ctx.fill(left() - 1, 0, left(), height, HudTheme.LINE);

        ctx.enableScissor(left(), viewTop(), width, viewBottom());
        for (Label label : labels) {
            ctx.text(font, label.text().get(), label.x(), screenY(label.y()), label.color().getAsInt(), false);
        }
        for (Placed placed : content) {
            AbstractWidget widget = placed.widget();
            if (widget.getBottom() + 5 < viewTop() || widget.getY() - 5 > viewBottom()) continue;
            if (widget instanceof EditBox box) paintField(ctx, box);
            widget.extractRenderState(ctx, mouseX, mouseY, delta);
        }
        ctx.disableScissor();
        paintScrollbar(ctx);

        ctx.text(font, "Suomi Tier Tagger", innerLeft(), 10, HudTheme.ICE, false);
        paintField(ctx, searchBox);
        paintPreview(ctx);
        paintFooter(ctx);
        for (GuiEventListener child : children()) {
            if (child instanceof AbstractWidget widget && !isContent(widget)) {
                widget.extractRenderState(ctx, mouseX, mouseY, delta);
            }
        }
        pose.popMatrix();
    }

    /** The player's own nametag as others see it, so changes show even in first person. */
    private void paintPreview(GuiGraphicsExtractor ctx) {
        String name = minecraft.player == null ? "Steve" : GameProfileCompat.getName(minecraft.player.getGameProfile());
        MutableComponent tag = Component.literal(name);
        boolean sample = false;
        if (!ConfigManager.isDisabled() && ConfigManager.isShowWorldNametags()) {
            RankService ranks = RankService.getInstance();
            TierDisplayResolver.TierDisplay display = TierDisplayResolver.resolve(ConfigManager.get().selectedKit,
                    ranks.getAllKitTiersForName(name), ranks.getAllRetiredKitTiersForName(name),
                    ranks.getPeakKitTiersForName(name), ConfigManager.isShowPeakInNametag());
            sample = display == null;
            if (sample) {
                String kit = selectedKit();
                display = new TierDisplayResolver.TierDisplay(KitWheelModel.ALL.equals(kit) ? "Sword" : kit, "HT3");
            }
            MutableComponent tier = TierTextFormatter.formatNametag(display, position(),
                    ConfigManager.getSeparatorMode(), ConfigManager::colorFor);
            tag = position() == ConfigManager.SlotPosition.RIGHT
                    ? Component.empty().append(tag).append(tier)
                    : Component.empty().append(tier).append(tag);
        }
        int w = font.width(tag);
        int x = left() + (innerWidth() + PAD * 2 - w) / 2;
        ctx.fill(x - 4, 48, x + w + 4, 63, 0x60000000);
        ctx.text(font, tag, x, 52, 0xFFFFFFFF, false);
        String note = I18n.get("tt.preview.sample_badge");
        int noteX = width - PAD - font.width(note);
        if (sample && noteX > x + w + 6) ctx.text(font, note, noteX, 52, HudTheme.OFF, false);
        ctx.fill(left(), viewTop() - 1, width, viewTop(), HudTheme.LINE);
    }

    private void paintFooter(GuiGraphicsExtractor ctx) {
        int top = viewBottom();
        ctx.fill(left(), top, width, top + 1, HudTheme.LINE);
        Component text;
        int color = HudTheme.MUTED;
        if (confirmClose) {
            text = tr("tt.confirm_close.prompt");
            color = HudTheme.WARNING;
        } else if (messageSeconds > 0f) {
            text = tr(message);
            color = messageIsError ? HudTheme.DANGER : HudTheme.ON;
        } else {
            boolean changed = ConfigManager.isDraftChanged();
            text = tr(changed ? "tt.state.unsaved" : "tt.state.saved");
            if (changed) color = HudTheme.WARNING;
        }
        List<FormattedCharSequence> lines = font.split(text, innerWidth());
        int y = top + (lines.size() > 1 ? 3 : 9);
        for (int i = 0; i < Math.min(2, lines.size()); i++) {
            ctx.text(font, lines.get(i), innerLeft(), y + i * 10, color, false);
        }
    }

    private void paintField(GuiGraphicsExtractor ctx, EditBox box) {
        int x = box.getX() - 5;
        int y = box.getY() - 5;
        boolean invalid = box == hexBox && HexColor.normalize(box.getValue()) == null;
        HudPaint.field(ctx, x, y, box.getWidth() + 10, ROW, box.isFocused(), invalid);
    }

    private void paintScrollbar(GuiGraphicsExtractor ctx) {
        int view = viewBottom() - viewTop();
        if (contentHeight <= view) return;
        int thumb = Math.max(16, view * view / contentHeight);
        int y = viewTop() + Math.round(scroll / (contentHeight - view) * (view - thumb));
        ctx.fill(width - 3, y, width - 1, y + thumb, HudTheme.LINE_STRONG);
    }

    /** Undo and Save stay quiet until there is something to undo or save. */
    private void paintUndo(GuiGraphicsExtractor ctx, HudButton b, float on) {
        ctx.fill(b.getX(), b.getY(), b.getRight(), b.getBottom(), b.isHovered() ? HudTheme.LINE_STRONG : HudTheme.LINE);
        HudPaint.label(ctx, b, UiMotion.lerpColor(HudTheme.OFF, HudTheme.ICE, on));
    }

    private void paintSave(GuiGraphicsExtractor ctx, HudButton b, float on) {
        int ready = b.isHovered() ? HudTheme.CRIMSON_HOVER : HudTheme.CRIMSON;
        ctx.fill(b.getX(), b.getY(), b.getRight(), b.getBottom(), UiMotion.lerpColor(HudTheme.LINE, ready, on));
        HudPaint.label(ctx, b, UiMotion.lerpColor(HudTheme.OFF, HudTheme.ICE, on));
    }

    private static void paintChoice(GuiGraphicsExtractor ctx, HudButton b, float on) {
        int idle = b.isHovered() ? HudTheme.LINE_STRONG : HudTheme.FIELD;
        ctx.fill(b.getX(), b.getY(), b.getRight(), b.getBottom(), UiMotion.lerpColor(idle, HudTheme.ICE, on));
    }

    private void paintPreset(GuiGraphicsExtractor ctx, HudButton b, float on, TierColorPreset preset) {
        paintChoice(ctx, b, on);
        int ink = UiMotion.lerpColor(HudTheme.ICE, HudTheme.INK, on);
        ctx.text(font, b.getMessage(), b.getX() + (b.getWidth() - font.width(b.getMessage())) / 2, b.getY() + 4, ink, false);
        int swatch = (b.getWidth() - 8) / 5;
        int x = b.getX() + (b.getWidth() - swatch * 5) / 2;
        for (int tier = 1; tier <= 5; tier++) {
            int rgb = Integer.parseInt(preset.colors().get("HT" + tier).substring(1), 16);
            ctx.fill(x, b.getY() + 15, x + swatch, b.getY() + 20, 0xFF000000 | rgb);
            x += swatch;
        }
    }

    private static void drawChevron(GuiGraphicsExtractor ctx, int x, int y, boolean open) {
        for (int i = 0; i < 4; i++) {
            if (open) {
                ctx.fill(x + i, y + 1 + i, x + 7 - i, y + 2 + i, HudTheme.MUTED);
            } else {
                ctx.fill(x + 2 + i, y - 1 + i, x + 3 + i, y + 6 - i, HudTheme.MUTED);
            }
        }
    }

    // ---- input ----

    @Override
    public boolean keyPressed(KeyEvent event) {
        boolean typing = getFocused() instanceof EditBox;
        if (event.isEscape() && confirmClose) {
            confirmClose = false;
            rebuildQueued = true;
            return true;
        }
        if (!typing && TierTaggerClient.isMenuKey(event)) {
            onClose();
            return true;
        }
        if (getFocused() == searchBox && (event.key() == InputConstants.KEY_RETURN
                || event.key() == InputConstants.KEY_NUMPADENTER)) {
            search();
            return true;
        }
        GuiEventListener before = getFocused();
        boolean handled = super.keyPressed(event);
        if (getFocused() != before) scrollToFocused();
        return handled;
    }

    /** Rows scrolled out of view must not be clickable through the header or footer. */
    @Override
    public Optional<GuiEventListener> getChildAt(double x, double y) {
        return super.getChildAt(x, y)
                .filter(child -> y >= viewTop() && y < viewBottom()
                        || !(child instanceof AbstractWidget widget) || !isContent(widget));
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
        if (super.mouseClicked(event, doubled)) return true;
        for (EditBox box : fields) {
            // The visible frame is larger than the text area the widget reacts to.
            boolean inFrame = event.x() >= box.getX() - 5 && event.x() < box.getRight() + 5
                    && event.y() >= box.getY() - 5 && event.y() < box.getY() + ROW - 5;
            boolean reachable = !isContent(box) || event.y() >= viewTop() && event.y() < viewBottom();
            if (inFrame && reachable) {
                setFocused(box);
                return true;
            }
        }
        setFocused(null);
        return false;
    }

    @Override
    public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        if (x < left()) return false;
        scrollTarget -= (float) vertical * 24f;
        clampScroll();
        return true;
    }

    private void scrollToFocused() {
        for (Placed placed : content) {
            if (placed.widget() != getFocused()) continue;
            int view = viewBottom() - viewTop();
            if (placed.y() - 8 < scrollTarget) scrollTarget = placed.y() - 8;
            int bottom = placed.y() + placed.widget().getHeight() + 8;
            if (bottom > scrollTarget + view) scrollTarget = bottom - view;
            clampScroll();
        }
    }

    private void clampScroll() {
        float max = Math.max(0, contentHeight - (viewBottom() - viewTop()));
        scrollTarget = Math.clamp(scrollTarget, 0f, max);
        scroll = Math.clamp(scroll, 0f, max);
    }

    private int screenY(int contentY) {
        return viewTop() + contentY - Math.round(scroll);
    }

    private void placeContent() {
        for (Placed placed : content) placed.widget().setY(screenY(placed.y()));
    }

    private boolean isContent(AbstractWidget widget) {
        for (Placed placed : content) {
            if (placed.widget() == widget) return true;
        }
        return false;
    }

    private void rebuildKeepingFocus() {
        String focused = getFocused() instanceof AbstractWidget widget ? widget.getMessage().getString() : null;
        rebuildWidgets();
        if (focused == null) return;
        for (GuiEventListener child : children()) {
            if (child instanceof HudButton button && button.getMessage().getString().equals(focused)) {
                setFocused(button);
                return;
            }
        }
    }

    // ---- actions ----

    /** Runs one or more config changes and lets everything that shows tiers pick them up. */
    private static void apply(Runnable change) {
        change.run();
        TierTaggerClient.clearNametagCache();
    }

    private void setEditedColor(String hex) {
        apply(() -> ConfigManager.setTierColor(editedColor, hex));
    }

    private void importPalette() {
        Optional<Map<String, String>> palette = PaletteCode.decode(minecraft.keyboardHandler.getClipboard());
        if (palette.isEmpty()) {
            say("tt.colors.import_invalid", true);
            return;
        }
        apply(() -> ConfigManager.setTierColors(palette.get()));
        say("tt.colors.imported", false);
        rebuildQueued = true;
    }

    private boolean save() {
        if (!ConfigManager.commitDraft()) {
            say("tt.toast.save_failed", true);
            return false;
        }
        ConfigManager.beginDraft();
        return true;
    }

    private void refreshRanks() {
        say("tt.toast.refreshing", false);
        RankService.getInstance().refreshNow().thenAccept(success -> minecraft.execute(() ->
                say(success ? "tt.toast.refreshed" : "tt.toast.refresh_failed", !success)));
    }

    private void revert() {
        apply(() -> {
            ConfigManager.discardDraft();
            ConfigManager.beginDraft();
        });
        say("tt.toast.reverted", false);
        rebuildQueued = true;
    }

    private void search() {
        String name = searchBox.getValue().trim();
        if (name.isEmpty()) return;
        TierTaggerClient.displayPlayerTiers(name, this);
    }

    private void say(String key, boolean error) {
        message = key;
        messageIsError = error;
        messageSeconds = MESSAGE_SECONDS;
    }

    @Override
    public void onClose() {
        if (ConfigManager.isDraftChanged() && !confirmClose) {
            confirmClose = true;
            rebuildQueued = true;
            return;
        }
        if (confirmClose) {
            confirmClose = false;
            rebuildQueued = true;
            return;
        }
        closeNow();
    }

    private void discardAndClose() {
        apply(ConfigManager::discardDraft);
        closeNow();
    }

    private void closeNow() {
        apply(ConfigManager::discardDraft);
        minecraft.gui.setScreen(null);
    }

    @Override
    public void removed() {
        // The draft survives here because a player lookup returns to this screen. If anything else took over,
        // TierTaggerClient drops the draft on the next tick.
        releaseColorField();
    }

    private void releaseColorField() {
        if (colorField != null) colorField.release();
        colorField = null;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    // ---- values ----

    private static String selectedKit() {
        return TierDisplayResolver.canonicalSelectedKit(ConfigManager.get().selectedKit);
    }

    private static ConfigManager.SlotPosition position() {
        ConfigManager.SlotPosition position = ConfigManager.getSlotAPosition();
        return position == ConfigManager.SlotPosition.OFF ? ConfigManager.SlotPosition.LEFT : position;
    }

    private static String kitLabel(String kit) {
        return KitWheelModel.ALL.equals(kit) ? I18n.get("tt.kit.all") : kit;
    }

    private static boolean matches(TierColorPreset preset) {
        Map<String, String> colors = ConfigManager.get().tierColors;
        return preset.colors().entrySet().stream()
                .allMatch(entry -> entry.getValue().equalsIgnoreCase(colors.get(entry.getKey())));
    }

    private static String presetLabel() {
        for (TierColorPreset preset : TierColorPreset.values()) {
            if (matches(preset)) return preset.label();
        }
        return I18n.get("tt.drawer.custom_colors");
    }

    private static boolean syncFailed() {
        RankService.SyncStatus status = RankService.getInstance().getSyncStatus();
        return !status.refreshInProgress() && !status.failedEndpoints().isEmpty();
    }

    private static String syncLabel() {
        return syncFailed() ? I18n.get("tt.drawer.sync_error") : "";
    }

    private static Component syncStatus() {
        RankService.SyncStatus status = RankService.getInstance().getSyncStatus();
        return status.refreshInProgress() ? tr("tt.advanced.sync_active")
                : Component.translatable("tt.advanced.sync_summary", status.loadedPlayerCount());
    }

    private static Component dataAge() {
        long age = RankService.getInstance().getSyncStatus().dataAgeMillis();
        return age < 0 ? tr("tt.advanced.sync_never")
                : Component.translatable("tt.advanced.sync_age", TierTaggerClient.formatDuration(age));
    }

    private static Component tr(String key) {
        return Component.translatable(key);
    }
}
