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
import top.skyeyefast.mchjong.engine.RiichiView;
import top.skyeyefast.mchjong.engine.ScoreAnnouncements;
import top.skyeyefast.mchjong.engine.SettlementTiming;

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
    private Readout result;

    void receive(TableScreen screen, TableView before, TableView after) {
        settings = screen.renderer.controller.settings;
        BlockPos pos = screen.renderer.controller.pos;
        var game = after.game();
        boolean fresh = before == null || !before.incarnation().equals(after.incarnation())
            || before.viewer() != after.viewer() || !before.variant().equals(after.variant());
        if (fresh || after.lobby() != null && before.lobby() == null || game != null && before.game() != null
            && game.handNumber() != before.game().handNumber()) close();
        if (after.lobby() != null) return;
        if (after.standings() || !after.settlement()) result = null;
        if (!fresh && after.riichi() != null && after.settlement() && !before.settlement()
            && !after.standings() && !after.riichi().wins().isEmpty()) {
            stopVoices();
            result = new Readout(after.riichi(), Minecraft.getSystemTime());
        }
        if (after.standings() && !fresh && !before.standings()) stopVoices();
        for (var cue : TableAudioEvents.between(before, after)) {
            if (cue.sound() != null) {
                if (cue.sound().equals("table_mechanical")
                    && Minecraft.getMinecraft().world.getBlockState(pos).getBlock() != MchjongLegacy.AUTOMATIC) continue;
                BlockPos source = switch (cue.sound()) {
                    case "ui_accent", "score_reveal", "match_end" -> null;
                    default -> pos;
                };
                if (cue.delay() > 0) effects.add(new Effect(cue.sound(), source, ticks + cue.delay()));
                else effect(cue.sound(), source, pitch(cue.sound()));
            }
            if (cue.voice() != null && settings.voices && settings.voiceVolume > 0) {
                String remote = cue.seat() < 0 || cue.seat() == after.viewer() ? null : after.members().get(cue.seat()).name();
                voices.add(new Voice(cue.voice(), remote, ticks + cue.delay()));
            }
        }
        if (game != null && !after.paused() && !after.settlement() && after.vote() == 0) {
            if (decision != game.decision()) {
                decision = game.decision();
                lastSecond = -1;
            }
            int seconds = game.seconds();
            if (seconds > 0 && seconds <= 5 && seconds != lastSecond) {
                lastSecond = seconds;
                if (settings.countdownSounds) effect("countdown", null, .94f + (5 - seconds) * .05f);
            }
        }
    }

    void preview(TableSettings settings) {
        this.settings = settings;
        stopVoices();
        effect("ron", null, 1);
        speak("ron", null);
    }

    void tick() {
        if (settings == null) return;
        ticks++;
        effects.removeIf(effect -> {
            if (effect.tick() > ticks) return false;
            effect(effect.name(), effect.pos(), pitch(effect.name()));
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
        if (result != null) result.tick(now);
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

    private void effect(String name, BlockPos pos, float pitch) {
        float volume = (float) settings.effectsVolume;
        if (volume <= 0) return;
        var id = new ResourceLocation(MchjongLegacy.ID, "table." + name);
        var sound = new PositionedSoundRecord(id, pos == null ? SoundCategory.MASTER : SoundCategory.BLOCKS,
            volume, pitch, false, 0, pos == null ? ISound.AttenuationType.NONE : ISound.AttenuationType.LINEAR,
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
        result = null;
        lastSecond = -1;
        decision = -1;
    }

    /** Narrate each winner in sequence. A long clip holds up the next row, never the table. */
    private final class Readout {
        private final RiichiView view;
        private int winner, row;
        private long next;
        private List<ScoreAnnouncements.Row> rows;

        Readout(RiichiView view, long now) {
            this.view = view;
            rows = ScoreAnnouncements.rows(view, view.wins().getFirst());
            next = now + 400;
        }

        void tick(long now) {
            if (now < next) return;
            var win = view.wins().get(winner);
            String remote = win.seat() == view.viewerSeat() ? null : view.seats().get(win.seat()).name();
            if (row < rows.size()) {
                speak(rows.get(row++).voice(), remote);
                next = now + 750;
            } else if (row++ == rows.size()) {
                effect("score_reveal", null, 1);
                next = now + 750;
            } else {
                var limit = ScoreAnnouncements.limit(win.score(), win.seat() == view.dealer());
                if (limit != null) {
                    effect("grade_reveal", null, 1);
                    speak(limit, remote);
                }
                if (++winner == view.wins().size()) result = null;
                else {
                    rows = ScoreAnnouncements.rows(view, view.wins().get(winner));
                    row = 0;
                    next = now + SettlementTiming.DETAILS_HOLD_TICKS * 50L + 350 + (limit == null ? 0 : 900);
                }
            }
        }
    }
}
