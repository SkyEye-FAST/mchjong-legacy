package top.skyeyefast.mchjong.legacy;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.audio.ISound;
import net.minecraft.client.audio.PositionedSoundRecord;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.SoundCategory;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import top.skyeyefast.mchjong.engine.ScoreAnnouncements;
import top.skyeyefast.mchjong.engine.TimeControl;

/** Shared positional tile effects, turn-clock countdown ticks, and queued voice playback. */
final class TableAudio {
    record Speech(BlockPos table, long tick, String voice, String preset) {}

    private static final List<Speech> SPEECH = new ArrayList<>();
    private static World level;
    private static long ticks, started;
    private static ISound current;
    private static BlockPos currentTable, seatedTable;
    private static UUID clockTable;
    private static long clockDecision = -1;
    private static int lastSecond = -1;

    private TableAudio() {}

    static void effect(String name, BlockPos pos, int delay) {
        float volume = (float) TableSettings.get().effectsVolume;
        if (volume <= 0) return;
        var id = new ResourceLocation(MchjongLegacy.ID, "table." + name);
        var sound = pos == null ? new PositionedSoundRecord(id, SoundCategory.MASTER, volume, pitch(name), false, 0,
                ISound.AttenuationType.NONE, 0, 0, 0)
            : new PositionedSoundRecord(id, SoundCategory.BLOCKS, volume, pitch(name), false, 0,
                ISound.AttenuationType.LINEAR, pos.getX() + .5f, pos.getY() + .94f, pos.getZ() + .5f);
        var sounds = Minecraft.getMinecraft().getSoundHandler();
        if (delay > 0) sounds.playDelayedSound(sound, delay);
        else sounds.playSound(sound);
    }

    private static float pitch(String name) {
        return switch (name) {
            case "tile_draw", "tile_discard", "tile_call", "tile_kong", "riichi_stick", "dice" ->
                .95f + ThreadLocalRandom.current().nextFloat() * .1f;
            case "table_mechanical" -> .98f + ThreadLocalRandom.current().nextFloat() * .04f;
            default -> 1;
        };
    }

    static boolean canHearVoices(BlockPos pos) {
        var player = Minecraft.getMinecraft().player;
        return player != null
            && (!(player.getRidingEntity() instanceof SeatEntity seat) || pos.equals(seat.tablePos()))
            && player.getDistanceSqToCenter(pos) <= 256;
    }

    static long ticks() { return ticks; }
    static boolean hasQueuedSpeech() { return !SPEECH.isEmpty(); }
    static void enqueue(Speech speech) { SPEECH.add(speech); }

    static void speak(Speech speech) {
        stopVoice();
        var settings = TableSettings.get();
        if (!settings.voices || settings.voiceVolume <= 0) return;
        current = VoicePresets.sound(speech.preset(), speech.voice(), (float) settings.voiceVolume);
        if (current == null) return;
        currentTable = speech.table();
        started = Minecraft.getSystemTime();
        Minecraft.getMinecraft().getSoundHandler().playSound(current);
    }

    /** A recording gets a moment to start, and one that never ends is cut off. */
    static boolean playing() {
        if (current == null) return false;
        long elapsed = Minecraft.getSystemTime() - started;
        if (elapsed < ScoreAnnouncements.MAX_VOICE_MILLIS + 250
            && (elapsed < 250 || Minecraft.getMinecraft().getSoundHandler().isSoundPlaying(current))) return true;
        stopVoice();
        return false;
    }

    private static void stopVoice() {
        if (current != null) Minecraft.getMinecraft().getSoundHandler().stopSound(current);
        current = null;
        currentTable = null;
    }

    static void clearSpeech(BlockPos table) {
        SPEECH.removeIf(speech -> table.equals(speech.table()));
        if (table.equals(currentTable)) stopVoice();
    }

    static void clearCountdown() { clockTable = null; }

    static void tickCountdown(UUID table, long decision, TimeControl.Clock clock) {
        int seconds = (clock.moveTicks() + clock.reserveTicks() + 19) / 20;
        if (!table.equals(clockTable) || decision != clockDecision) {
            clockTable = table;
            clockDecision = decision;
            lastSecond = -1;
        }
        if (clock.active() && seconds > 0 && seconds <= 5 && seconds != lastSecond) {
            lastSecond = seconds;
            if (TableSettings.get().countdownSounds) effect("countdown", null, 0);
        }
    }

    static void tick(Consumer<BlockPos> onLeaveTable) {
        var world = Minecraft.getMinecraft().world;
        if (world != level) {
            close();
            level = world;
        }
        ticks++;
        var pos = ClientTable.seat();
        if (seatedTable != null && !seatedTable.equals(pos)) onLeaveTable.accept(seatedTable);
        if (pos != null) SPEECH.removeIf(speech -> !pos.equals(speech.table()));
        seatedTable = pos;
        var settings = TableSettings.get();
        if (!settings.voices || settings.voiceVolume <= 0) stopVoice();
        if (!playing() && !SPEECH.isEmpty() && SPEECH.getFirst().tick() <= ticks) speak(SPEECH.removeFirst());
    }

    static void settingsChanged() {
        SPEECH.clear();
        stopVoice();
    }

    static void preview() {
        effect("ron", null, 0);
        speak(new Speech(null, ticks, "ron", TableSettings.get().voicePreset));
    }

    static void close() {
        settingsChanged();
        seatedTable = null;
        clockTable = null;
        clockDecision = -1;
        lastSecond = -1;
        level = null;
    }
}
