package top.skyeyefast.mchjong.legacy;

import net.minecraft.client.resources.I18n;

import static top.skyeyefast.mchjong.legacy.MahjongUi.*;

/** The same six controls are available at a table and in the client settings screen. */
final class AudioPanel {
    private final SettingsHost screen;
    private int dragging, trackStart, trackWidth;

    AudioPanel(SettingsHost screen) { this.screen = screen; }

    void draw(int x, int width, int mouseX) {
        var settings = screen.settings();
        trackStart = x + 6;
        trackWidth = Math.max(width - 12, 1);
        volume(x, screen.row(0), width, mouseX, 1, "effects_volume", settings.effectsVolume, true);
        screen.option(1, "countdown", null, settings.countdownSounds,
            () -> settings.countdownSounds = !settings.countdownSounds);
        screen.option(2, "audio_preview", null, null, () -> screen.audio().preview(settings));
        screen.option(3, "voice", I18n.format("settings.mchjong.voice." + (settings.voices ? "selected" : "off")),
            null, () -> {
                settings.voices = !settings.voices;
                screen.audio().stopVoices();
                screen.clearTargets();
            });
        volume(x, screen.row(4), width, mouseX, 2, "voice_volume", settings.voiceVolume, settings.voices);
        screen.option(5, "voice_preset", VoicePresets.label(settings.voicePreset), null,
            settings.voices && VoicePresets.hasChoices() ? () -> {
                settings.voicePreset = VoicePresets.next(settings.voicePreset);
                screen.audio().stopVoices();
                ClientVoices.select(settings.voicePreset);
            } : null);
    }

    private void volume(int x, int y, int width, int mouseX, int index, String key, double value, boolean active) {
        if (y < 0) return;
        String caption = I18n.format("settings.mchjong." + key, Math.round(100 * value));
        if (!active) {
            groove(x, y, width, 20, false, false);
            centered(caption, x + width / 2, y + 5, width - 10, DISABLED);
            return;
        }
        boolean hover = screen.target(x, y, width, 20, () -> { dragging = index; drag(mouseX); });
        slider(x, y, width, 20, value, caption, hover, dragging == index);
    }

    void drag(int mouseX) {
        if (dragging == 0) return;
        double value = Math.clamp((mouseX - trackStart) / (double) trackWidth, 0, 1);
        if (dragging == 1) screen.settings().effectsVolume = value;
        else screen.settings().voiceVolume = value;
    }

    void release() { dragging = 0; }

    void reset() {
        release();
        var settings = screen.settings();
        settings.effectsVolume = .7;
        settings.voiceVolume = .8;
        settings.voices = true;
        settings.countdownSounds = true;
        screen.audio().stopVoices();
    }
}
