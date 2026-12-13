package top.skyeyefast.mchjong.legacy;

/** Controls used by the audio page in both in-table and standalone settings. */
interface SettingsHost {
    TableSettings settings();
    TableAudio audio();
    boolean target(int x, int y, int w, int h, Runnable click);
    /** The scaled GUI y coordinate, or -1 when this row is on another page. */
    int row(int index);
    void option(int index, String key, String value, Boolean checked, Runnable change);
    void clearTargets();
}
