package top.skyeyefast.mchjong.legacy;

import java.util.EnumSet;
import java.util.Locale;
import net.minecraftforge.common.config.Configuration;
import net.minecraftforge.fml.common.Loader;
import top.skyeyefast.mchjong.engine.Tile;

final class TableSettings {
    enum Information {
        SEAT_CARDS, ROUND_STATUS,
        RULES, ROUND, REMAINING, DEPOSITS, TURN, DORA, FOCUS,
        NAMES, WINDS, ROLES, POINTS, RANKS, STATUS, MELDS, RESULTS, EXPLANATION_MARKS;

        String key() { return name().toLowerCase(Locale.ROOT); }
    }

    enum GuideLines { ALWAYS, HOVER, OFF }

    final EnumSet<Information> hidden = EnumSet.noneOf(Information.class);
    boolean doubleClick, notation;
    GuideLines guideLines = GuideLines.HOVER;
    boolean actionTiles = true, highlightTiles = true, highlightMatching = true, animations = true, autoSeat = true;
    boolean recommendPatchouli = true;
    private static volatile boolean cacheInitialized;
    private static volatile boolean cachedNotation;
    private static volatile boolean cachedAnimations = true;
    private static volatile boolean cachedVoices = true;
    private static volatile double cachedEffectsVolume = .7;
    private static volatile double cachedVoiceVolume = .8;
    private static volatile String cachedVoicePreset = VoicePresets.DEFAULT;

    private static void ensureCache() {
        if (!cacheInitialized) new TableSettings();
    }

    static boolean notationPreference() { ensureCache(); return cachedNotation; }
    static boolean cachedAnimations() { ensureCache(); return cachedAnimations; }
    static boolean cachedVoices() { ensureCache(); return cachedVoices; }
    static double cachedEffectsVolume() { ensureCache(); return cachedEffectsVolume; }
    static double cachedVoiceVolume() { ensureCache(); return cachedVoiceVolume; }
    static String cachedVoicePreset() { ensureCache(); return cachedVoicePreset; }

    private void updateCache() {
        cachedNotation = notation;
        cachedAnimations = animations;
        cachedVoices = voices;
        cachedEffectsVolume = effectsVolume;
        cachedVoiceVolume = voiceVolume;
        cachedVoicePreset = voicePreset;
        cacheInitialized = true;
    }

    boolean show(Information key) {
        return key == Information.REMAINING && !showRiver || !hidden.contains(key);
    }

    boolean matches(int tile, int hovered) {
        return highlightMatching && tile >= 0 && hovered >= 0 && !Tile.isFlower(tile) && !Tile.isFlower(hovered)
            && Tile.kind(tile) == Tile.kind(hovered);
    }

    boolean showRemainingWithoutHeader() {
        return !showRiver || (show(Information.REMAINING) && !show(Information.ROUND) && !show(Information.ROUND_STATUS));
    }

    public static final double MIN_CAMERA_DISTANCE = 1.6;
    public static final double MAX_CAMERA_DISTANCE = 2.8;
    public static final double MIN_CAMERA_HEIGHT = 1.35;
    public static final double MAX_CAMERA_HEIGHT = 2.5;
    public static final double CAMERA_TARGET_Z = .20;
    public double cameraDistance = TableGeometry.STOOL_DISTANCE;
    public double cameraHeight = 2.10;
    boolean showRiver = true, faceViewer;
    double effectsVolume = .7, voiceVolume = .8;
    boolean countdownSounds = true, voices = true;
    String voicePreset = VoicePresets.DEFAULT;
    String facePreset = VoicePresets.DEFAULT, backPreset = VoicePresets.DEFAULT, stickPreset = VoicePresets.DEFAULT;

    private final Configuration config = new Configuration(new java.io.File(Loader.instance().getConfigDir(), "mchjong/client.cfg"));

    TableSettings() {
        config.load();
        for (var info : Information.values()) if (!config.get("information", info.key(), true).getBoolean()) hidden.add(info);
        doubleClick = config.get("controls", "discardMode", "SINGLE_CLICK").getString().equals("DOUBLE_CLICK");
        notation = config.get("controls", "tileLabels", "NAME").getString().equals("MPSZ");
        try {
            guideLines = GuideLines.valueOf(config.get("controls", "guideLines", "HOVER").getString());
        } catch (IllegalArgumentException invalid) {
            guideLines = GuideLines.HOVER;
        }
        actionTiles = config.get("controls", "actionTiles", true).getBoolean();
        highlightTiles = config.get("controls", "highlightTiles", true).getBoolean();
        highlightMatching = config.get("controls", "highlightMatching", true).getBoolean();
        animations = config.get("controls", "animations", true).getBoolean();
        autoSeat = config.get("controls", "autoSeat", true).getBoolean();
        recommendPatchouli = config.get("general", "recommendPatchouli", true).getBoolean();
        cameraDistance = Math.clamp(config.get("view", "cameraDistance", 2.0).getDouble(), MIN_CAMERA_DISTANCE, MAX_CAMERA_DISTANCE);
        cameraHeight = Math.clamp(config.get("view", "cameraHeight", 2.10).getDouble(), MIN_CAMERA_HEIGHT, MAX_CAMERA_HEIGHT);
        showRiver = config.get("view", "showRiver", true).getBoolean();
        faceViewer = config.get("view", "panelText", "SEATS").getString().equals("VIEWER");
        effectsVolume = volume("effectsVolume", .7);
        voiceVolume = volume("voiceVolume", .8);
        countdownSounds = config.get("audio", "countdownSounds", true).getBoolean();
        voices = !"OFF".equals(config.get("audio", "voiceSource", "SELECTED").getString());
        voicePreset = config.get("audio", "voicePreset", VoicePresets.DEFAULT).getString();
        facePreset = config.get("appearance", "facePreset", VoicePresets.DEFAULT).getString();
        backPreset = config.get("appearance", "backPreset", VoicePresets.DEFAULT).getString();
        stickPreset = config.get("appearance", "stickPreset", VoicePresets.DEFAULT).getString();
        updateCache();
    }

    private double volume(String key, double fallback) {
        double value = config.get("audio", key, fallback).getDouble();
        return Double.isFinite(value) ? Math.clamp(value, 0, 1) : fallback;
    }

    boolean save() {
        updateCache();
        for (var info : Information.values()) config.get("information", info.key(), true).set(!hidden.contains(info));
        config.get("controls", "discardMode", "SINGLE_CLICK").set(doubleClick ? "DOUBLE_CLICK" : "SINGLE_CLICK");
        config.get("controls", "tileLabels", "NAME").set(notation ? "MPSZ" : "NAME");
        config.get("controls", "guideLines", "HOVER").set(guideLines.name());
        config.get("controls", "actionTiles", true).set(actionTiles);
        config.get("controls", "highlightTiles", true).set(highlightTiles);
        config.get("controls", "highlightMatching", true).set(highlightMatching);
        config.get("controls", "animations", true).set(animations);
        config.get("controls", "autoSeat", true).set(autoSeat);
        config.get("general", "recommendPatchouli", true).set(recommendPatchouli);
        config.get("view", "cameraDistance", 2.0).set(cameraDistance);
        config.get("view", "cameraHeight", 2.10).set(cameraHeight);
        config.get("view", "showRiver", true).set(showRiver);
        config.get("view", "panelText", "SEATS").set(faceViewer ? "VIEWER" : "SEATS");
        config.get("audio", "effectsVolume", .7).set(effectsVolume);
        config.get("audio", "voiceVolume", .8).set(voiceVolume);
        config.get("audio", "countdownSounds", true).set(countdownSounds);
        config.get("audio", "voiceSource", "SELECTED").set(voices ? "SELECTED" : "OFF");
        config.get("audio", "voicePreset", VoicePresets.DEFAULT).set(voicePreset);
        config.get("appearance", "facePreset", VoicePresets.DEFAULT).set(facePreset);
        config.get("appearance", "backPreset", VoicePresets.DEFAULT).set(backPreset);
        config.get("appearance", "stickPreset", VoicePresets.DEFAULT).set(stickPreset);
        try {
            java.io.File file = config.getConfigFile();
            if (file != null && file.getParentFile() != null && !file.getParentFile().exists()
                && !file.getParentFile().mkdirs()) return false;
            config.save();
            return file != null && file.exists() && file.canWrite();
        } catch (RuntimeException failure) {
            org.apache.logging.log4j.LogManager.getLogger("mchjong").error("Cannot save table settings", failure);
            return false;
        }
    }

    public float cameraPitch() {
        return (float) Math.toDegrees(Math.atan2(cameraHeight - TableGeometry.FELT_Y,
            cameraDistance - CAMERA_TARGET_Z));
    }

    /** Fit the near playing-surface corners at the reset angle, independently of free looking. */
    public double cameraFov(double requested, double aspectRatio) {
        double pitch = Math.toRadians(cameraPitch());
        double tileTop = TableGeometry.FELT_Y + TileDimensions.LARGE.height();
        double nearestDepth = (cameraDistance - TableGeometry.FELT_HALF_WIDTH) * Math.cos(pitch)
            + (cameraHeight - tileTop) * Math.sin(pitch);
        // Leave 2.5% of the viewport on each side of the complete tile envelopes.
        double required = Math.toDegrees(2 * Math.atan(TableGeometry.FELT_HALF_WIDTH
            / (nearestDepth * aspectRatio * .95)));
        return Math.max(requested, required);
    }

}
