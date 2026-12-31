package top.skyeyefast.mchjong.legacy;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import top.skyeyefast.mchjong.config.PresetArchives;

/** The advertised length, chunk order and digest must all agree before any ZIP parser sees bytes. */
final class VoiceTransfer {
    final PresetNetwork.Notice notice;
    private final ByteArrayOutputStream received = new ByteArrayOutputStream(PresetNetwork.CHUNK);
    private int next;

    VoiceTransfer(PresetNetwork.Notice notice) {
        if (notice.size < 1 || notice.size > PresetArchives.MAX_ARCHIVE_BYTES || !notice.hash.matches("[0-9a-f]{64}"))
            throw new IllegalArgumentException("Invalid preset manifest");
        this.notice = notice;
    }

    boolean append(PresetNetwork.Part part) throws IOException {
        int length = Math.min(notice.size - received.size(), PresetNetwork.CHUNK);
        if (!notice.generation.equals(part.generation) || part.index != next || length < 1 || part.bytes.length != length)
            throw new IOException("Invalid preset chunk");
        received.writeBytes(part.bytes);
        next++;
        return received.size() == notice.size;
    }

    record Finished(byte[] raw, PresetArchives.Collection files) {}

    Finished finishWithBytes() throws IOException {
        if (received.size() != notice.size) throw new IOException("Incomplete preset download");
        byte[] bytes = received.toByteArray();
        if (!PresetArchives.sha256(bytes).equals(notice.hash)) throw new IOException("Mismatched preset archive digest");
        return new Finished(bytes, PresetFiles.read(bytes, notice.kind));
    }

    PresetArchives.Collection finish() throws IOException {
        return finishWithBytes().files();
    }
}
