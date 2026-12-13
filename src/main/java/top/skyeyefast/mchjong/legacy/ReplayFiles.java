package top.skyeyefast.mchjong.legacy;

import com.google.gson.GsonBuilder;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.Executors;
import top.skyeyefast.mchjong.engine.ReplayCodec;
import top.skyeyefast.mchjong.engine.ReplayMatch;
import top.skyeyefast.mchjong.engine.TenhouReplay;
import top.skyeyefast.mchjong.replay.ReplayStore;

/** Local replay files are client-only. No names, paths or search terms are sent to the server. */
final class ReplayFiles {
    private static final int PAGE_SIZE = 12;
    private static final java.util.concurrent.Executor WORKER = Executors.newSingleThreadExecutor(
        Thread.ofPlatform().daemon().name("MChjong local replays").factory());

    private ReplayFiles() {}

    interface Task<T> { T run() throws IOException; }

    static <T> CompletableFuture<T> submit(Task<T> task) {
        return CompletableFuture.supplyAsync(() -> {
            try { return task.run(); }
            catch (IOException failure) { throw new CompletionException(failure); }
        }, WORKER);
    }

    record Entry(Path file, ReplayMatch.Header header) {}
    record Page(ReplayMatch.Index index, List<Entry> entries) {}
    record Catalog(List<Entry> files, int skipped) {
        Page page(int page, String search, boolean oldest, String variant, ReplayMatch.CompletionFilter completion) {
            String query = search.strip().toLowerCase(Locale.ROOT);
            Comparator<Entry> order = Comparator.comparingLong(entry -> entry.header().updatedAt());
            if (!oldest) order = order.reversed();
            var matches = files.stream().filter(entry -> {
                var header = entry.header();
                if (!variant.isEmpty() && !header.variant().key().equals(variant)) return false;
                if (completion == ReplayMatch.CompletionFilter.FINISHED && !header.complete()) return false;
                if (completion == ReplayMatch.CompletionFilter.ONGOING && header.complete()) return false;
                return query.isEmpty() || header.id().toString().contains(query)
                    || header.names().stream().anyMatch(name -> name.toLowerCase(Locale.ROOT).contains(query));
            }).sorted(order.thenComparing(entry -> entry.header().id()).thenComparing(Entry::file)).toList();
            page = Math.clamp(page, 0, Math.min(100_000, Math.max(0, (matches.size() - 1) / PAGE_SIZE)));
            int start = page * PAGE_SIZE, end = Math.min(start + PAGE_SIZE, matches.size());
            var entries = List.copyOf(matches.subList(start, end));
            return new Page(new ReplayMatch.Index(page, search, oldest, entries.stream().map(Entry::header).toList(),
                end < matches.size(), variant, completion), entries);
        }
    }

    static Path directory(Path gameDirectory) { return gameDirectory.resolve("replays/mchjong"); }

    static Catalog scan(Path directory) throws IOException {
        if (Files.notExists(directory)) return new Catalog(List.of(), 0);
        var found = new ArrayList<Entry>();
        int skipped = 0;
        try (var files = Files.newDirectoryStream(directory, "*.json")) {
            for (var file : files) {
                if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) continue;
                if (file.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".tenhou.json")) {
                    skipped++;
                    continue;
                }
                try { found.add(new Entry(file, read(file).header())); }
                catch (IOException | RuntimeException invalid) { skipped++; }
            }
        }
        return new Catalog(List.copyOf(found), skipped);
    }

    private static ReplayMatch read(Path file) throws IOException {
        if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS) || Files.size(file) > ReplayStore.MAX_BYTES)
            throw new IOException("Invalid replay file size");
        try (var stream = Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS)) {
            var bytes = stream.readNBytes(ReplayStore.MAX_BYTES + 1);
            if (bytes.length > ReplayStore.MAX_BYTES) throw new IOException("Replay file too large");
            return decode(StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString());
        }
    }

    private static ReplayMatch decode(String json) throws IOException {
        try {
            var match = ReplayCodec.decode(json, ReplayMatch.class);
            if (match == null || match.handCount() == 0) throw new IOException("Empty replay");
            return match;
        } catch (RuntimeException invalid) {
            throw new IOException("Invalid replay", invalid);
        }
    }

    static ReplayMatch open(Entry entry) throws IOException {
        ReplayMatch match = read(entry.file());
        if (!entry.header().equals(match.header())) throw new IOException("Replay changed since directory scan");
        ReplayCodec.validate(match);
        return match;
    }

    static ReplayMatch received(String json) throws IOException {
        ReplayMatch match = decode(json);
        ReplayCodec.validate(match);
        return match;
    }

    static Path export(Path directory, ReplayMatch match, boolean tenhou) throws IOException {
        var path = directory.resolve(match.id() + (tenhou ? ".tenhou.json" : ".json"));
        String json = tenhou
            ? new GsonBuilder().disableHtmlEscaping().create().toJson(TenhouReplay.export(match))
            : ReplayCodec.encode(match);
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        if (bytes.length > ReplayStore.MAX_BYTES) throw new IOException("Replay file too large");
        ReplayStore.atomicWrite(path, bytes);
        return path.toAbsolutePath();
    }
}
