package top.skyeyefast.mchjong.legacy;

import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.Vec3d;

final class TableGeometry {
    static final double FELT_Y = 15 / 16.0, FELT_HALF_WIDTH = 21 / 16.0, STOOL_DISTANCE = 2;
    static final double OUTER_HALF_WIDTH = FELT_HALF_WIDTH + 2 / 16.0;
    static final AxisAlignedBB STICK_DRAWER = new AxisAlignedBB(
        -.48, .65, FELT_HALF_WIDTH + .03, .48, .835, OUTER_HALF_WIDTH);
    static float yaw(int seat) { return 180 - seat * 90; }

    static Vec3d orient(double x, double y, double z, int seat) {
        return switch (seat & 3) {
            case 1 -> new Vec3d(z, y, -x);
            case 2 -> new Vec3d(-x, y, -z);
            case 3 -> new Vec3d(-z, y, x);
            default -> new Vec3d(x, y, z);
        };
    }

    static AxisAlignedBB drawerBounds(int side) {
        var a = orient(STICK_DRAWER.minX, STICK_DRAWER.minY, STICK_DRAWER.minZ, side);
        var b = orient(STICK_DRAWER.maxX, STICK_DRAWER.maxY, STICK_DRAWER.maxZ, side);
        return new AxisAlignedBB(a.x, a.y, a.z, b.x, b.y, b.z);
    }

    /** Returns the physical drawer side at a table-relative point, or -1 outside every drawer. */
    static int drawerSide(Vec3d relative) {
        for (int side = 0; side < 4; side++) {
            if (drawerBounds(side).grow(.002).contains(relative)) return side;
        }
        return -1;
    }
}
