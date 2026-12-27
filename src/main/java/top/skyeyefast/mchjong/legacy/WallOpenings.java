package top.skyeyefast.mchjong.legacy;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.opengl.GL11;
import top.skyeyefast.mchjong.engine.FreePlayWallLayout;

/** The automatic lift stays outlined even where tiles have already been drawn from the wall. */
final class WallOpenings {
    private static final ResourceLocation EDGE = new ResourceLocation("mchjong:textures/furniture/edge.png");
    private static final double INFLATE = .01, SEAM = .008;

    private WallOpenings() {}

    record Rail(double x, double z, double sin, double cos, double halfWidth, double halfDepth) {
        private void point(BufferBuilder out, double dx, double dz, int shade) {
            out.pos(x + dx * cos + dz * sin, .001, z + dz * cos - dx * sin)
                .tex(dx, dz).color(shade, shade, shade, 255).endVertex();
        }

        private void strip(BufferBuilder out, double x0, double z0, double x1, double z1, int shade) {
            point(out, x0, z1, shade);
            point(out, x1, z1, shade);
            point(out, x1, z0, shade);
            point(out, x0, z0, shade);
        }

        private void emit(BufferBuilder out, boolean lifting) {
            double innerX = halfWidth - SEAM, innerZ = halfDepth - SEAM;
            strip(out, -halfWidth, -halfDepth, halfWidth, -innerZ, 255);
            strip(out, -halfWidth, innerZ, halfWidth, halfDepth, 255);
            strip(out, -halfWidth, -innerZ, -innerX, innerZ, 255);
            strip(out, innerX, -innerZ, halfWidth, innerZ, 255);
            if (lifting) strip(out, -innerX, -innerZ, innerX, innerZ, 56);
        }
    }

    static List<Rail> layout(TableView view, TableBoardState board) {
        if (view.riichi() != null && view.riichi().washizu() != null) return List.of();
        var size = TileDimensions.of(board.seats().getFirst().variant());
        int[] stacks = new int[board.players()];
        if (view.riichi() != null) {
            int count = view.riichi().wall().size();
            java.util.Arrays.fill(stacks, count / (2 * board.players()));
        } else if (view.freePlay() != null) {
            int count = view.freePlay().wall().size();
            if (count == 0) return List.of();
            for (int side = 0; side < stacks.length; side++)
                stacks[side] = FreePlayWallLayout.stacks(stacks.length, count, side);
        } else {
            for (var slot : TableBoard.wall(view.scored(), view.variant()).slots())
                if (slot.seat() >= 0 && slot.seat() < stacks.length) stacks[slot.seat()] = slot.stacks();
        }
        var result = new ArrayList<Rail>(stacks.length);
        for (int seat = 0; seat < stacks.length; seat++) {
            if (stacks[seat] <= 0) continue;
            var rail = view.riichi() == null ? TiltedWallLayout.compact(stacks[seat], size.width(), size.height()) : null;
            var center = rail == null ? TableGeometry.orient(0, 0, RiichiTableScene.WALL_Z, seat)
                : TableGeometry.orient(rail.centerX(), 0, rail.centerZ(), seat);
            double angle = Math.toRadians(90 * seat + (rail == null ? 0 : rail.yaw()));
            double length = stacks[seat] * (rail == null ? RiichiTableScene.WALL_STEP : rail.pitch());
            result.add(new Rail(center.x, center.z, Math.sin(angle), Math.cos(angle),
                length / 2 + INFLATE, size.height() / 2 + INFLATE));
        }
        return result;
    }

    static void draw(List<Rail> rails, boolean lifting) {
        if (rails.isEmpty()) return;
        GlStateManager.disableLighting();
        GlStateManager.enableDepth();
        GlStateManager.depthMask(true);
        GlStateManager.enableTexture2D();
        GlStateManager.color(1, 1, 1, 1);
        Minecraft.getMinecraft().getTextureManager().bindTexture(EDGE);
        var tess = Tessellator.getInstance();
        var out = tess.getBuffer();
        out.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX_COLOR);
        for (var rail : rails) rail.emit(out, lifting);
        tess.draw();
    }

    static void drawHole() {
        double inner = RiichiTableScene.HOLE_HALF, outer = inner + RiichiTableScene.HOLE_RIM;
        double[] outerRing = new double[16], innerRing = new double[16];
        FurnitureShape.octagon(outerRing, (float) outer);
        FurnitureShape.octagon(innerRing, (float) inner);
        GlStateManager.disableLighting();
        GlStateManager.enableDepth();
        GlStateManager.depthMask(true);
        GlStateManager.disableCull();
        GlStateManager.disableTexture2D();
        GlStateManager.color(1, 1, 1, 1);
        var tess = Tessellator.getInstance();
        var out = tess.getBuffer();
        out.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_COLOR);
        for (int i = 0; i < 8; i++) {
            int j = (i + 1) % 8;
            // Brass/dark rim around the central Washizu hole.
            out.pos(outerRing[2 * i], .002, outerRing[2 * i + 1]).color(58, 66, 70, 255).endVertex();
            out.pos(outerRing[2 * j], .002, outerRing[2 * j + 1]).color(58, 66, 70, 255).endVertex();
            out.pos(innerRing[2 * j], .002, innerRing[2 * j + 1]).color(36, 42, 46, 255).endVertex();
            out.pos(innerRing[2 * i], .002, innerRing[2 * i + 1]).color(36, 42, 46, 255).endVertex();
            // Dark recessed well floor.
            out.pos(0, .001, 0).color(10, 14, 18, 255).endVertex();
            out.pos(0, .001, 0).color(10, 14, 18, 255).endVertex();
            out.pos(innerRing[2 * j], .001, innerRing[2 * j + 1]).color(18, 24, 30, 255).endVertex();
            out.pos(innerRing[2 * i], .001, innerRing[2 * i + 1]).color(18, 24, 30, 255).endVertex();
        }
        tess.draw();
        GlStateManager.enableTexture2D();
        GlStateManager.enableCull();
    }
}
