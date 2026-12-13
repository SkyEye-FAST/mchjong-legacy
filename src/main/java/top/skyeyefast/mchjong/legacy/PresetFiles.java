package top.skyeyefast.mchjong.legacy;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;
import net.minecraft.util.ResourceLocation;
import top.skyeyefast.mchjong.config.BuiltinPresets;
import top.skyeyefast.mchjong.config.PresetArchives;
import top.skyeyefast.mchjong.config.PresetArchives.Collection;
import top.skyeyefast.mchjong.config.PresetArchives.Kind;
import top.skyeyefast.mchjong.item.TileFacePreset;

/** Shared by the server's published collection and the client's local-only preset folders. */
public final class PresetFiles {
    private PresetFiles() {}

    /** 1.12 silently normalizes IDs, so apply the modern validation before constructing one. */
    public static ResourceLocation id(String namespace, String path) {
        if (namespace.length() + path.length() > 127 || !namespace.matches("[a-z0-9_.-]+")
            || !path.matches("[a-z0-9_.-]+") || namespace.equals(".") || path.equals(".")
            || namespace.equals("..") || path.equals("..")) throw new IllegalArgumentException("Invalid preset ID");
        return new ResourceLocation(namespace, path);
    }

    static Collection read(byte[] bytes, Kind kind) throws IOException {
        if (bytes.length < 1 || bytes.length > PresetArchives.MAX_ARCHIVE_BYTES) throw new IOException("Invalid preset size");
        var loaded = PresetArchives.read(new ByteArrayInputStream(bytes), kind);
        if (loaded.voices().containsKey(BuiltinPresets.DEFAULT)
            || loaded.faces().containsKey(new TileFacePreset(BuiltinPresets.DEFAULT))) throw new IOException("Reserved preset ID");
        if (loaded.voices().isEmpty() && loaded.faces().isEmpty() && loaded.backs().isEmpty() && loaded.sticks().isEmpty())
            throw new IOException("Empty preset archive");
        // PresetArchives bounds PNG dimensions. Decode once on the worker so corrupt data never
        // reaches a texture upload, and don't let ImageIO create cache files for network content.
        for (var face : loaded.faces().values()) for (byte[] png : face.tiles().values()) validateImage(png);
        for (var back : loaded.backs().values()) validateImage(back.image());
        for (var stick : loaded.sticks().values()) validateImage(stick.image());
        return loaded;
    }

    private static void validateImage(byte[] png) throws IOException {
        var header = ByteBuffer.wrap(png);
        if (png.length < 33 || header.getInt(8) != 13 || header.getInt(12) != 0x49484452)
            throw new IOException("Missing PNG header");
        var reader = ImageIO.getImageReadersByFormatName("png").next();
        try (var input = new MemoryCacheImageInputStream(new ByteArrayInputStream(png))) {
            reader.setInput(input, true, true);
            if (reader.getWidth(0) != header.getInt(16) || reader.getHeight(0) != header.getInt(20))
                throw new IOException("Unexpected PNG dimensions");
            reader.read(0).flush();
        } finally {
            reader.dispose();
        }
    }

    static Collection load(Path root, Kind kind) throws IOException {
        var directory = root.resolve(kind.directory());
        Files.createDirectories(directory);
        var voices = new HashMap<ResourceLocation, PresetArchives.Voice>();
        var faces = new HashMap<TileFacePreset, PresetArchives.Images>();
        var backs = new HashMap<ResourceLocation, PresetArchives.Back>();
        var sticks = new HashMap<ResourceLocation, PresetArchives.Stick>();
        long compressed = 0, unpacked = 0;
        try (var paths = Files.list(directory)) {
            var files = paths.filter(p -> p.getFileName().toString().endsWith(".zip")).limit(65).toList();
            if (files.size() > 64) throw new IOException("Too many preset archives");
            for (var path : files) {
                if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)
                    || (compressed += Files.size(path)) > PresetArchives.MAX_ARCHIVE_BYTES)
                    throw new IOException("Invalid or oversized preset collection");
                Collection next;
                try (var in = Files.newInputStream(path, LinkOption.NOFOLLOW_LINKS)) {
                    next = read(in.readNBytes(PresetArchives.MAX_ARCHIVE_BYTES + 1), kind);
                }
                unpacked += bytes(next);
                if (unpacked > PresetArchives.MAX_ARCHIVE_BYTES) throw new IOException("Too much unpacked preset data");
                merge(voices, next.voices());
                merge(faces, next.faces());
                merge(backs, next.backs());
                merge(sticks, next.sticks());
            }
        }
        return new Collection(Map.copyOf(faces), Map.copyOf(backs), Map.copyOf(sticks), Map.copyOf(voices));
    }

    static long bytes(Collection files) {
        long n = 0;
        for (var voice : files.voices().values()) for (var clip : voice.recordings().values()) n += clip.length;
        for (var face : files.faces().values()) for (var image : face.tiles().values()) n += image.length;
        for (var back : files.backs().values()) n += back.image().length;
        for (var stick : files.sticks().values()) n += stick.image().length;
        return n;
    }

    private static <K, V> void merge(Map<K, V> target, Map<K, V> source) throws IOException {
        for (var entry : source.entrySet())
            if (target.putIfAbsent(entry.getKey(), entry.getValue()) != null) throw new IOException("Duplicate preset ID");
    }
}
