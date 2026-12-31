package top.skyeyefast.mchjong.legacy;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.audio.ISound;
import net.minecraft.client.audio.PositionedSoundRecord;
import net.minecraft.client.audio.Sound;
import net.minecraft.client.audio.SoundEventAccessor;
import net.minecraft.client.audio.SoundHandler;
import net.minecraft.client.resources.I18n;
import net.minecraft.client.resources.IResourcePack;
import net.minecraft.client.resources.SimpleReloadableResourceManager;
import net.minecraft.client.resources.data.IMetadataSection;
import net.minecraft.client.resources.data.MetadataSerializer;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.SoundCategory;
import top.skyeyefast.mchjong.config.PresetArchives;

/** Local and opted-in server recordings use the normal mixer. Local files never leave this client. */
final class VoicePresets {
    static final String DEFAULT = "mchjong:default";
    private static final String DOMAIN = "mchjong_voice_presets";
    private record Choice(String label, Map<String, String> clips) {}
    private record Pack(Map<String, Choice> presets, Map<ResourceLocation, byte[]> audio) {}
    private static final Pack EMPTY = new Pack(Map.of(), Map.of());
    private static Pack local = EMPTY, server = EMPTY;
    private static List<String> choices = List.of(DEFAULT);
    private static SimpleReloadableResourceManager manager;

    private VoicePresets() {}

    static String label(String id) {
        var preset = server.presets().getOrDefault(id, local.presets().get(id));
        return preset == null ? I18n.format("preset.mchjong.default_voice") : preset.label();
    }

    static boolean hasChoices() { return choices.size() > 1; }
    static List<String> choices() { return choices; }

    static String next(String id) { return choices.get((Math.max(0, choices.indexOf(id)) + 1) % choices.size()); }

    static void install(Map<ResourceLocation, PresetArchives.Voice> voices, boolean remote) {
        var loaded = new HashMap<String, Choice>();
        var audio = new HashMap<ResourceLocation, byte[]>();
        for (var entry : voices.entrySet()) {
            var clips = new HashMap<String, String>();
            for (var clip : entry.getValue().recordings().entrySet()) {
                String key = PresetArchives.sha256(clip.getValue());
                audio.put(new ResourceLocation(DOMAIN, "sounds/" + key + ".ogg"), clip.getValue());
                clips.put(clip.getKey(), DOMAIN + ":" + key);
            }
            loaded.put(entry.getKey().toString(), new Choice(entry.getValue().name(), Map.copyOf(clips)));
        }
        var pack = voices.isEmpty() ? EMPTY : new Pack(Map.copyOf(loaded), Map.copyOf(audio));
        if (remote) server = pack;
        else local = pack;
        var all = new TreeMap<>(local.presets());
        all.putAll(server.presets());
        var ids = new ArrayList<String>();
        ids.add(DEFAULT);
        ids.addAll(all.keySet());
        choices = List.copyOf(ids);
        var files = new HashMap<>(local.audio());
        files.putAll(server.audio());
        RecordingPack.files = Map.copyOf(files);
        if (!files.isEmpty() && Minecraft.getMinecraft().getResourceManager() instanceof SimpleReloadableResourceManager resources) {
            if (resources != manager) {
                manager = resources;
                resources.registerReloadListener(_ -> mount(resources));
            } else mount(resources);
        }
    }

    private static void mount(SimpleReloadableResourceManager resources) {
        if (!RecordingPack.files.isEmpty() && !resources.getResourceDomains().contains(DOMAIN))
            resources.reloadResourcePack(new RecordingPack());
    }

    static ISound sound(String selected, String event, float volume) {
        return sound(selected, event, volume, null);
    }

    static ISound sound(String selected, String event, float volume, @javax.annotation.Nullable net.minecraft.util.math.BlockPos pos) {
        var id = new ResourceLocation(MchjongLegacy.ID, "voice." + event);
        var category = pos == null ? SoundCategory.MASTER : SoundCategory.BLOCKS;
        var attenuation = pos == null ? ISound.AttenuationType.NONE : ISound.AttenuationType.LINEAR;
        float sx = pos == null ? 0 : pos.getX() + .5f;
        float sy = pos == null ? 0 : pos.getY() + .94f;
        float sz = pos == null ? 0 : pos.getZ() + .5f;
        var preset = server.presets().getOrDefault(selected, local.presets().get(selected));
        if (preset == null) {
            var accessor = Minecraft.getMinecraft().getSoundHandler().getAccessor(id);
            if (accessor == null || accessor.getWeight() == 0) return null;
            return new PositionedSoundRecord(id, category, volume, 1, false, 0, attenuation, sx, sy, sz);
        }
        String clip = preset.clips().get(event);
        if (clip == null) return null;
        return new PositionedSoundRecord(id, category, volume, 1, false, 0, attenuation, sx, sy, sz) {
            @Override public SoundEventAccessor createAccessor(SoundHandler handler) {
                sound = new Sound(clip, 1, 1, 1, Sound.Type.FILE, false);
                // Preserve the subtitle from the original resource-pack event.
                return handler.getAccessor(id);
            }
        };
    }

    private static final class RecordingPack implements IResourcePack {
        private static volatile Map<ResourceLocation, byte[]> files = Map.of();

        @Override public Set<String> getResourceDomains() { return Set.of(DOMAIN); }
        @Override public String getPackName() { return "MChjong local voices"; }
        @Override public boolean resourceExists(ResourceLocation location) { return files.containsKey(location); }
        @Override public InputStream getInputStream(ResourceLocation location) throws IOException {
            var data = files.get(location);
            if (data == null) throw new FileNotFoundException(location.toString());
            return new ByteArrayInputStream(data);
        }
        @Override public <T extends IMetadataSection> T getPackMetadata(MetadataSerializer serializer, String section) {
            return null;
        }
        @Override public BufferedImage getPackImage() { return null; }
    }
}
