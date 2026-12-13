package top.skyeyefast.mchjong.legacy;

final class TableSettings {
    public static final double MIN_CAMERA_DISTANCE = 1.6;
    public static final double MAX_CAMERA_DISTANCE = 2.8;
    public static final double MIN_CAMERA_HEIGHT = 1.35;
    public static final double MAX_CAMERA_HEIGHT = 2.5;
    public static final double CAMERA_TARGET_Z = .20;
    public double cameraDistance = TableGeometry.STOOL_DISTANCE;
    public double cameraHeight = 2.10;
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
