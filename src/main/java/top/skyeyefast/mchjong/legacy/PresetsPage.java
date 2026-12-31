package top.skyeyefast.mchjong.legacy;

import java.io.IOException;
import java.util.List;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.client.resources.I18n;
import net.minecraft.init.Blocks;
import net.minecraft.item.ItemStack;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;
import top.skyeyefast.mchjong.config.PresetArchives.Kind;
import top.skyeyefast.mchjong.engine.Tile;

import static top.skyeyefast.mchjong.legacy.MahjongUi.*;

/** A personal preset browser with category rail, source tabs, previews, and built-in/ID tooltips. */
final class PresetsPage extends ReplayPage {
    private static final int ROW_HEIGHT = 20, ROW_STEP = 22, NOTICE_HEIGHT = 12;
    private static final int[] FACE_SAMPLES = {
        Tile.id(4, 0, false), Tile.id(13, 0, false), Tile.id(22, 0, false)
    };
    private static final ItemStack END_ROD = new ItemStack(Blocks.END_ROD);

    private final PersonalSettings parent;
    private final TableSettings settings;
    private Kind kind = Kind.FACE;
    private boolean localTab;
    private int page, pages, presetRevision;
    private boolean saveFailed;
    private int x, y, inner, panelH, rail, contentLeft, contentSpan, contentTop, listTop, footerY, pagingY, previewW, rows;

    PresetsPage(PersonalSettings parent) {
        this.parent = parent;
        settings = parent.settings();
        presetRevision = ClientPresets.revision();
    }

    @Override public boolean doesGuiPauseGame() { return parent.doesGuiPauseGame(); }

    @Override public void updateScreen() {
        if (doesGuiPauseGame()) parent.audio().tick();
        if (presetRevision != ClientPresets.revision()) {
            presetRevision = ClientPresets.revision();
            layout();
        }
    }

    @Override public void onGuiClosed() {
        if (!settings.save()) saveFailed = true;
        if (doesGuiPauseGame()) parent.audio().close();
    }

    @Override public void initGui() { layout(); }

    private List<String> filteredChoices() {
        return ClientPresets.choices(kind).stream()
            .filter(id -> ClientPresets.matchesSourceTab(kind, id, localTab))
            .toList();
    }

    private void layout() {
        var choices = filteredChoices();
        inner = Math.min(464, width - 40);
        panelH = Math.min(Math.min(300, height - 16), 94 + Math.max(5, choices.size() + 1) * ROW_STEP);
        x = (width - inner) / 2;
        y = (height - panelH) / 2;
        rail = Math.min(104, Math.max(76, inner / 4));
        contentLeft = x + rail + 8;
        contentSpan = inner - rail - 8;
        contentTop = y + 36;
        listTop = contentTop + 24;
        footerY = y + panelH - 32;
        pagingY = footerY - 26;
        previewW = switch (kind) {
            case FACE -> Math.min(68, contentSpan / 3);
            case BACK -> 24;
            case STICK -> Math.min(84, contentSpan / 4);
            case VOICE -> 0;
        };
        int available = Math.max(ROW_HEIGHT, footerY - NOTICE_HEIGHT - listTop);
        rows = Math.max(1, (available + (ROW_STEP - ROW_HEIGHT)) / ROW_STEP);
        if (choices.size() > rows) {
            int pagedAvailable = Math.max(ROW_HEIGHT, pagingY - NOTICE_HEIGHT - listTop);
            rows = Math.max(1, (pagedAvailable + (ROW_STEP - ROW_HEIGHT)) / ROW_STEP);
        }
        pages = Math.max(1, Math.ceilDiv(choices.size(), rows));
        page = Math.clamp(page, 0, pages - 1);
    }

    private String selected(Kind target) {
        return switch (target) {
            case FACE -> settings.facePreset;
            case BACK -> settings.backPreset;
            case STICK -> settings.stickPreset;
            case VOICE -> settings.voicePreset;
        };
    }

    private static String kindKey(Kind target) {
        return switch (target) {
            case FACE -> "replay.mchjong.face_preset";
            case BACK -> "box.mchjong.back_title";
            case STICK -> "settings.mchjong.stick_preset";
            case VOICE -> "settings.mchjong.voice_preset";
        };
    }

    private static boolean hit(int mx, int my, int bx, int by, int bw, int bh) {
        return mx >= bx && mx < bx + bw && my >= by && my < by + bh;
    }

    @Override public void drawScreen(int mx, int my, float partialTicks) {
        if (doesGuiPauseGame()) drawDefaultBackground();
        else drawRect(0, 0, width, height, 0xa0060c0a);
        layout();
        panel(x - 12, y, inner + 24, panelH);
        String heading = I18n.format("settings.mchjong.personal_presets");
        if (fontRenderer.getStringWidth(heading) * 2 <= inner)
            StatisticsUi.drawBig(fontRenderer, heading, x, y + 10, IVORY, 2, -1);
        else StatisticsUi.drawTrimmed(fontRenderer, heading, x, y + 13, inner, IVORY, true);

        // Category rail (Face / Back / Stick / Voice)
        for (var k : Kind.values()) {
            int ky = contentTop + k.ordinal() * 24;
            Style style = k == kind ? Style.SELECTED : Style.DOWN;
            boolean hover = hit(mx, my, x + 4, k == kind ? ky - 2 : ky, rail - 4, 22);
            button(x + 4, ky, rail - 4, 22, "", style, hover);
            StatisticsUi.drawTrimmed(fontRenderer, I18n.format(kindKey(k)),
                x + 12, faceCenter(ky, 22, style), rail - 20, style.caption, style.caption != INK);
        }

        // Source tabs (Server includes built-in + server-provided presets; Local shows local ZIP presets)
        int tabW = (contentSpan - 4) / 2;
        for (int i = 0; i < 2; i++) {
            boolean isLocal = i == 1;
            int tx = contentLeft + i * (tabW + 4);
            Style style = isLocal == localTab ? Style.SELECTED : Style.DOWN;
            boolean hover = hit(mx, my, tx, isLocal == localTab ? contentTop - 2 : contentTop, tabW, 20);
            button(tx, contentTop, tabW, 20, I18n.format(isLocal ? "preset.mchjong.source.local" : "preset.mchjong.source.server"),
                style, hover);
        }

        // Preset rows with previews
        var choices = filteredChoices();
        int first = page * rows;
        int end = Math.min(first + rows, choices.size());
        String currentId = selected(kind);
        List<String> hoveredTooltip = null;
        if (choices.isEmpty()) {
            centered(I18n.format("preset.mchjong.source." + (localTab ? "local" : "server")) + ": 0",
                contentLeft + contentSpan / 2, listTop + 12, contentSpan, MUTED);
        }
        for (int i = first; i < end; i++) {
            String id = choices.get(i);
            int rowY = listTop + (i - first) * ROW_STEP;
            boolean hover = hit(mx, my, contentLeft, rowY, contentSpan, ROW_HEIGHT);
            boolean active = id.equals(currentId);
            if (previewW > 0) {
                drawRect(contentLeft, rowY, contentLeft + previewW, rowY + ROW_HEIGHT, INPUT);
                drawPreview(id, contentLeft, rowY, previewW, ROW_HEIGHT);
            }
            int rx = contentLeft + previewW;
            int rw = contentSpan - previewW;
            groove(rx, rowY, rw, ROW_HEIGHT, active, hover && !active);
            StatisticsUi.drawTrimmed(fontRenderer, ClientPresets.label(kind, id),
                rx + 8, rowY + 6, rw - 32, active ? GOLD : IVORY, true);
            checkbox(rx + rw - 16, rowY + 5, active, true);
            if (hover) hoveredTooltip = ClientPresets.sourceTooltip(kind, id);
        }

        if (pages > 1) {
            iconButton(contentLeft, pagingY, 30, 20, Icon.LEFT, page > 0 ? Style.TILE : Style.DISABLED,
                page > 0 && hit(mx, my, contentLeft, pagingY, 30, 20));
            centered((page + 1) + " / " + pages, contentLeft + contentSpan / 2, pagingY + 6, contentSpan - 68, MUTED);
            iconButton(contentLeft + contentSpan - 30, pagingY, 30, 20, Icon.RIGHT, page + 1 < pages ? Style.TILE : Style.DISABLED,
                page + 1 < pages && hit(mx, my, contentLeft + contentSpan - 30, pagingY, 30, 20));
        }

        if (saveFailed) {
            int noticeY = (pages > 1 ? pagingY : footerY) - NOTICE_HEIGHT;
            StatisticsUi.drawTrimmed(fontRenderer, I18n.format("settings.mchjong.save_failed"),
                contentLeft, noticeY, contentSpan, NEGATIVE, true);
        }

        int half = Math.min(120, (contentSpan - 4) / 2);
        button(contentLeft, footerY, half, 20, I18n.format("settings.mchjong.audio_preview"),
            Style.TILE, hit(mx, my, contentLeft, footerY, half, 20));
        button(contentLeft + contentSpan - half, footerY, half, 20, I18n.format("gui.done"),
            Style.PRIMARY, hit(mx, my, contentLeft + contentSpan - half, footerY, half, 20));

        if (hoveredTooltip != null) drawHoveringText(hoveredTooltip, mx, my);
    }

    private void drawPreview(String id, int px, int py, int pw, int ph) {
        GlStateManager.color(1, 1, 1, 1);
        switch (kind) {
            case FACE -> {
                var faces = ClientPresets.face(id, TileFaces.KANSAI);
                int tw = 13, th = 18, step = 15;
                int startX = px + (pw - (FACE_SAMPLES.length * step - (step - tw))) / 2;
                int startY = py + (ph - th) / 2;
                for (int i = 0; i < FACE_SAMPLES.length; i++)
                    faces.draw(FACE_SAMPLES[i], startX + i * step, startY, tw, th);
            }
            case BACK -> {
                int tw = 12, th = 18;
                int bx = px + (pw - tw) / 2;
                int by = py + (ph - th) / 2;
                drawRect(bx, by, bx + tw, by + th, 0xff286c64);
                mc.getTextureManager().bindTexture(ClientPresets.backTexture(id));
                drawModalRectWithCustomSizedTexture(bx, by, 0, 0, tw, th, tw, th);
            }
            case STICK -> {
                var stick = ClientPresets.stick(id);
                if (stick.endRod()) {
                    GlStateManager.pushMatrix();
                    RenderHelper.enableGUIStandardItemLighting();
                    itemRender.renderItemAndEffectIntoGUI(END_ROD, px + (pw - 16) / 2, py + (ph - 16) / 2);
                    RenderHelper.disableStandardItemLighting();
                    GlStateManager.disableLighting();
                    GlStateManager.disableDepth();
                    GlStateManager.popMatrix();
                } else {
                    int sw = Math.max(12, pw - 8);
                    int sh = 6;
                    mc.getTextureManager().bindTexture(stick.texture());
                    drawModalRectWithCustomSizedTexture(px + 4, py + (ph - sh) / 2, 0, 0, sw, sh, sw, sh);
                }
            }
            case VOICE -> {}
        }
    }

    private void choose(String id) {
        switch (kind) {
            case FACE -> {
                settings.facePreset = id;
                ClientPresets.select(settings);
            }
            case BACK -> {
                settings.backPreset = id;
                ClientPresets.select(settings);
            }
            case STICK -> {
                settings.stickPreset = id;
                ClientPresets.select(settings);
                ClientVoices.selectStick(id);
            }
            case VOICE -> {
                parent.audio().stopVoices();
                settings.voicePreset = id;
                settings.voices = true;
                ClientVoices.select(id);
            }
        }
        saveFailed = !settings.save();
    }

    @Override protected void mouseClicked(int mx, int my, int key) {
        if (key != 0) return;
        for (var k : Kind.values()) {
            int ky = contentTop + k.ordinal() * 24;
            if (hit(mx, my, x + 4, k == kind ? ky - 2 : ky, rail - 4, 22)) {
                playClick();
                if (kind != k) { kind = k; page = 0; layout(); }
                return;
            }
        }
        int tabW = (contentSpan - 4) / 2;
        for (int i = 0; i < 2; i++) {
            boolean isLocal = i == 1;
            int tx = contentLeft + i * (tabW + 4);
            if (hit(mx, my, tx, isLocal == localTab ? contentTop - 2 : contentTop, tabW, 20)) {
                playClick();
                if (localTab != isLocal) { localTab = isLocal; page = 0; layout(); }
                return;
            }
        }
        var choices = filteredChoices();
        int first = page * rows;
        int end = Math.min(first + rows, choices.size());
        for (int i = first; i < end; i++) {
            int rowY = listTop + (i - first) * ROW_STEP;
            if (hit(mx, my, contentLeft, rowY, contentSpan, ROW_HEIGHT)) {
                playClick();
                choose(choices.get(i));
                return;
            }
        }
        if (pages > 1) {
            if (page > 0 && hit(mx, my, contentLeft, pagingY, 30, 20)) {
                playClick();
                page--;
                return;
            }
            if (page + 1 < pages && hit(mx, my, contentLeft + contentSpan - 30, pagingY, 30, 20)) {
                playClick();
                page++;
                return;
            }
        }
        int half = Math.min(120, (contentSpan - 4) / 2);
        if (hit(mx, my, contentLeft, footerY, half, 20)) {
            playClick();
            parent.audio().preview(settings);
            return;
        }
        if (hit(mx, my, contentLeft + contentSpan - half, footerY, half, 20)) {
            playClick();
            show(parent);
        }
    }

    @Override public void handleMouseInput() throws IOException {
        super.handleMouseInput();
        int wheel = Mouse.getEventDWheel();
        if (wheel == 0 || pages < 2) return;
        page = Math.clamp(page + (wheel > 0 ? -1 : 1), 0, pages - 1);
    }

    @Override protected void keyTyped(char character, int key) {
        if (key == Keyboard.KEY_ESCAPE || key == mc.gameSettings.keyBindInventory.getKeyCode()) show(parent);
    }
}
