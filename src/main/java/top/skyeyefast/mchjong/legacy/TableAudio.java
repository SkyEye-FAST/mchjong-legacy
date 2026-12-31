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
import net.minecraftforge.event.world.WorldEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import net.minecraftforge.fml.common.network.FMLNetworkEvent;
import net.minecraftforge.fml.relauncher.Side;
import top.skyeyefast.mchjong.engine.ScoreAnnouncements;

/** Sound queues for an open table screen plus world-positioned cues for spectators and closed GUIs. */
@Mod.EventBusSubscriber(modid = MchjongLegacy.ID, value = Side.CLIENT)
final class TableAudio {
    private record Effect(String name, BlockPos pos, long tick) {}
    private record Voice(String event, String remotePlayer, long tick) {}
    private record WorldVoice(String event, String preset, BlockPos pos, long tick) {}
    private static final List<Effect> WORLD_EFFECTS = new ArrayList<>();
    private static final ArrayDeque<WorldVoice> WORLD_VOICES = new ArrayDeque<>();
    private static long worldTicks, worldVoiceStarted;
    private static ISound worldCurrent;
    private final List<Effect> effects = new ArrayList<>();
    private final ArrayDeque<Voice> voices = new ArrayDeque<>();
    private long ticks, decision = -1, started;
    private int lastSecond = -1;
    private TableSettings settings;
    private ISound current;

    static boolean canHearVoices(BlockPos pos) {
        var player = Minecraft.getMinecraft().player;
        return player != null
            && (!(player.getRidingEntity() instanceof SeatEntity seat) || pos.equals(seat.tablePos()))
            && player.getDistanceSqToCenter(pos) <= 256.0;
    }

    static void receivePublic(BlockPos pos, List<PublicBoard.AudioCue> cues) {
        var mc = Minecraft.getMinecraft();
        if (mc.world == null || cues.isEmpty()) return;
        if (mc.currentScreen instanceof TableScreen screen && screen.renderer.live()
            && screen.renderer.controller.pos.equals(pos)) return;
        boolean auto = mc.world.getBlockState(pos).getBlock() == MchjongLegacy.AUTOMATIC;
        for (var cue : cues) {
            if (cue.sound() != null) {
                if ("table_mechanical".equals(cue.sound()) && !auto) continue;
                if (cue.delay() > 0) WORLD_EFFECTS.add(new Effect(cue.sound(), pos, worldTicks + cue.delay()));
                else playEffect(cue.sound(), pos, (float) TableSettings.cachedEffectsVolume());
            }
            if (cue.voice() != null && TableSettings.cachedVoices() && TableSettings.cachedVoiceVolume() > 0
                && canHearVoices(pos)) {
                WORLD_VOICES.add(new WorldVoice(cue.voice(), cue.voicePreset(), pos, worldTicks + cue.delay()));
            }
        }
    }

    @SubscribeEvent public static void clientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        worldTicks++;
        float fxVol = (float) TableSettings.cachedEffectsVolume();
        WORLD_EFFECTS.removeIf(effect -> {
            if (effect.tick() > worldTicks) return false;
            playEffect(effect.name(), effect.pos(), fxVol);
            return true;
        });
        if (!TableSettings.cachedVoices() || TableSettings.cachedVoiceVolume() <= 0) stopWorldVoices();
        long now = Minecraft.getSystemTime();
        if (worldCurrent != null) {
            long elapsed = now - worldVoiceStarted;
            if (elapsed < ScoreAnnouncements.MAX_VOICE_MILLIS + 250
                && (elapsed < 250 || Minecraft.getMinecraft().getSoundHandler().isSoundPlaying(worldCurrent))) return;
            Minecraft.getMinecraft().getSoundHandler().stopSound(worldCurrent);
            worldCurrent = null;
        }
        while (!WORLD_VOICES.isEmpty()) {
            var next = WORLD_VOICES.peek();
            if (next.tick() > worldTicks) return;
            WORLD_VOICES.remove();
            if (!canHearVoices(next.pos())) continue;
            worldCurrent = VoicePresets.sound(next.preset(), next.event(), (float) TableSettings.cachedVoiceVolume(), next.pos());
            if (worldCurrent != null) {
                worldVoiceStarted = Minecraft.getSystemTime();
                Minecraft.getMinecraft().getSoundHandler().playSound(worldCurrent);
                return;
            }
        }
    }

    @SubscribeEvent public static void disconnect(FMLNetworkEvent.ClientDisconnectionFromServerEvent event) {
        Minecraft.getMinecraft().addScheduledTask(() -> clearWorld());
    }

    @SubscribeEvent public static void unload(WorldEvent.Unload event) {
        if (event.getWorld().isRemote) clearWorld();
    }

    private static void stopWorldVoices() {
        if (worldCurrent != null) Minecraft.getMinecraft().getSoundHandler().stopSound(worldCurrent);
        worldCurrent = null;
        WORLD_VOICES.clear();
    }

    private static void clearWorld() {
        WORLD_EFFECTS.clear();
        stopWorldVoices();
    }

    static void clearWorld(BlockPos pos) {
        WORLD_EFFECTS.removeIf(e -> pos.equals(e.pos()));
        WORLD_VOICES.removeIf(v -> pos.equals(v.pos()));
    }

    void receive(TableScreen screen, TableView before, TableView after) {
        settings = screen.renderer.controller.settings;
        BlockPos pos = screen.renderer.controller.pos;
        clearWorld(pos);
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
        playEffect(name, pos, (float) settings.effectsVolume);
    }

    private static void playEffect(String name, BlockPos pos, float volume) {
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
