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
    final TableSettings settings = new TableSettings();
    final SeatedCameraState camera = new SeatedCameraState(settings.cameraDistance, settings.cameraHeight);
    private final Minecraft client = Minecraft.getMinecraft();
    private EntityOtherPlayerMP eye;
    private Entity previous;
    private int seat = -1;
    private double fov = 70;
    private boolean immersive, dragging;
    private int dragDistance, lastX, lastY;

    TableViewController(BlockPos pos) { this.pos = pos; }

    boolean immersive() { return immersive; }
    boolean active() { return eye != null && client.getRenderViewEntity() == eye; }

    void toggle() {
        immersive = !immersive;
        release();
        sync();
    }

    void seat(int viewer) {
        if (seat != viewer) {
            seat = viewer;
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
        var offset = camera.eye(seat);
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

    void press(int x, int y) {
        dragging = active() || immersive;
        lastX = x;
        lastY = y;
        dragDistance = 0;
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

    int pick(TableBoard board, int x, int y, int width, int height) {
        if (!active()) return Tile.ABSENT;
        double focal = height / (2 * Math.tan(Math.toRadians(fov) / 2));
        var origin = camera.eye(seat);
        var forward = eye.getLookVec();
        var right = Vec3d.fromPitchYaw(0, eye.rotationYaw + 90);
        var up = right.crossProduct(forward);
        var end = origin.add(forward.add(right.scale((x + .5 - width / 2.0) / focal))
            .add(up.scale((height / 2.0 - y - .5) / focal)).scale(8));
        double nearest = Double.MAX_VALUE;
        int result = Tile.ABSENT;
        for (var p : board.pieces) {
            if (p.seat() != seat || p.area() != ChineseTableScene.Area.HAND || p.tile() < 0) continue;
            var size = p.dimensions();
            double w = size.width() / 2, h = (p.flat() ? size.depth() : size.height()) / 2;
            double d = (p.flat() ? size.height() : size.depth()) / 2;
            var center = p.position();
            var bounds = new AxisAlignedBB(-w, -h, -d, w, h, d).offset(center.x, center.y, center.z);
            var hit = bounds.calculateIntercept(origin, end);
            if (hit == null || hit.hitVec.squareDistanceTo(origin) >= nearest) continue;
            nearest = hit.hitVec.squareDistanceTo(origin);
            result = p.tile();
        }
        return result;
    }
}
