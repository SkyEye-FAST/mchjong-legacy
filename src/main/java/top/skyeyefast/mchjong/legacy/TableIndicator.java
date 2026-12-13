package top.skyeyefast.mchjong.legacy;

final class TableIndicator {
    private TableIndicator() {}
    public static final float CONSOLE_HEIGHT = .039f;
    static final double HALF_WIDTH = .265;
    static boolean overlapsConsole(double cellX, double cellZ, TileDimensions dimensions,
                                   double maxYawDegrees, double jitter, double margin) {
        double maxAngle = Math.toRadians(maxYawDegrees);
        double w = dimensions.width(), h = dimensions.height();
        double ax = Math.min(maxAngle, Math.atan2(h, w));
        double az = Math.min(maxAngle, Math.atan2(w, h));
        double halfX = (w * Math.cos(ax) + h * Math.sin(ax)) / 2;
        double halfZ = (w * Math.sin(az) + h * Math.cos(az)) / 2;
        return Math.abs(cellX) < HALF_WIDTH + halfX + jitter + margin
            && Math.abs(cellZ) < HALF_WIDTH + halfZ + jitter + margin;
    }

}
