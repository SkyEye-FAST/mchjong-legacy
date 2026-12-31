package top.skyeyefast.mchjong.legacy;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.client.Minecraft;
import net.minecraft.client.audio.ISound;
import net.minecraft.client.audio.PositionedSoundRecord;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.SoundCategory;
import net.minecraft.util.math.BlockPos;
import top.skyeyefast.mchjong.engine.ScoreAnnouncements;

/** Sound queues belong to a screen, so leaving a table also cancels its pending cues. */
final class TableAudio {
    private record Effect(String name, BlockPos pos, long tick) {}
    private record Voice(String event, String remotePlayer, long tick) {}
    private final List<Effect> effects = new ArrayList<>();
    private final ArrayDeque<Voice> voices = new ArrayDeque<>();
    private long ticks, decision = -1, started;
    private int lastSecond = -1;
    private TableSettings settings;
    private ISound current;

    void receive(TableScreen screen, TableView before, TableView after) {
        settings = screen.renderer.controller.settings;
        BlockPos pos = screen.renderer.controller.pos;
        var game = after.game();
        boolean fresh = before == null || !before.incarnation().equals(after.incarnation())
            || before.viewer() != after.viewer() || !before.variant().equals(after.variant());
        if (fresh || before == null || after.lobby() != null && before.lobby() == null || game != null && before.game() != null
            && game.handNumber() != before.game().handNumber()) close();
        if (after.lobby() != null) return;
        if (!fresh && before != null && after.riichi() != null && after.settlement() && !before.settlement()
            && !after.standings() && !after.riichi().wins().isEmpty()) {
            stopVoices();
        }
        if (after.standings() && !fresh && before != null && !before.standings()) stopVoices();
        for (var cue : TableAudioEvents.between(before, after)) {
            if (cue.sound() != null) {
                if (cue.sound().equals("table_mechanical")
                    && Minecraft.getMinecraft().world.getBlockState(pos).getBlock() != MchjongLegacy.AUTOMATIC) continue;
                BlockPos source = switch (cue.sound()) {
                    case "ui_accent", "score_reveal", "match_end" -> null;
                    default -> pos;
                };
                if (cue.delay() > 0) effects.add(new Effect(cue.sound(), source, ticks + cue.delay()));
                else effect(cue.sound(), source);
            }
            if (cue.voice() != null && settings.voices && settings.voiceVolume > 0) {
                String remote = cue.seat() < 0 || cue.seat() == after.viewer() ? null : after.members().get(cue.seat()).name();
                voices.add(new Voice(cue.voice(), remote, ticks + cue.delay()));
            }
        }
        if (game != null && !after.paused() && !after.settlement() && after.exitVote() == null) {
            if (decision != game.decision()) {
                decision = game.decision();
                lastSecond = -1;
            }
            int seconds = game.seconds();
            if (seconds > 0 && seconds <= 5 && seconds != lastSecond) {
                lastSecond = seconds;
                if (settings.countdownSounds) effect("countdown", null);
            }
        }
    }

    void preview(TableSettings settings) {
        this.settings = settings;
        stopVoices();
        effect("ron", null);
        speak("ron", null);
    }

    boolean isSpeaking(long now) {
        if (current == null) return !voices.isEmpty();
        long elapsed = now - started;
        if (elapsed < ScoreAnnouncements.MAX_VOICE_MILLIS + 250
            && (elapsed < 250 || Minecraft.getMinecraft().getSoundHandler().isSoundPlaying(current))) {
            return true;
        }
        stopCurrent();
        return !voices.isEmpty();
    }

    void onReadoutEvent(ResultReadout.Event event, TableView view, TableResultState state) {
        if (event == null || settings == null) return;
        int seat = event.winner() >= 0 && event.winner() < state.wins().size()
            ? state.wins().get(event.winner()).seat() : -1;
        String remote = seat < 0 || seat == view.viewer() || seat >= view.members().size()
            ? null : view.members().get(seat).name();
        switch (event.stage()) {
            case YAKU -> speak(event.voice(), remote);
            case POINTS -> effect("score_reveal", null);
            case LIMIT -> {
                effect("grade_reveal", null);
                speak(event.voice(), remote);
            }
            default -> {}
        }
    }

    void tick() {
        if (settings == null) return;
        ticks++;
        effects.removeIf(effect -> {
            if (effect.tick() > ticks) return false;
            effect(effect.name(), effect.pos());
            return true;
        });
        if (!settings.voices || settings.voiceVolume <= 0) stopVoices();
        long now = Minecraft.getSystemTime();
        if (current != null) {
            long elapsed = now - started;
            if (elapsed < ScoreAnnouncements.MAX_VOICE_MILLIS + 250
                && (elapsed < 250 || Minecraft.getMinecraft().getSoundHandler().isSoundPlaying(current))) return;
            stopCurrent();
        }
        while (!voices.isEmpty()) {
            var next = voices.peek();
            if (next.tick() > ticks) return;
            voices.remove();
            speak(next.event(), next.remotePlayer());
            if (current != null) return;
        }
    }

    private void speak(String event, String remotePlayer) {
        if (!settings.voices || settings.voiceVolume <= 0 || event == null) return;
        String preset = remotePlayer == null ? settings.voicePreset : ClientVoices.forPlayer(remotePlayer);
        current = VoicePresets.sound(preset, event, (float) settings.voiceVolume);
        if (current != null) {
            started = Minecraft.getSystemTime();
            Minecraft.getMinecraft().getSoundHandler().playSound(current);
        }
    }

    private void effect(String name, BlockPos pos) {
        float volume = (float) settings.effectsVolume;
        if (volume <= 0) return;
        var id = new ResourceLocation(MchjongLegacy.ID, "table." + name);
        var sound = new PositionedSoundRecord(id, pos == null ? SoundCategory.MASTER : SoundCategory.BLOCKS,
            volume, pitch(name), false, 0, pos == null ? ISound.AttenuationType.NONE : ISound.AttenuationType.LINEAR,
            pos == null ? 0 : pos.getX() + .5f, pos == null ? 0 : pos.getY() + .94f, pos == null ? 0 : pos.getZ() + .5f);
        Minecraft.getMinecraft().getSoundHandler().playSound(sound);
    }

    private static float pitch(String name) {
        return switch (name) {
            case "tile_draw", "tile_discard", "tile_call", "tile_kong", "riichi_stick", "dice" ->
                .95f + ThreadLocalRandom.current().nextFloat() * .1f;
            case "table_mechanical" -> .98f + ThreadLocalRandom.current().nextFloat() * .04f;
            default -> 1;
        };
    }

    private void stopCurrent() {
        if (current != null) Minecraft.getMinecraft().getSoundHandler().stopSound(current);
        current = null;
    }

    void stopVoices() {
        stopCurrent();
        voices.clear();
    }

    void close() {
        effects.clear();
        stopVoices();
        lastSecond = -1;
        decision = -1;
    }
}
