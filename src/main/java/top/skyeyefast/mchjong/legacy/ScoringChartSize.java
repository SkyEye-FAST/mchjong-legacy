package top.skyeyefast.mchjong.legacy;

/** Supported wall sizes for the Riichi mahjong scoring chart, all sharing one wooden frame. */
enum ScoringChartSize {
    COMPACT("2x1", 2, 1),
    MEDIUM("2x2", 2, 2),
    STANDARD("3x2", 3, 2),
    LARGE("4x3", 4, 3);

    private final String serializedName;
    private final int width;
    private final int height;

    ScoringChartSize(String serializedName, int width, int height) {
        this.serializedName = serializedName;
        this.width = width;
        this.height = height;
    }

    int width() { return width; }
    int height() { return height; }
    String serializedName() { return serializedName; }

    ScoringChartSize next() {
        var all = values();
        return all[(ordinal() + 1) % all.length];
    }

    static ScoringChartSize byName(String name) {
        for (var candidate : values()) {
            if (candidate.serializedName.equals(name)) return candidate;
        }
        return STANDARD;
    }

    static ScoringChartSize byOrdinal(int ordinal) {
        var all = values();
        return ordinal >= 0 && ordinal < all.length ? all[ordinal] : STANDARD;
    }
}
