package top.skyeyefast.mchjong.legacy;

/** One camera for the immersive cloth, tiles, shadows and animation anchors. */
final class TableProjection {
    record Point(float x, float y) {}
    private TableProjection() {}

    /** The table's center on the canvas. */
    static final int CENTER_Y = 318;
    /** The table is drawn slightly smaller than the canvas so the edges keep room for the toggles and portraits. */
    static final double ZOOM = .86;

    static Point project(double x, double z, double height) {
        double scale = ZOOM * scale(z, height);
        return new Point((float) (640 + x * scale), (float) (CENTER_Y + (.72 * z - .694 * height) * scale));
    }

    static double scale(double z, double height) { return 1 / (1 - (.694 * z + .72 * height) / 1500); }

    /**
     * Squared distance from the camera. Unlike the depth along the view, it orders faces that differ only across it,
     * such as the layers of a standing side tile.
     */
    static double distanceSquared(double x, double z, double height) {
        double along = 1500 - (.694 * z + .72 * height), across = .72 * z - .694 * height;
        return x * x + across * across + along * along;
    }

    /** Vertical displacement at the near rail, in units of its horizontal scale. */
    static double railY(double rail, double z, double height) {
        return (project(0, rail + z, height).y() - project(0, rail, 0).y()) / (ZOOM * scale(rail, 0));
    }
    static Point seat(int side, double x, double z, double height) {
        return switch (side) {
            case 1 -> project(z, -x, height);
            case 2 -> project(-x, -z, height);
            case 3 -> project(-z, x, height);
            default -> project(x, z, height);
        };
    }
}
