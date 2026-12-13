package top.skyeyefast.mchjong.legacy;

import net.minecraft.util.math.Vec3d;

final class TableGeometry {
    static final double FELT_Y = 15 / 16.0, FELT_HALF_WIDTH = 21 / 16.0, STOOL_DISTANCE = 2;
    static float yaw(int seat) { return 180 - seat * 90; }

    static Vec3d orient(double x, double y, double z, int seat) {
        return switch (seat & 3) {
            case 1 -> new Vec3d(z, y, -x);
            case 2 -> new Vec3d(-x, y, -z);
            case 3 -> new Vec3d(-z, y, x);
            default -> new Vec3d(x, y, z);
        };
    }
}
