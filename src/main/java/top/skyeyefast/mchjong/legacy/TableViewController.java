package top.skyeyefast.mchjong.legacy;

import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityOtherPlayerMP;
import net.minecraft.entity.Entity;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import top.skyeyefast.mchjong.engine.Tile;

/** Client-only camera. The server player stays at the position that opened the container. */
final class TableViewController {
    final BlockPos pos;
    final TableSettings settings = TableSettings.get();
    final SeatedCameraState camera = settings.camera();
    /** The seat the camera was last set up for. */
    private static BlockPos seatedAt;
    private static int seatedSeat = -1;
    private final Minecraft client = Minecraft.getMinecraft();
    private EntityOtherPlayerMP eye;
    private Entity previous;
    private int seat = -1;
    private double fov = 70;
    private boolean immersive, dragging;
    private int dragDistance, lastX, lastY;

    TableViewController(BlockPos pos) { this.pos = pos; }

    boolean immersive() { return immersive; }
    float lean() { return active() ? Math.clamp(camera.pitch(), 0, 75) : 0; }
    boolean active() { return eye != null && client.getRenderViewEntity() == eye; }

    void toggle() {
        immersive = !immersive;
        release();
        sync();
    }

    void seat(int viewer) {
        if (seat != viewer) release();
        seat = viewer;
        if (viewer >= 0 && (viewer != seatedSeat || !pos.equals(seatedAt))) {
            seatedAt = pos.toImmutable();
            seatedSeat = viewer;
            reset();
        }
        sync();
    }

    void reset() {
        camera.reset(settings.cameraDistance, settings.cameraHeight);
        release();
        sync();
    }

    void sync() {
        if (!client.inGameHasFocus && !org.lwjgl.opengl.Display.isActive()) release();
        if (seat < 0 || immersive || client.player == null || client.gameSettings.thirdPersonView != 0) {
            restore();
            return;
        }
        if (eye == null) {
            previous = client.getRenderViewEntity();
            eye = new EntityOtherPlayerMP(client.world, client.player.getGameProfile());
        }
        // 1.12 EntityRenderer.orientCamera pushes the first-person view .05 blocks forward.
        // Offset only the proxy; the logical eye remains the origin for the picking ray.
        var forward = Vec3d.fromPitchYaw(camera.pitch(), camera.yaw(seat));
        var offset = camera.eye(seat).subtract(forward.scale(.05));
        eye.setPosition(pos.getX() + .5 + offset.x, pos.getY() + offset.y - eye.getEyeHeight(), pos.getZ() + .5 + offset.z);
        eye.prevPosX = eye.lastTickPosX = eye.posX;
        eye.prevPosY = eye.lastTickPosY = eye.posY;
        eye.prevPosZ = eye.lastTickPosZ = eye.posZ;
        eye.prevRotationYaw = eye.rotationYaw = camera.yaw(seat);
        eye.prevRotationPitch = eye.rotationPitch = camera.pitch();
        if (!active()) client.setRenderViewEntity(eye);
    }

    void restore() {
        release();
        if (active()) client.setRenderViewEntity(previous != null && previous.world == client.world ? previous : client.player);
        eye = null;
        previous = null;
    }

    float fit(float requested) {
        fov = settings.cameraFov(requested, (double) client.displayWidth / client.displayHeight);
        return (float) fov;
    }

    /** Starts turning the camera. Returns whether there is one. */
    boolean press(int x, int y) {
        dragging = active();
        lastX = x;
        lastY = y;
        dragDistance = 0;
        return dragging;
    }

    void release() { dragging = false; }

    boolean releaseDrag() {
        boolean click = dragging && dragDistance < 4;
        release();
        return click;
    }

    void drag(int x, int y, boolean shift) {
        if (!dragging) return;
        int dx = x - lastX, dy = y - lastY;
        lastX = x;
        lastY = y;
        int before = dragDistance;
        dragDistance += Math.abs(dx) + Math.abs(dy);
        if (dragDistance <= 4 || !active()) return;
        double fraction = before >= 4 ? 1 : (dragDistance - 4.0) / (dragDistance - before);
        if (shift) camera.pan(-dx * fraction * .004, -dy * fraction * .004);
        else camera.look(dx * fraction * .35, dy * fraction * .35);
        sync();
    }

    void scroll(int steps, boolean shift) {
        if (!active()) return;
        if (shift) camera.raise(steps);
        else camera.scroll(steps);
        sync();
    }

    /** Project the same physical centre and camera axes used by pick() for before/after insertion. */
    double handCenter(TableBoard board, int tile, int width, int height) {
        if (active()) {
            var origin = camera.eye(seat);
            var forward = eye.getLookVec();
            var right = Vec3d.fromPitchYaw(0, eye.rotationYaw + 90);
            double focal = height / (2 * Math.tan(Math.toRadians(fov) / 2));
            for (var piece : board.pieces) {
                if (piece.seat() != seat || piece.area() != ChineseTableScene.Area.HAND || piece.tile() != tile) continue;
                var offset = SeatedLean.center(piece, lean()).subtract(origin);
                double depth = offset.dotProduct(forward);
                if (depth > 0) return width / 2.0 + focal * offset.dotProduct(right) / depth;
            }
        }
        return width / 2.0;
    }

    TableProjection.Point project(Vec3d point, int width, int height) {
        if (!active() || point == null) return null;
        var origin = camera.eye(seat);
        var forward = eye.getLookVec();
        var right = Vec3d.fromPitchYaw(0, eye.rotationYaw + 90);
        var up = right.crossProduct(forward);
        double focal = height / (2 * Math.tan(Math.toRadians(fov) / 2));
        var offset = point.subtract(origin);
        double depth = offset.dotProduct(forward);
        if (depth <= 0.05) return null;
        return new TableProjection.Point(
            (float) (width / 2.0 + focal * offset.dotProduct(right) / depth),
            (float) (height / 2.0 - focal * offset.dotProduct(up) / depth));
    }

    /** The pixels one block covers at {@code point}. */
    double scale(Vec3d point, int height) {
        double depth = active() ? point.subtract(camera.eye(seat)).dotProduct(eye.getLookVec()) : 0;
        return depth <= .05 ? 0 : height / (2 * Math.tan(Math.toRadians(fov) / 2)) / depth;
    }

    Vec3d tablePoint(int x, int y, int width, int height) {
        if (!active()) return null;
        double focal = height / (2 * Math.tan(Math.toRadians(fov) / 2));
        var origin = camera.eye(seat);
        var forward = eye.getLookVec();
        var right = Vec3d.fromPitchYaw(0, eye.rotationYaw + 90);
        var up = right.crossProduct(forward);
        var dir = forward.add(right.scale((x + .5 - width / 2.0) / focal))
            .add(up.scale((height / 2.0 - y - .5) / focal));
        if (Math.abs(dir.y) < 1e-6) return null;
        double t = (TableGeometry.FELT_Y - origin.y) / dir.y;
        if (t <= 0) return null;
        return origin.add(dir.scale(t));
    }

    ChineseTableScene.Piece pickPiece(TableBoard board, java.util.function.Predicate<ChineseTableScene.Piece> filter,
                                      int x, int y, int width, int height) {
        if (!active() || board == null) return null;
        double focal = height / (2 * Math.tan(Math.toRadians(fov) / 2));
        var origin = camera.eye(seat);
        var forward = eye.getLookVec();
        var right = Vec3d.fromPitchYaw(0, eye.rotationYaw + 90);
        var up = right.crossProduct(forward);
        var end = origin.add(forward.add(right.scale((x + .5 - width / 2.0) / focal))
            .add(up.scale((height / 2.0 - y - .5) / focal)).scale(8));
        double nearest = Double.MAX_VALUE;
        ChineseTableScene.Piece result = null;
        for (var p : board.pieces) {
            if (!filter.test(p)) continue;
            var size = p.dimensions();
            double w = size.width() / 2, h = size.height() / 2, d = size.depth() / 2;
            var bounds = new AxisAlignedBB(-w, -h, -d, w, h, d);
            var start = SeatedLean.local(origin, p, lean());
            var hit = bounds.calculateIntercept(start, SeatedLean.local(end, p, lean()));
            if (hit == null || hit.hitVec.squareDistanceTo(start) >= nearest) continue;
            nearest = hit.hitVec.squareDistanceTo(start);
            result = p;
        }
        return result;
    }

    boolean hitsBox(AxisAlignedBB box, int x, int y, int width, int height) {
        if (!active() || box == null) return false;
        double focal = height / (2 * Math.tan(Math.toRadians(fov) / 2));
        var origin = camera.eye(seat);
        var forward = eye.getLookVec();
        var right = Vec3d.fromPitchYaw(0, eye.rotationYaw + 90);
        var up = right.crossProduct(forward);
        var end = origin.add(forward.add(right.scale((x + .5 - width / 2.0) / focal))
            .add(up.scale((height / 2.0 - y - .5) / focal)).scale(6));
        return box.calculateIntercept(origin, end) != null;
    }

    int pickDrawer(int x, int y, int width, int height) {
        if (!active()) return -1;
        double focal = height / (2 * Math.tan(Math.toRadians(fov) / 2));
        var origin = camera.eye(seat);
        var forward = eye.getLookVec();
        var right = Vec3d.fromPitchYaw(0, eye.rotationYaw + 90);
        var up = right.crossProduct(forward);
        var end = origin.add(forward.add(right.scale((x + .5 - width / 2.0) / focal))
            .add(up.scale((height / 2.0 - y - .5) / focal)).scale(6));
        double nearest = Double.MAX_VALUE;
        int result = -1;
        for (int side = 0; side < 4; side++) {
            var hit = TableGeometry.drawerBounds(side).grow(0.004).calculateIntercept(origin, end);
            if (hit != null && hit.hitVec.squareDistanceTo(origin) < nearest) {
                nearest = hit.hitVec.squareDistanceTo(origin);
                result = side;
            }
        }
        return result;
    }

    int pick(TableBoard board, int x, int y, int width, int height) {
        if (!active()) return Tile.ABSENT;
        var hit = pickPiece(board, p -> p.seat() == seat && p.area() == ChineseTableScene.Area.HAND && p.tile() >= 0,
            x, y, width, height);
        return hit == null ? Tile.ABSENT : hit.tile();
    }
}
