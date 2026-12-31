package top.skyeyefast.mchjong.legacy;

import static net.minecraft.client.resources.I18n.format;
import static top.skyeyefast.mchjong.legacy.MahjongUi.*;

import java.util.List;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.util.ResourceLocation;
import top.skyeyefast.mchjong.config.PresetArchives.Kind;
import top.skyeyefast.mchjong.engine.Tile;

/** A personal choice overrides only this client's artwork; a server voice pack is opt-in. */
final class PresetsPage extends ReplayPage {
    private static final ResourceLocation BACK = new ResourceLocation("mchjong:textures/tile/back.png");
    private final PersonalSettings parent;
    private final TableSettings settings;

    PresetsPage(PersonalSettings parent) {
        this.parent = parent;
        settings = parent.settings();
    }

    @Override public boolean doesGuiPauseGame() { return parent.doesGuiPauseGame(); }
    @Override public void updateScreen() {
        if (doesGuiPauseGame()) parent.audio().tick();
    }
    @Override public void onGuiClosed() {
        settings.save();
        if (doesGuiPauseGame()) parent.audio().close();
    }

    @Override public void drawScreen(int mx, int my, float partialTicks) {
        if (doesGuiPauseGame()) drawDefaultBackground();
        else drawRect(0, 0, width, height, 0xa0060c0a);
        int w = Math.min(360, width - 38), x = (width - w) / 2, top = height / 2 - 109;
        panel(x - 11, top, w + 22, 218);
        centered(format("settings.mchjong.personal_presets"), width / 2, top + 11, w, GOLD);
        preview(top + 24);
        for (var kind : Kind.values()) {
            int y = top + 61 + 24 * kind.ordinal();
            var choices = ClientPresets.choices(kind);
            String key = switch (kind) {
                case FACE -> "replay.mchjong.face_preset";
                case BACK -> "box.mchjong.back_title";
                case STICK -> "settings.mchjong.stick_preset";
                case VOICE -> "settings.mchjong.voice_preset";
            };
            String id = selected(kind);
            String label = format(key) + "  " + ClientPresets.label(kind, id);
            String source = ClientPresets.source(kind, id);
            groove(x + 22, y, w - 103, 20, false, false);
            centered(label, width / 2 - 30, y + 6, w - 111, IVORY);
            boolean multiple = choices.stream().anyMatch(item -> !source.equals(ClientPresets.source(kind, item)));
            button(x + w - 79, y, 57, 20, format("preset.mchjong.source." + source),
                multiple ? Style.TILE : Style.DOWN_DISABLED, multiple && inside(mx, my, x + w - 79, y, 57));
            if (choices.size() > 1) {
                iconButton(x, y, 20, 20, Icon.LEFT, Style.TILE, inside(mx, my, x, y, 20));
                iconButton(x + w - 20, y, 20, 20, Icon.RIGHT, Style.TILE, inside(mx, my, x + w - 20, y, 20));
            }
        }
        boolean hovered = inside(mx, my, x, top + 158, w);
        groove(x, top + 158, w, 20, false, hovered);
        centered(format("settings.mchjong.server_presets"), width / 2 - 9, top + 164, w - 26,
            ClientVoices.available() ? IVORY : DISABLED);
        checkbox(x + w - 18, top + 162, ClientVoices.enabled(), ClientVoices.available());
        int half = w / 2 - 2;
        button(x, top + 188, half, 20, format("settings.mchjong.audio_preview"), Style.TILE,
            inside(mx, my, x, top + 188, half));
        button(x + w - half, top + 188, half, 20, format("gui.done"), Style.PRIMARY,
            inside(mx, my, x + w - half, top + 188, half));
        if (hovered) drawHoveringText(fontRenderer.listFormattedStringToWidth(
            format("settings.mchjong.server_presets_help"), Math.min(w, 220)), mx, my);
    }

    private void preview(int y) {
        var faces = ClientPresets.selectedFace(TileFaces.KANSAI);
        for (int i = 0; i < 3; i++) faces.draw(Tile.id(4 + 9 * i, 0, false), width / 2 - 96 + 22 * i, y, 21, 32);
        GlStateManager.color(1, 1, 1, 1);
        drawRect(width / 2 - 30, y, width / 2 - 9, y + 32, 0xff286c64);
        mc.getTextureManager().bindTexture(ClientPresets.back(BACK));
        drawModalRectWithCustomSizedTexture(width / 2 - 30, y, 0, 0, 21, 32, 21, 32);
        var stick = ClientPresets.stick(true);
        int w = Math.round(6 * stick.length()), h = Math.max(2, Math.round(6 * stick.width()));
        mc.getTextureManager().bindTexture(stick.texture());
        drawModalRectWithCustomSizedTexture(width / 2 + 48 - w / 2, y + 16 - h / 2, 0, 0, w, h, w, h);
    }

    private String selected(Kind kind) {
        return switch (kind) {
            case FACE -> settings.facePreset;
            case BACK -> settings.backPreset;
            case STICK -> settings.stickPreset;
            case VOICE -> settings.voicePreset;
        };
    }

    private void cycle(Kind kind, int direction) {
        List<String> choices = ClientPresets.choices(kind);
        if (choices.size() < 2) return;
        int index = Math.max(choices.indexOf(selected(kind)), 0);
        String id;
        if (direction == 0) {
            String source = ClientPresets.source(kind, choices.get(index));
            do {
                index = (index + 1) % choices.size();
                id = choices.get(index);
            } while (index != 0 && source.equals(ClientPresets.source(kind, id)));
            if (source.equals(ClientPresets.source(kind, id))) return;
        } else id = choices.get(Math.floorMod(index + direction, choices.size()));
        switch (kind) {
            case FACE -> settings.facePreset = id;
            case BACK -> settings.backPreset = id;
            case STICK -> {
                settings.stickPreset = id;
                ClientVoices.selectStick(id);
            }
            case VOICE -> {
                parent.audio().stopVoices();
                settings.voicePreset = id;
                ClientVoices.select(id);
            }
        }
        if (kind != Kind.VOICE) ClientPresets.select(settings);
    }

    private static boolean inside(int mx, int my, int x, int y, int width) {
        return mx >= x && mx < x + width && my >= y && my < y + 20;
    }

    @Override protected void mouseClicked(int mx, int my, int key) {
        if (key != 0) return;
        int w = Math.min(360, width - 38), x = (width - w) / 2, top = height / 2 - 109;
        for (var kind : Kind.values()) {
            int y = top + 61 + 24 * kind.ordinal();
            if (inside(mx, my, x, y, 20)) { MahjongUi.playClick(); cycle(kind, -1); }
            else if (inside(mx, my, x + w - 79, y, 57)) { MahjongUi.playClick(); cycle(kind, 0); }
            else if (inside(mx, my, x + w - 20, y, 20)) { MahjongUi.playClick(); cycle(kind, 1); }
        }
        if (inside(mx, my, x, top + 158, w) && ClientVoices.available()) {
            MahjongUi.playClick();
            parent.audio().stopVoices();
            ClientVoices.enable(!ClientVoices.enabled());
        }
        if (inside(mx, my, x, top + 188, w / 2 - 2)) { MahjongUi.playClick(); parent.audio().preview(settings); }
        if (inside(mx, my, x + w - (w / 2 - 2), top + 188, w / 2 - 2)) { MahjongUi.playClick(); show(parent); }
    }

    @Override protected void keyTyped(char character, int key) {
        if (key == 1 || key == mc.gameSettings.keyBindInventory.getKeyCode()) show(parent);
    }
}
