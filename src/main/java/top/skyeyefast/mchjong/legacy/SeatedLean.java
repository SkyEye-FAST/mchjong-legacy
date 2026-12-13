package top.skyeyefast.mchjong.legacy;

import net.minecraft.util.math.Vec3d;

/** The viewer's standing tiles pivot about their bottom edge, never the spectators' physical tiles. */
final class SeatedLean {
    private SeatedLean() {}

    static Vec3d center(ChineseTableScene.Piece piece, float lean) {
        if (piece.flat() || lean == 0) return piece.position();
        double yaw = Math.toRadians(piece.yaw()), pitch = Math.toRadians(-lean);
        double half = piece.dimensions().height() / 2, z = half * Math.sin(pitch);
        return piece.position().add(z * Math.sin(yaw), half * (Math.cos(pitch) - 1), z * Math.cos(yaw));
    }

    static float pitch(ChineseTableScene.Piece piece, float lean) {
        return piece.flat() ? piece.pitch() : -lean;
    }

    /** Invert the same yaw and pitch used for drawing before intersecting the local tile box. */
    static Vec3d local(Vec3d point, ChineseTableScene.Piece piece, float lean) {
        var p = point.subtract(center(piece, lean));
        double yaw = Math.toRadians(piece.yaw()), pitch = Math.toRadians(pitch(piece, lean));
        double z = p.x * Math.sin(yaw) + p.z * Math.cos(yaw);
        return new Vec3d(p.x * Math.cos(yaw) - p.z * Math.sin(yaw),
            p.y * Math.cos(pitch) + z * Math.sin(pitch), z * Math.cos(pitch) - p.y * Math.sin(pitch));
    }
}
