package top.skyeyefast.mchjong.legacy;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.opengl.GL11;

/** The shared MChjong materials and controls, drawn in scaled GUI pixels. */
final class MahjongUi extends Gui {
    static final int IVORY = 0xfff9efd4, GOLD = 0xffffd476, INK = 0xff35281c;
    private static final ResourceLocation FELT = texture("felt"), FRAME = texture("frame"),
        GROOVE = texture("groove"), PLAQUE = texture("plaque"), BLACK = texture("material/lacquer_black"),
        BONE = texture("material/bone"), JADE = texture("material/jade"), BRASS = texture("material/brass"),
        LACQUER = texture("material/lacquer"), STONE = texture("material/stone");

    enum Style {
        TILE(BONE, JADE, -1, 0xfffcf8ec, 0xffd6cbb0, INK),
        SELECTED(BONE, JADE, -1, 0xfffcf8ec, 0xffd6cbb0, INK),
        DOWN(JADE, BONE, 0xffe3ded1, 0xff42967a, 0xff1f5846, IVORY),
        PRIMARY(BRASS, BRASS, 0xff81733f, 0xfff0d48a, 0xffb08a3c, INK),
        DANGER(LACQUER, LACQUER, 0xff896c66, 0xffd65646, 0xff92241c, IVORY),
        DISABLED(STONE, STONE, 0xff889c99, 0xffaaaaa0, 0xff828278, 0xff5f5f58);

        final ResourceLocation face, body;
        final int bodyTint, highlight, shade, caption;

        Style(ResourceLocation face, ResourceLocation body, int bodyTint, int highlight, int shade, int caption) {
            this.face = face;
            this.body = body;
            this.bodyTint = bodyTint;
            this.highlight = highlight;
            this.shade = shade;
            this.caption = caption;
        }
    }

    private static ResourceLocation texture(String name) {
        return new ResourceLocation("mchjong:textures/gui/sprites/" + name + ".png");
    }

    private static void surface(ResourceLocation texture, int x, int y, int w, int h, int tint) {
        Minecraft.getMinecraft().getTextureManager().bindTexture(texture);
        GlStateManager.color((tint >> 16 & 255) / 255f, (tint >> 8 & 255) / 255f, (tint & 255) / 255f, 1);
        drawModalRectWithCustomSizedTexture(x, y, 0, 0, w, h, 64, 64);
        GlStateManager.color(1, 1, 1, 1);
    }

    // 1.12 has no GUI sprite atlas. Repeat the four rails at native resolution
    // and leave the transparent center out of the batch.
    private static void rim(ResourceLocation texture, int x, int y, int w, int h, int size, int edge) {
        if (w < edge * 2 || h < edge * 2) return;
        Minecraft.getMinecraft().getTextureManager().bindTexture(texture);
        GlStateManager.enableBlend();
        GlStateManager.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
        Tessellator tess = Tessellator.getInstance();
        BufferBuilder buffer = tess.getBuffer();
        buffer.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX);
        int repeat = size - edge * 2;
        for (int i = 0; i < w;) {
            int span = i == 0 || i == w - edge ? edge : Math.min(repeat, w - edge - i);
            int u = i == 0 ? 0 : i == w - edge ? size - edge : edge;
            quad(buffer, x + i, y, span, edge, u, 0, size);
            quad(buffer, x + i, y + h - edge, span, edge, u, size - edge, size);
            i += span;
        }
        for (int i = edge; i < h - edge; i += repeat) {
            int span = Math.min(repeat, h - edge - i);
            quad(buffer, x, y + i, edge, span, 0, edge, size);
            quad(buffer, x + w - edge, y + i, edge, span, size - edge, edge, size);
        }
        tess.draw();
        GlStateManager.disableBlend();
    }

    private static void quad(BufferBuilder b, int x, int y, int w, int h, int u, int v, double s) {
        b.pos(x, y + h, 0).tex(u / s, (v + h) / s).endVertex();
        b.pos(x + w, y + h, 0).tex((u + w) / s, (v + h) / s).endVertex();
        b.pos(x + w, y, 0).tex((u + w) / s, v / s).endVertex();
        b.pos(x, y, 0).tex(u / s, v / s).endVertex();
    }

    static void panel(int x, int y, int w, int h) {
        drawRect(x + 3, y + 3, x + w + 3, y + h + 3, 0x6e000000);
        surface(FELT, x + 4, y + 4, w - 8, h - 8, -1);
        rim(FRAME, x, y, w, h, 96, 5);
    }

    static void tileBack(int x, int y, int w, int h) {
        surface(JADE, x, y, w, h, -1);
        drawRect(x, y, x + w, y + 1, 0x55ffffff);
        drawRect(x, y + h - 1, x + w, y + h, 0x55001816);
    }

    static void groove(int x, int y, int w, int h, boolean own, boolean hover) {
        surface(own ? LACQUER : FELT, x, y, w, h, own ? 0xff8a7c7c : 0xffbcbcbc);
        rim(GROOVE, x, y, w, h, 32, 3);
        if (hover) drawRect(x + 1, y + 1, x + w - 1, y + h - 1, 0x22ffffff);
    }

    static void plaque(int x, int y, int w, int h, boolean own) {
        drawRect(x + 2, y + 2, x + w + 2, y + h + 2, 0x60000000);
        surface(own ? LACQUER : BLACK, x, y, w, h, own ? 0xff8a7c7c : -1);
        rim(PLAQUE, x, y, w, h, 32, 3);
    }

    static void button(int x, int y, int w, int h, String text, Style style, boolean hover) {
        int lift = style == Style.SELECTED ? 2 : 0;
        drawRect(x + 1 + lift, y + 1, x + w + 1 + lift, y + h + 1, 0x6e000000);
        y -= lift;
        drawRect(x, y, x + w, y + h, 0xff2f261c);
        int edge = Math.clamp(h / 7, 2, 4);
        int bottom = y + h - 1 - edge;
        surface(style.body, x + 1, bottom, w - 2, edge, style.bodyTint);
        surface(style.face, x + 1, y + 1, w - 2, h - edge - 2, -1);
        drawRect(x + 1, y + 1, x + w - 1, y + 2, style.highlight);
        drawRect(x + 1, bottom - 1, x + w - 1, bottom, style.shade);
        if (hover) drawRect(x + 1, y + 1, x + w - 1, bottom, 0x26ffffff);
        if (!text.isEmpty()) centered(text, x + w / 2, y + (h - 10) / 2, w - 6, style.caption);
    }

    static void centered(String text, int x, int y, int space, int color) {
        var font = Minecraft.getMinecraft().fontRenderer;
        int w = font.getStringWidth(text);
        float scale = Math.min(1f, (float) space / Math.max(1, w));
        GlStateManager.pushMatrix();
        GlStateManager.translate(x, y + (1 - scale) * 4, 0);
        GlStateManager.scale(scale, scale, 1);
        font.drawString(text, -w / 2, 0, color, color == IVORY || color == GOLD);
        GlStateManager.popMatrix();
    }

    static final class Button extends GuiButton {
        Button(int id, int x, int y, int w, int h, String text) { super(id, x, y, w, h, text); }

        @Override public void drawButton(Minecraft client, int mouseX, int mouseY, float partialTicks) {
            hovered = mousePressed(client, mouseX, mouseY);
            if (visible) button(x, y, width, height, displayString, enabled ? Style.TILE : Style.DISABLED, hovered);
        }
    }
}
