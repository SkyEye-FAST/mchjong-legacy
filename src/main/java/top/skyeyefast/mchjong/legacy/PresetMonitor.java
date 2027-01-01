package top.skyeyefast.mchjong.legacy;

import java.io.IOException;
import top.skyeyefast.mchjong.config.PresetDirectory;

/** Loads preset archives again when they change, and at growing intervals while they cannot be read. */
final class PresetMonitor {
    interface Source<T> { T get() throws IOException; }

    private final Source<PresetDirectory> source;
    private PresetDirectory directory;
    private int retryDelay, retryWait;

    PresetMonitor(Source<PresetDirectory> source) { this.source = source; }

    /** Returns null while there is nothing new. Only the first failure of the same archives is thrown. */
    <T> T poll(Source<T> loader) throws IOException {
        boolean changed = directory == null;
        if (changed) directory = source.get();
        else changed = directory.changed();
        if (!changed && (retryWait == 0 || --retryWait > 0)) return null;
        directory.markApplied();
        retryWait = 0;
        try {
            return loader.get();
        } catch (IOException | RuntimeException failure) {
            // Another program may still hold an archive.
            retryDelay = retryWait = changed ? 1 : Math.min(2 * retryDelay, 60);
            if (changed) throw failure;
            return null;
        }
    }
}
