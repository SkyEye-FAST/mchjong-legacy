package top.skyeyefast.mchjong.legacy;

import static net.minecraft.client.resources.I18n.format;
import static top.skyeyefast.mchjong.legacy.MahjongUi.*;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.renderer.GlStateManager;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;
import top.skyeyefast.mchjong.engine.RiichiPreset;
import top.skyeyefast.mchjong.engine.SpectatorHandVisibility;

/** The table can also show its live world policy without closing the server container. */
final class PersonalSettings extends ReplayPage implements SettingsHost {
    private record Hit(int x, int y, int w, int h, Runnable click) {
        boolean contains(int mx, int my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    }

    private final GuiScreen parent;
    private final TableScreen table;
    private final TableSettings settings;
    private final TableAudio audio;
    private final AudioPanel sound = new AudioPanel(this);
    private final List<Hit> targets = new ArrayList<>();
    private int tab, mouseX, mouseY, left, span, dragging;
    private int worldPage = -1, page, content, rows, pages;
    private String tooltip;
    private String worldChoice;

    PersonalSettings(GuiScreen parent) {
        this.parent = parent;
        table = parent instanceof TableScreen screen ? screen : null;
        settings = table == null ? new TableSettings() : table.renderer.controller.settings;
        audio = table == null ? new TableAudio() : table.audio;
    }

    @Override public boolean doesGuiPauseGame() { return table == null; }
    @Override public TableSettings settings() { return settings; }
    @Override public TableAudio audio() { return audio; }
    @Override public void clearTargets() { targets.clear(); }

    @Override public boolean target(int x, int y, int w, int h, Runnable click) {
        var hit = new Hit(x, y, w, h, click);
        targets.add(hit);
        return hit.contains(mouseX, mouseY);
    }

    private void button(int x, int y, int w, String text, Style style, Runnable click) {
        boolean hover = target(x, style == Style.SELECTED ? y - 2 : y, w, 20, click);
        MahjongUi.button(x, y, w, 20, text, style, hover);
    }

    @Override public void initGui() {
        releaseSliders();
        clearTargets();
    }

    @Override public void updateScreen() {
        if (table == null) audio.tick();
    }

    @Override public void onGuiClosed() {
        releaseSliders();
        settings.save();
        if (table == null) audio.close();
        else table.renderer.invalidate();
    }

    private void close() {
        releaseSliders();
        clearTargets();
        if (worldChoice != null) { worldChoice = null; return; }
        if (worldPage >= 0) { worldPage = -1; return; }
        if (table == null) mc.displayGuiScreen(parent);
        else show(null);
    }

    @Override public void drawScreen(int mx, int my, float partialTicks) {
        if (mc.world == null) drawDefaultBackground();
        mouseX = mx;
        mouseY = my;
        clearTargets();
        tooltip = null;
        var view = table == null ? null : table.currentView();
        if (view == null) worldPage = -1;
        if (view == null || worldPage < 0 || !view.canEditWorld()) worldChoice = null;
        int total = worldChoice != null ? 5 : worldPage >= 0 ? 12 : switch (tab) {
            case 0 -> TableSettings.Information.values().length;
            case 1 -> 8;
            case 2 -> 5;
            default -> 6;
        };
        // Same scaled-pixel grid as SettingsLayout in the main mod.
        int inner = Math.min(464, width - 40);
        int height = Math.min(Math.min(300, this.height - 16), 94 + Math.max(5, total) * 22);
        int x = (width - inner) / 2, y = (this.height - height) / 2;
        int rail = Math.min(104, Math.max(76, inner / 4));
        left = x + rail + 8;
        span = inner - rail - 8;
        content = y + 36;
        int footer = y + height - 32, paging = footer - 26;
        rows = Math.max(1, (paging - content) / 22);
        pages = (total + rows - 1) / rows;
        if (worldChoice == null) setPage(currentPage());
        panel(x - 12, y, inner + 24, height);
        String title = worldChoice != null ? "settings.mchjong." + worldChoice + ".label"
            : worldPage >= 0 ? "settings.mchjong.scope.world" : "settings.mchjong.title";
        String heading = format(title);
        boolean large = fontRenderer.getStringWidth(heading) * 2 <= inner;
        GlStateManager.pushMatrix();
        GlStateManager.translate(x, y + (large ? 10 : 13), 0);
        if (large) GlStateManager.scale(2, 2, 1);
        fontRenderer.drawStringWithShadow(fontRenderer.trimStringToWidth(heading, large ? inner / 2 : inner), 0, 0, IVORY);
        GlStateManager.popMatrix();
        for (int i = 0; i < 4; i++) {
            int current = i;
            int top = content + i * 22;
            boolean selected = i == tab && worldPage < 0;
            Style style = selected ? Style.SELECTED : Style.DOWN;
            boolean hover = target(x + 4, selected ? top - 2 : top, rail - 4, 20, () -> {
                releaseSliders();
                worldPage = -1;
                worldChoice = null;
                tab = current;
                page = 0;
            });
            MahjongUi.button(x + 4, top, rail - 4, 20, "", style, hover);
            caption(format("settings.mchjong.tab." + i), x + 12, faceCenter(top, 20, style), rail - 20, style.caption);
        }
        // Legacy opens these directly, without the intermediate scope screen.
        int step = Math.min(20, (footer + 20 - content - 88) / 3);
        int bottom = footer + 20;
        if (table == null) link(x + 4, bottom - step * 3, rail - 4, step, "replay.mchjong.title",
            () -> show(new ReplayListScreen(this)));
        else link(x + 4, bottom - step * 3, rail - 4, step, "settings.mchjong.scope.world",
            () -> { releaseSliders(); worldPage = 0; worldChoice = null; });
        link(x + 4, bottom - step * 2, rail - 4, step, "legacy.mchjong.guide.name",
            () -> show(new ManualPage(() -> show(this))));
        link(x + 4, bottom - step, rail - 4, step, "settings.mchjong.personal_presets",
            () -> show(new PresetsPage(this)));

        if (view != null && worldChoice != null) worldOptions(content, view.worldPolicy());
        else if (view != null && worldPage >= 0) world(view);
        else switch (tab) {
            case 0 -> information();
            case 1 -> controls();
            case 2 -> camera();
            case 3 -> sound.draw(left, span, mx);
        }
        if (pages > 1 && worldChoice == null) {
            int current = currentPage();
            arrow(left, paging, "<", current > 0, 1);
            centered((current + 1) + " / " + pages, left + span / 2, paging + 6, span - 64, MUTED);
            arrow(left + span - 30, paging, ">", current + 1 < pages, -1);
        }
        int column = (span - 6) / 2;
        if (worldPage < 0 || view == null) button(left, footer, column, format("settings.mchjong.reset_category"), Style.TILE, this::reset);
        else if (!view.canEditWorld()) centered(format("settings.mchjong.world_locked"), left + column / 2,
            footer + 6, column, MUTED);
        button(left + column + 6, footer, column, format("gui.done"), Style.PRIMARY, this::close);
        if (tooltip != null) drawHoveringText(fontRenderer.listFormattedStringToWidth(tooltip, Math.min(220, span)), mx, my);
    }

    private void caption(String text, int x, int y, int space, int color) {
        int width = fontRenderer.getStringWidth(text);
        float scale = Math.min(1f, space / (float) Math.max(1, width));
        GlStateManager.pushMatrix();
        GlStateManager.translate(x, y + (1 - scale) * 4, 0);
        GlStateManager.scale(scale, scale, 1);
        fontRenderer.drawString(text, 0, 0, color, color != INK);
        GlStateManager.popMatrix();
    }

    private void link(int x, int y, int w, int h, String key, Runnable change) {
        boolean hover = target(x, y, w, h, change);
        if (hover) drawRect(x, y, x + w, y + h, HOVER);
        int color = hover ? IVORY : MUTED;
        caption(format(key), x + 4, y + (h - 8) / 2, w - 17, color);
        Icon.RIGHT.draw(x + w - 8, y + (h - 7) / 2, color);
    }

    private void arrow(int x, int y, String label, boolean enabled, int delta) {
        Style style = enabled ? Style.TILE : Style.DISABLED;
        boolean hover = enabled && target(x, y, 30, 20, () -> scroll(delta));
        MahjongUi.button(x, y, 30, 20, "", style, hover);
        caption(label, x + 8, faceCenter(y, 20, style), 14, style.caption);
    }

    private int currentPage() { return worldPage >= 0 ? worldPage : page; }

    private void setPage(int requested) {
        int next = Math.clamp(requested, 0, Math.max(0, pages - 1));
        if (worldPage >= 0) worldPage = next;
        else page = next;
    }

    void scroll(int delta) {
        if (delta == 0 || worldChoice != null || pages < 2) return;
        releaseSliders();
        clearTargets();
        setPage(currentPage() - Integer.signum(delta));
    }

    @Override public void handleMouseInput() throws IOException {
        super.handleMouseInput();
        scroll(Mouse.getEventDWheel());
    }

    @Override public int row(int index) {
        int row = index - currentPage() * rows;
        return row >= 0 && row < rows ? content + row * 22 : -1;
    }

    private void world(TableView view) {
        var policy = view.worldPolicy();
        boolean edit = view.canEditWorld();
        worldToggle(0, "invitations_enabled", "invitationsEnabled", policy.invitationsEnabled(), edit);
        worldToggle(1, "invitation_teleport", "invitationTeleport", policy.invitationTeleport(), edit);
        worldPicker(2, "spectator_hand_visibility", visibility(policy.spectatorHandVisibility()), edit);
        worldToggle(3, "allow_convenience_hints", "allowConvenienceHints", policy.allowConvenienceHints(), edit);
        worldToggle(4, "allow_experience_rewards", "allowExperienceRewards", policy.allowExperienceRewards(), edit);
        worldToggle(5, "deduct_negative_experience", "deductNegativeExperience", policy.deductNegativeExperience(), edit);
        worldPicker(6, "max_experience_change", Integer.toString(policy.maxExperienceChange()), edit);
        worldToggle(7, "replays_enabled", "replaysEnabled", policy.replaysEnabled(), edit);
        worldToggle(8, "allow_bots", "allowBots", policy.allowBots(), edit);
        worldToggle(9, "allow_companion_players", "allowCompanionPlayers", policy.allowCompanionPlayers(), edit);
        worldToggle(10, "allow_custom_rules", "allowCustomRules", policy.allowCustomRules(), edit);
        worldPicker(11, "forced_preset", format(policy.forcedPreset() == null
            ? "settings.mchjong.none" : policy.forcedPreset().translationKey()), edit);
    }

    private void worldToggle(int index, String key, String setting, boolean value, boolean edit) {
        toggle(index, key, value, edit ? () -> setWorld(setting, Boolean.toString(!value)) : null);
    }

    private void worldPicker(int index, String key, String value, boolean edit) {
        option(index, key + ".label", value, null, edit ? () -> worldChoice = key : null);
    }

    private static String visibility(SpectatorHandVisibility mode) {
        return format("settings.mchjong.spectator_hand_visibility." + mode.name().toLowerCase(Locale.ROOT));
    }

    private void worldOptions(int y, LegacyWorldSettings.Policy policy) {
        int index = 0;
        switch (worldChoice) {
            case "spectator_hand_visibility" -> {
                for (var mode : SpectatorHandVisibility.values()) worldOption(y, index++, visibility(mode),
                    policy.spectatorHandVisibility() == mode, "spectatorHandVisibility", mode.name().toLowerCase(Locale.ROOT));
            }
            case "max_experience_change" -> {
                for (int limit : new int[]{0, 500, 1000, 2500, 5000, 10000, 25000, 50000, 100000})
                    worldOption(y, index++, Integer.toString(limit), limit == policy.maxExperienceChange(),
                        "maxExperienceChange", Integer.toString(limit));
            }
            case "forced_preset" -> {
                worldOption(y, index++, format("settings.mchjong.none"), policy.forcedPreset() == null, "forcedPreset", "none");
                for (var preset : RiichiPreset.values()) worldOption(y, index++, format(preset.translationKey()),
                    preset == policy.forcedPreset(), "forcedPreset", preset.name().toLowerCase(Locale.ROOT));
            }
        }
    }

    private void worldOption(int y, int index, String label, boolean current, String key, String value) {
        int column = (span - 4) / 2;
        button(left + index % 2 * (column + 4), y + index / 2 * 24, column, label, current ? Style.SELECTED : Style.TILE,
            () -> { if (!current) setWorld(key, value); worldChoice = null; });
    }

    private void setWorld(String key, String value) {
        // The command handles permission checks and updates the save. Never predict an accepted policy client-side.
        if (table.currentView() != null && table.currentView().canEditWorld())
            mc.player.sendChatMessage("/mchjong world " + key + " " + value);
    }

    @Override public void option(int index, String key, String value, Boolean checked, Runnable change) {
        int y = row(index);
        if (y < 0) return;
        boolean hover = change != null && target(left, y, span, 20, change);
        if (hover) {
            drawRect(left, y, left + span, y + 20, HOVER);
            outline(left, y, span, 20, 0xff457568);
        } else drawRect(left + 4, y + 19, left + span - 4, y + 20, INPUT);
        String label = format("settings.mchjong." + key);
        int valueWidth = value == null ? 0 : Math.min(span / 2, fontRenderer.getStringWidth(value));
        int available = span - valueWidth - (checked != null ? 36 : 38);
        caption(label, left + 8, y + 6, available, change == null ? DISABLED : IVORY);
        int end = left + span;
        if (checked != null) checkbox(end - 18, y + 5, checked, change != null);
        else {
            int color = change == null ? DISABLED : hover ? IVORY : MUTED;
            if (value != null) caption(value, end - 22 - valueWidth, y + 6, valueWidth, color);
            if (worldPage >= 0) Icon.DROP.draw(end - 17, y + 7, color);
            else Icon.RIGHT.draw(end - 12, y + 6, color);
        }
        if (hover && key.equals("auto_seat")) tooltip = format("settings.mchjong.auto_seat_help");
        else if (hover && key.equals("spectator_hand_visibility.label"))
            tooltip = format("settings.mchjong.spectator_hand_visibility.help");
        else if (hover && (fontRenderer.getStringWidth(label) > available
                || value != null && fontRenderer.getStringWidth(value) > valueWidth))
            tooltip = value == null ? label : label + ": " + value;
    }

    private void toggle(int index, String key, boolean value, Runnable change) {
        option(index, key, null, value, change);
    }

    private void information() {
        for (var info : TableSettings.Information.values()) {
            toggle(info.ordinal(), "info." + info.key(), settings.show(info),
                info == TableSettings.Information.REMAINING && !settings.showRiver ? null : () -> {
                    if (!settings.hidden.remove(info)) settings.hidden.add(info);
                });
        }
    }

    private void choice(int index, String key, String value, Runnable change) {
        option(index, key, format("settings.mchjong." + key + "." + value), null, change);
    }

    private void controls() {
        choice(0, "discard", settings.doubleClick ? "double_click" : "single_click", () -> settings.doubleClick = !settings.doubleClick);
        choice(1, "guides", settings.guideLines.name().toLowerCase(Locale.ROOT),
            () -> settings.guideLines = TableSettings.GuideLines.values()[(settings.guideLines.ordinal() + 1) % TableSettings.GuideLines.values().length]);
        toggle(2, "action_tiles", settings.actionTiles, () -> settings.actionTiles = !settings.actionTiles);
        toggle(3, "highlight", settings.highlightTiles, () -> settings.highlightTiles = !settings.highlightTiles);
        toggle(4, "highlight_matching", settings.highlightMatching, () -> settings.highlightMatching = !settings.highlightMatching);
        toggle(5, "animations", settings.animations, () -> settings.animations = !settings.animations);
        choice(6, "tile_labels", settings.notation ? "mpsz" : "name", () -> settings.notation = !settings.notation);
        toggle(7, "auto_seat", settings.autoSeat, () -> settings.autoSeat = !settings.autoSeat);
    }

    private void camera() {
        for (int i = 1; i <= 2; i++) {
            int index = i, top = row(i - 1);
            if (top < 0) continue;
            double value = i == 1 ? settings.cameraDistance : settings.cameraHeight;
            double progress = i == 1 ? (value - 1.6) / 1.2 : (value - 1.35) / 1.15;
            String key = i == 1 ? "settings.mchjong.camera_distance" : "settings.mchjong.camera_height";
            boolean hover = target(left, top, span, 20, () -> { dragging = index; slide(mouseX); });
            slider(left, top, span, 20, progress, format(key, String.format(Locale.ROOT, "%.2f", value)), hover, dragging == i);
        }
        option(2, "reset_view", null, null, () -> {
            if (table != null) table.renderer.controller.reset();
            else resetCamera();
        });
        toggle(3, "river", settings.showRiver, () -> settings.showRiver = !settings.showRiver);
        choice(4, "panel_text", settings.faceViewer ? "viewer" : "seats", () -> settings.faceViewer = !settings.faceViewer);
    }

    private void resetCamera() {
        settings.cameraDistance = 2;
        settings.cameraHeight = 2.10;
        if (table != null) table.renderer.controller.reset();
    }

    private void reset() {
        releaseSliders();
        switch (tab) {
            case 0 -> settings.hidden.clear();
            case 1 -> {
                settings.doubleClick = settings.notation = false;
                settings.guideLines = TableSettings.GuideLines.HOVER;
                settings.actionTiles = settings.highlightTiles = settings.highlightMatching = settings.animations = settings.autoSeat = true;
            }
            case 2 -> {
                resetCamera();
                settings.showRiver = true;
                settings.faceViewer = false;
            }
            case 3 -> sound.reset();
        }
    }

    private void slide(int x) {
        double value = Math.clamp((x - left - 6) / (double) (span - 12), 0, 1);
        if (dragging == 1) settings.cameraDistance = 1.6 + value * 1.2;
        else settings.cameraHeight = 1.35 + value * 1.15;
        if (table != null) {
            var controller = table.renderer.controller;
            controller.camera.configure(settings.cameraDistance, settings.cameraHeight);
            controller.sync();
        }
    }

    private void releaseSliders() {
        dragging = 0;
        sound.release();
    }

    @Override protected void keyTyped(char character, int key) throws IOException {
        if (key == Keyboard.KEY_ESCAPE) close();
        else if (key == Keyboard.KEY_LEFT || key == Keyboard.KEY_PRIOR) scroll(1);
        else if (key == Keyboard.KEY_RIGHT || key == Keyboard.KEY_NEXT) scroll(-1);
        else super.keyTyped(character, key);
    }

    @Override protected void mouseClicked(int x, int y, int button) {
        if (button != 0) return;
        for (var hit : targets) if (hit.contains(x, y)) {
            clearTargets();
            hit.click().run();
            return;
        }
    }

    @Override protected void mouseClickMove(int x, int y, int button, long elapsed) {
        if (button != 0) return;
        if (dragging != 0) slide(x);
        else if (tab == 3) sound.drag(x);
    }

    @Override protected void mouseReleased(int x, int y, int button) {
        if (button == 0) releaseSliders();
    }
}
