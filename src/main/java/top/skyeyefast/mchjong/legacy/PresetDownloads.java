package top.skyeyefast.mchjong.legacy;

import java.io.IOException;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import top.skyeyefast.mchjong.config.PresetArchives;
import top.skyeyefast.mchjong.config.PresetArchives.Kind;

/** One connection's automatic, independently ordered server preset downloads and disk-cache installs. */
final class PresetDownloads {
    private static final class Family {
        final PresetNetwork.Notice notice;
        final Map<String, String> players = new HashMap<>();
        VoiceTransfer transfer;
        PresetArchives.Collection installed;
        Family(PresetNetwork.Notice notice) {
            this.notice = notice;
            transfer = new VoiceTransfer(notice);
        }
    }

    private final Map<Kind, Family> families = new EnumMap<>(Kind.class);
    private long zipped, unzipped;

    void clear() {
        families.clear();
        zipped = unzipped = 0;
    }

    boolean offer(PresetNetwork.Notice notice) {
        if (notice.size <= 0 || notice.size > PresetArchives.MAX_ARCHIVE_BYTES
            || !PresetCache.validHash(notice.hash)
            || families.containsKey(notice.kind) || find(notice.generation) != null
            || zipped + notice.size > PresetNetwork.TOTAL_LIMIT) return false;
        families.put(notice.kind, new Family(notice));
        zipped += notice.size;
        return true;
    }

    boolean needsTransfer(PresetNetwork.Notice notice) {
        var family = families.get(notice.kind);
        return family != null && family.notice == notice && family.installed == null && family.transfer != null;
    }

    boolean installCached(PresetNetwork.Notice notice, PresetArchives.Collection files) {
        var family = families.get(notice.kind);
        if (family == null || family.notice != notice || family.installed != null) return false;
        long bytes = PresetFiles.bytes(files);
        if (unzipped + bytes > PresetNetwork.TOTAL_LIMIT) return false;
        unzipped += bytes;
        family.transfer = null;
        family.installed = files;
        return true;
    }

    private Family find(UUID generation) {
        for (var family : families.values()) if (family.notice.generation.equals(generation)) return family;
        return null;
    }

    void choice(PresetNetwork.Notice notice) {
        var family = find(notice.generation);
        if (family == null || family.notice.kind != Kind.VOICE && family.notice.kind != Kind.STICK) return;
        if (VoicePresets.DEFAULT.equals(notice.preset)) family.players.remove(notice.player);
        else if (family.players.size() < 4096 || family.players.containsKey(notice.player))
            family.players.put(notice.player, notice.preset);
    }

    String forPlayer(Kind kind, String name) {
        var family = families.get(kind);
        return family == null || family.installed == null ? null : family.players.get(name);
    }

    VoiceTransfer accept(PresetNetwork.Part part) throws IOException {
        var family = find(part.generation);
        if (family == null || family.transfer == null) return null;
        var current = family.transfer;
        try {
            if (!current.append(part)) return null;
        } catch (IOException failure) {
            family.transfer = null;
            throw failure;
        }
        family.transfer = null;
        return current;
    }

    boolean install(VoiceTransfer transfer, PresetArchives.Collection files) {
        var family = families.get(transfer.notice.kind);
        if (family == null || family.notice != transfer.notice || family.installed != null) return false;
        long bytes = PresetFiles.bytes(files);
        if (unzipped + bytes > PresetNetwork.TOTAL_LIMIT) return false;
        unzipped += bytes;
        family.installed = files;
        return true;
    }

    UUID installed(Kind kind) {
        var family = families.get(kind);
        return family == null || family.installed == null ? null : family.notice.generation;
    }
}
