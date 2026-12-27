package top.skyeyefast.mchjong.legacy;

import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import org.lwjgl.opengl.GL11;

/** The cloth bag that holds the undrawn tiles in the center of a manual Washizu table. */
final class TileBagRenderer {
    private static final int CLOTH = 0xff7d5890;
    private static final int PLEAT = 0xff6a4a7b;
    private static final int LINING = 0xff241a2b;
    private static final int LINING_PLEAT = 0xff1d1523;
    private static final int CORD = 0xffd8b365;
    private static final float NECK = .07f;
    private static final float SHOULDER = .108f;

    private TileBagRenderer() {}

    static void render(double height) {
        if (height <= 0.001) return;
        float h = (float) height, neck = .8f * h, shoulder = .55f * h, belly = (float) RiichiTableScene.BAG_HALF;
        GlStateManager.pushMatrix();
        GlStateManager.disableLighting();
        GlStateManager.disableTexture2D();
        GlStateManager.disableCull();
        GlStateManager.enableDepth();
        GlStateManager.depthMask(true);
        GlStateManager.color(1, 1, 1, 1);

        var tess = Tessellator.getInstance();
        var out = tess.getBuffer();
        out.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_COLOR);
        FurnitureShape.turned(out, CLOTH, PLEAT,
            belly - .02f, .001f, belly, .25f * h, SHOULDER, shoulder, NECK, neck, .088f, h, .078f, h);
        FurnitureShape.turned(out, LINING, LINING_PLEAT, .078f, h, .056f, .86f * h, 0, .86f * h);
        FurnitureShape.turned(out, CORD, CORD,
            NECK, neck - .008f, NECK + .008f, neck - .005f, NECK + .008f, neck + .005f, NECK, neck + .008f);
        tess.draw();

        // Both ends of the drawstring lie on the shoulder of the bag.
        GlStateManager.rotate(45f, 0f, 1f, 0f);
        GlStateManager.translate(0f, neck, NECK);
        GlStateManager.rotate(-(float) Math.toDegrees(Math.atan2(SHOULDER - NECK, neck - shoulder)), 1f, 0f, 0f);
        for (int end = -1; end <= 1; end += 2) {
            GlStateManager.pushMatrix();
            GlStateManager.rotate(end * 14f, 0f, 0f, 1f);
            out.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_COLOR);
            box(out, -.0035f, -.045f, 0f, .0035f, 0f, .009f, CORD);
            box(out, -.006f, -.055f, -.001f, .006f, -.043f, .011f, CORD);
            tess.draw();
            GlStateManager.popMatrix();
        }

        GlStateManager.enableCull();
        GlStateManager.enableTexture2D();
        GlStateManager.popMatrix();
    }

    private static void box(BufferBuilder out, float x0, float y0, float z0, float x1, float y1, float z1, int c) {
        int r = c >> 16 & 255, g = c >> 8 & 255, b = c & 255;
        // Front / back
        out.pos(x0, y0, z1).color(r, g, b, 255).endVertex();
        out.pos(x1, y0, z1).color(r, g, b, 255).endVertex();
        out.pos(x1, y1, z1).color(r, g, b, 255).endVertex();
        out.pos(x0, y1, z1).color(r, g, b, 255).endVertex();
        out.pos(x1, y0, z0).color(r, g, b, 255).endVertex();
        out.pos(x0, y0, z0).color(r, g, b, 255).endVertex();
        out.pos(x0, y1, z0).color(r, g, b, 255).endVertex();
        out.pos(x1, y1, z0).color(r, g, b, 255).endVertex();
        // Top / bottom
        out.pos(x0, y1, z1).color(r, g, b, 255).endVertex();
        out.pos(x1, y1, z1).color(r, g, b, 255).endVertex();
        out.pos(x1, y1, z0).color(r, g, b, 255).endVertex();
        out.pos(x0, y1, z0).color(r, g, b, 255).endVertex();
        out.pos(x0, y0, z0).color(r, g, b, 255).endVertex();
        out.pos(x1, y0, z0).color(r, g, b, 255).endVertex();
        out.pos(x1, y0, z1).color(r, g, b, 255).endVertex();
        out.pos(x0, y0, z1).color(r, g, b, 255).endVertex();
        // Left / right
        out.pos(x0, y0, z0).color(r, g, b, 255).endVertex();
        out.pos(x0, y0, z1).color(r, g, b, 255).endVertex();
        out.pos(x0, y1, z1).color(r, g, b, 255).endVertex();
        out.pos(x0, y1, z0).color(r, g, b, 255).endVertex();
        out.pos(x1, y0, z1).color(r, g, b, 255).endVertex();
        out.pos(x1, y0, z0).color(r, g, b, 255).endVertex();
        out.pos(x1, y1, z0).color(r, g, b, 255).endVertex();
        out.pos(x1, y1, z1).color(r, g, b, 255).endVertex();
    }
}
