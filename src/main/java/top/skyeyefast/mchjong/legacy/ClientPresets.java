package top.skyeyefast.mchjong.legacy;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.TextureUtil;
import net.minecraft.client.resources.I18n;
import net.minecraft.client.resources.IResourceManager;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.fml.common.Loader;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import net.minecraftforge.fml.relauncher.Side;
import org.apache.logging.log4j.LogManager;
import top.skyeyefast.mchjong.config.BuiltinPresets;
import top.skyeyefast.mchjong.config.PresetArchives;
import top.skyeyefast.mchjong.config.PresetArchives.Kind;
import top.skyeyefast.mchjong.config.PresetDirectory;

/** Local cosmetic overrides don't change the equipment ID, metadata or the server's view. */
@Mod.EventBusSubscriber(modid = MchjongLegacy.ID, value = Side.CLIENT)
public final class ClientPresets {
    private static final Map<Kind, PresetDirectory> monitors = new EnumMap<>(Kind.class);
    private static final Map<Kind, PresetArchives.Collection> local = new EnumMap<>(Kind.class);
    private static final Map<Kind, PresetArchives.Collection> server = new EnumMap<>(Kind.class);
    private static final Map<String, TileFaces> faces = new LinkedHashMap<>();
    private static final Map<String, PresetArchives.Back> backs = new LinkedHashMap<>();
    private static final Map<String, PresetArchives.Stick> sticks = new LinkedHashMap<>();
    private static final Map<byte[], ResourceLocation> textures = new IdentityHashMap<>();
    private static CompletableFuture<Map<Kind, PresetArchives.Collection>> pending;
    private static int ticks;
    private static int revision;
    private static String face = VoicePresets.DEFAULT, back = VoicePresets.DEFAULT, stick = VoicePresets.DEFAULT;

    static int revision() { return revision; }

    private ClientPresets() {}

    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        if (ticks == 0) select(new TableSettings());
        if (pending != null && pending.isDone()) {
            var updates = pending.join();
            pending = null;
            updates.forEach(ClientPresets::install);
            if (!updates.isEmpty()) refresh();
        }
        if (ticks++ % 20 == 0 && pending == null) {
            var root = Loader.instance().getConfigDir().toPath().resolve("mchjong/presets");
            pending = CompletableFuture.supplyAsync(() -> scan(root));
        }
    }

    private static Map<Kind, PresetArchives.Collection> scan(Path root) {
        var result = new EnumMap<Kind, PresetArchives.Collection>(Kind.class);
        for (var kind : Kind.values()) {
            try {
                var monitor = monitors.get(kind);
                if (monitor == null) monitors.put(kind, monitor = new PresetDirectory(root, kind));
                else if (!monitor.changed()) continue;
                try {
                    result.put(kind, PresetFiles.load(root, kind));
                } finally {
                    monitor.markApplied();
                }
            } catch (IOException | RuntimeException failure) {
                LogManager.getLogger(MchjongLegacy.ID).warn("Cannot load {} presets; keeping prior collection", kind, failure);
            }
        }
        return result;
    }

    private static void install(Kind kind, PresetArchives.Collection archive) {
        local.put(kind, archive);
        if (kind == Kind.VOICE) VoicePresets.install(archive.voices(), false);
        else rebuild(kind);
        revision++;
    }

    static void remote(Kind kind, PresetArchives.Collection archive) {
        server.put(kind, archive);
        if (kind == Kind.VOICE) VoicePresets.install(archive.voices(), true);
        else {
            rebuild(kind);
            refresh();
        }
        revision++;
    }

    static void clearRemote() {
        if (server.isEmpty()) return;
        var removed = List.copyOf(server.keySet());
        server.clear();
        for (var kind : removed) {
            if (kind == Kind.VOICE) VoicePresets.install(Map.of(), true);
            else rebuild(kind);
        }
        revision++;
        refresh();
    }

    static boolean shared(Kind kind, String id) {
        var archive = server.get(kind);
        if (archive == null) return false;
        return contains(archive, kind, id);
    }

    static String source(Kind kind, String id) {
        if (shared(kind, id)) return "server";
        var archive = local.get(kind);
        return archive != null && contains(archive, kind, id) ? "local" : "builtin";
    }

    private static boolean contains(PresetArchives.Collection archive, Kind kind, String id) {
        return switch (kind) {
            case VOICE -> archive.voices().keySet().stream().anyMatch(key -> key.toString().equals(id));
            case FACE -> archive.faces().keySet().stream().anyMatch(key -> key.getSerializedName().equals(id));
            case BACK -> archive.backs().keySet().stream().anyMatch(key -> key.toString().equals(id));
            case STICK -> archive.sticks().keySet().stream().anyMatch(key -> key.toString().equals(id));
        };
    }

    private static void rebuild(Kind kind) {
        switch (kind) {
            case VOICE -> throw new IllegalArgumentException("Voice presets are not textures");
            case FACE -> {
                faces.values().forEach(TileFaces::release);
                faces.clear();
            }
            case BACK -> backs.clear();
            case STICK -> sticks.clear();
        }
        for (var source : List.of(local, server)) {
            var archive = source.get(kind);
            if (archive == null) continue;
            archive.faces().forEach((id, images) -> faces.put(id.getSerializedName(), new TileFaces(id.getSerializedName(), images)));
            archive.backs().forEach((id, image) -> backs.put(id.toString(), image));
            archive.sticks().forEach((id, shape) -> sticks.put(id.toString(), shape));
        }
        if (kind == Kind.BACK || kind == Kind.STICK) {
            textures.values().forEach(Minecraft.getMinecraft().getTextureManager()::deleteTexture);
            textures.clear();
        }
    }

    static void select(TableSettings settings) {
        face = settings.facePreset;
        back = settings.backPreset;
        stick = settings.stickPreset;
        refresh();
    }

    static void refresh() {
        var mc = Minecraft.getMinecraft();
        if (mc.world != null && mc.currentScreen instanceof TableScreen screen && screen.renderer.live()) screen.refreshBoard();
    }

    static TileFaces face(String id, TileFaces fallback) {
        var custom = faces.get(id);
        if (custom != null) return custom;
        for (var builtin : TileFaces.BUILTINS) if (builtin.id().equals(id)) return builtin;
        return fallback;
    }

    static TileFaces selectedFace(TileFaces fallback) {
        return face(face, faces.getOrDefault(fallback.id(), fallback));
    }

    static TileFaces nextReplayFace(TileFaces current) {
        var list = new ArrayList<>(choices(Kind.FACE));
        list.remove(VoicePresets.DEFAULT);
        return face(list.get((list.indexOf(current.id()) + 1) % list.size()), current);
    }

    static final List<String> BUILTIN_STICKS = List.of("mchjong:end_rod", "mchjong:ivory", "mchjong:red_lacquer", "mchjong:black_lacquer", "mchjong:jade");

    static boolean isBuiltinStick(String id) { return BUILTIN_STICKS.contains(id); }

    static List<String> choices(Kind kind) {
        var result = new java.util.LinkedHashSet<String>();
        result.add(VoicePresets.DEFAULT);
        switch (kind) {
            case FACE -> TileFaces.BUILTINS.forEach(set -> result.add(set.id()));
            case BACK -> BuiltinPresets.BACKS.forEach(id -> result.add(id.toString()));
            case STICK -> result.addAll(BUILTIN_STICKS);
            case VOICE -> { return VoicePresets.choices(); }
        }
        var custom = switch (kind) {
            case FACE -> faces;
            case STICK -> sticks;
            default -> backs;
        };
        custom.keySet().stream().sorted().forEach(result::add);
        return List.copyOf(result);
    }

    static String label(Kind kind, String id) {
        if (kind == Kind.VOICE) return VoicePresets.label(id);
        if (VoicePresets.DEFAULT.equals(id))
            return I18n.format(kind == Kind.STICK ? "preset.mchjong.default_stick" : "preset.mchjong.default_back");
        if (kind == Kind.FACE) {
            TileFaces set = face(id, null);
            return set == null ? id : set.label();
        }
        if (kind == Kind.BACK && backs.containsKey(id)) return backs.get(id).name();
        if (kind == Kind.STICK && sticks.containsKey(id)) return sticks.get(id).name();
        if (kind == Kind.STICK && "mchjong:end_rod".equals(id)) return net.minecraft.init.Blocks.END_ROD.getLocalizedName();
        if (!choices(kind).contains(id)) return id;
        return I18n.format(switch (id) {
            case "mchjong:diamond" -> "item.diamond.name";
            case "mchjong:creeper" -> "entity.Creeper.name";
            default -> "preset.mchjong." + (kind == Kind.STICK ? "stick." : "back.") + id.substring(8);
        });
    }

    static ResourceLocation backTexture(String id) {
        var image = backs.get(id);
        if (image != null) return texture(image.image());
        if (VoicePresets.DEFAULT.equals(id)) return new ResourceLocation("mchjong:textures/tile/back.png");
        for (var builtin : BuiltinPresets.BACKS) if (builtin.toString().equals(id))
            return new ResourceLocation("mchjong:textures/preset/back/" + builtin.getPath() + ".png");
        return new ResourceLocation("mchjong:textures/tile/back.png");
    }

    static boolean matchesSourceTab(Kind kind, String id, boolean localTab) {
        String src = source(kind, id);
        return localTab ? "local".equals(src) : !"local".equals(src);
    }

    static List<String> sourceTooltip(Kind kind, String id) {
        String line = label(kind, id);
        if ("builtin".equals(source(kind, id)))
            line += net.minecraft.util.text.TextFormatting.GRAY + I18n.format("preset.mchjong.source.builtin.annotation");
        return List.of(line, net.minecraft.util.text.TextFormatting.GRAY + id);
    }

    static ResourceLocation back(ResourceLocation fallback) {
        return back(null, fallback);
    }

    static ResourceLocation back(String tableBackPreset, ResourceLocation fallback) {
        String selected = !VoicePresets.DEFAULT.equals(back) ? back
            : tableBackPreset != null && !tableBackPreset.isEmpty() ? tableBackPreset : VoicePresets.DEFAULT;
        var image = backs.get(selected);
        if (image != null) return texture(image.image());
        if (VoicePresets.DEFAULT.equals(selected)) return fallback;
        for (var id : BuiltinPresets.BACKS) if (id.toString().equals(selected))
            return new ResourceLocation("mchjong:textures/preset/back/" + id.getPath() + ".png");
        return fallback;
    }

    record Stick(ResourceLocation texture, float length, float width, float height, boolean endRod) {
        Stick(ResourceLocation texture, float length, float width, float height) {
            this(texture, length, width, height, false);
        }
    }

    static Stick stick(boolean own) {
        return stick(own ? stick : VoicePresets.DEFAULT);
    }

    static Stick stick(String selected) {
        var custom = sticks.get(selected);
        if (custom != null) return new Stick(texture(custom.image()), custom.length(), custom.width(), custom.height(), false);
        if ("mchjong:end_rod".equals(selected))
            return new Stick(new ResourceLocation("minecraft:textures/blocks/end_rod.png"), 11.2f, .96f, .4f, true);
        var path = !selected.equals(VoicePresets.DEFAULT) && BUILTIN_STICKS.contains(selected)
            ? "preset/stick/" + selected.substring(8) : "item/riichi_stick";
        return new Stick(new ResourceLocation("mchjong:textures/" + path + ".png"), 11.2f, .96f, .4f, false);
    }

    private static ResourceLocation texture(byte[] image) {
        return textures.computeIfAbsent(image, _ -> {
            var location = new ResourceLocation("mchjong:dynamic/presets/" + PresetArchives.sha256(image));
            Minecraft.getMinecraft().getTextureManager().loadTexture(location, new AbstractTexture() {
                @Override public void loadTexture(IResourceManager resources) throws IOException {
                    var decoded = TextureUtil.readBufferedImage(new ByteArrayInputStream(image));
                    if (decoded == null) throw new IOException("Invalid preset texture");
                    TextureUtil.uploadTextureImageAllocate(getGlTextureId(), decoded, true, true);
                }
            });
            return location;
        });
    }
}
