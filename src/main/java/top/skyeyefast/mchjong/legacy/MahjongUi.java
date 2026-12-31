package top.skyeyefast.mchjong.legacy;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.opengl.GL11;

/** The shared MChjong materials and controls, drawn in scaled GUI pixels. */
final class MahjongUi extends Gui {
    static final int IVORY = 0xfff1ead6, GOLD = 0xffe3c082, INK = 0xff2b2218;
    static final int BRASS = 0xffdab25c, MUTED = 0xffb8d4c6, DISABLED = 0xff7f948c;
    static final int POSITIVE = 0xff8ce084, NEGATIVE = 0xffff7868, LEAD = 0xff7cc8ff, SEAL_TEXT = 0xffec6050, INPUT = 0xff0e2822, HOVER = 0xff275f52;
    private static final ResourceLocation FELT = texture("felt"), FRAME = texture("frame"),
        GROOVE = texture("groove"), PLAQUE = texture("plaque"), BLACK = texture("material/lacquer_black"),
        BONE = texture("material/bone"), JADE = texture("material/jade"), METAL = texture("material/brass"),
        PAPER = texture("paper"), SEAL = texture("seal"),
        LACQUER = texture("material/lacquer"), STONE = texture("material/stone");

    enum Style {
        TILE(BONE, JADE, -1, 0xfffcf8ec, 0xffd6cbb0, INK),
        SELECTED(BONE, JADE, -1, 0xfffcf8ec, 0xffd6cbb0, INK),
        DOWN(JADE, BONE, 0xffe3ded1, 0xff42967a, 0xff1f5846, IVORY),
        DOWN_DISABLED(JADE, BONE, 0xffb3ada0, 0xff2e7a62, 0xff1a4a3a, 0xff86a89a),
        PRIMARY(METAL, METAL, 0xff81733f, 0xfff0d48a, 0xffb08a3c, INK),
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

    enum Icon {
        LEFT("arrow_left", 4, 7), RIGHT("arrow_right", 4, 7),
        BACK("double_left", 9, 7), FORWARD("double_right", 9, 7),
        FIRST("first", 6, 7), LAST("last", 6, 7),
        CHECK("check", 7, 6), DROP("dropdown", 9, 5), UP("dropup", 9, 5);

        final ResourceLocation image;
        final int width, height;

        Icon(String name, int width, int height) {
            image = texture("icon/" + name);
            this.width = width;
            this.height = height;
        }

        void draw(int x, int y, int tint) {
            GlStateManager.enableBlend();
            GlStateManager.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
            Minecraft.getMinecraft().getTextureManager().bindTexture(image);
            GlStateManager.color((tint >> 16 & 255) / 255f, (tint >> 8 & 255) / 255f, (tint & 255) / 255f, 1);
            drawModalRectWithCustomSizedTexture(x, y, 0, 0, width, height, width, height);
            GlStateManager.color(1, 1, 1, 1);
            GlStateManager.disableBlend();
        }
    }

    private static ResourceLocation texture(String name) {
        return new ResourceLocation("mchjong:textures/gui/sprites/" + name + ".png");
    }

    private static void surface(ResourceLocation texture, int x, int y, int w, int h, int tint) {
        if (w <= 0 || h <= 0) return;
        Minecraft.getMinecraft().getTextureManager().bindTexture(texture);
        GlStateManager.color((tint >> 16 & 255) / 255f, (tint >> 8 & 255) / 255f, (tint & 255) / 255f, 1);
        drawModalRectWithCustomSizedTexture(x, y, 0, 0, w, h, 64, 64);
        GlStateManager.color(1, 1, 1, 1);
    }

    // 1.12 has no GUI sprite atlas. Repeat each slice at native resolution.
    private static void rim(ResourceLocation texture, int x, int y, int w, int h, int size, int edge) {
        slice(texture, x, y, w, h, size, size, edge, false);
    }

    private static void slice(ResourceLocation texture, int x, int y, int w, int h,
                              int sourceW, int sourceH, int edge, boolean fill) {
        if (w < edge * 2 || h < edge * 2) return;
        Minecraft.getMinecraft().getTextureManager().bindTexture(texture);
        GlStateManager.color(1, 1, 1, 1);
        GlStateManager.enableBlend();
        GlStateManager.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
        Tessellator tess = Tessellator.getInstance();
        BufferBuilder buffer = tess.getBuffer();
        buffer.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX);
        for (int j = 0; j < h;) {
            boolean rail = j == 0 || j == h - edge;
            int dh = rail ? edge : Math.min(sourceH - edge * 2, h - edge - j);
            int v = j == 0 ? 0 : j == h - edge ? sourceH - edge : edge;
            for (int i = 0; i < w;) {
                boolean end = i == 0 || i == w - edge;
                int dw = end ? edge : Math.min(sourceW - edge * 2, w - edge - i);
                int u = i == 0 ? 0 : i == w - edge ? sourceW - edge : edge;
                if (rail || end || fill) quad(buffer, x + i, y + j, dw, dh, u, v, sourceW, sourceH);
                i += dw;
            }
            j += dh;
        }
        tess.draw();
        GlStateManager.disableBlend();
    }

    private static void quad(BufferBuilder b, int x, int y, int w, int h, int u, int v, double sw, double sh) {
        b.pos(x, y + h, 0).tex(u / sw, (v + h) / sh).endVertex();
        b.pos(x + w, y + h, 0).tex((u + w) / sw, (v + h) / sh).endVertex();
        b.pos(x + w, y, 0).tex((u + w) / sw, v / sh).endVertex();
        b.pos(x, y, 0).tex(u / sw, v / sh).endVertex();
    }

    static void outline(int x, int y, int w, int h, int color) {
        drawRect(x, y, x + w, y + 1, color);
        drawRect(x, y + h - 1, x + w, y + h, color);
        drawRect(x, y + 1, x + 1, y + h - 1, color);
        drawRect(x + w - 1, y + 1, x + w, y + h - 1, color);
    }

    static void receipt(int x, int y, int w, int h) {
        drawRect(x + 2, y + 2, x + w + 2, y + h + 2, 0x6e000000);
        surface(PAPER, x, y, w, h, -1);
        outline(x, y, w, h, 0xffb4a684);
        drawRect(x + 1, y + 1, x + w - 1, y + 2, 0xfffcf8ec);
    }

    static void seal(String grade, int cx, int cy, int available, int height) {
        var font = Minecraft.getMinecraft().fontRenderer;
        int width = Math.max(64, font.getStringWidth(grade) * 2 + 28);
        // Reserve the rotated corners as well as the face of the seal.
        float scale = Math.min(1f, Math.min(available / (width + 6f), height / (38f + .157f * width)));
        GlStateManager.pushMatrix();
        GlStateManager.translate(cx, cy, 0);
        GlStateManager.rotate(-9, 0, 0, 1);
        GlStateManager.scale(scale, scale, 1);
        slice(SEAL, -width / 2, -19, width, 38, 72, 38, 6, true);
        GlStateManager.scale(2, 2, 1);
        font.drawString(grade, -font.getStringWidth(grade) / 2, -4, 0xfffcf8ec);
        GlStateManager.popMatrix();
    }

    static void menuSurface(int x, int y, int w, int h) {
        drawRect(x + 2, y + 2, x + w + 2, y + h + 2, 0x6e000000);
        surface(FELT, x, y, w, h, -1);
        outline(x, y, w, h, 0xff2f261c);
    }

    static void scrollThumb(int x, int y, int h, int first, int rows, int total) {
        if (total <= rows || h <= 0) return;
        int thumb = Math.clamp(rows * h / total, Math.min(12, h), h);
        int top = y + (h - thumb) * first / (total - rows);
        drawRect(x, y, x + 2, y + h, INPUT);
        drawRect(x, top, x + 2, top + thumb, BRASS);
    }

    static void checkbox(int x, int y, boolean checked, boolean active) {
        if (!checked) {
            groove(x, y, 10, 10, false, false);
            return;
        }
        drawRect(x, y, x + 10, y + 10, 0xff2f261c);
        surface(active ? BONE : STONE, x + 1, y + 1, 8, 8, -1);
        Icon.CHECK.draw(x + 1, y + 2, active ? INK : DISABLED);
    }

    /** Keep the native four-pixel inset for editing, selection and mouse coordinates. */
    static void editBox(GuiTextField field) {
        int x = field.x, y = field.y, w = field.width;
        groove(x, y, w, field.height, false, false);
        if (field.isFocused()) outline(x, y, w, field.height, GOLD);
        field.setEnableBackgroundDrawing(false);
        field.x += 4;
        field.y += (field.height - 8) / 2;
        field.width -= 8;
        try { field.drawTextBox(); }
        finally {
            field.x = x;
            field.y = y;
            field.width = w;
            field.setEnableBackgroundDrawing(true);
        }
    }

    static void slider(int x, int y, int w, int h, double value, String caption, boolean hover, boolean dragging) {
        groove(x, y, w, h, false, false);
        if (dragging) outline(x, y, w, h, BRASS);
        int start = x + 6, end = x + w - 6;
        int handle = start + (int) Math.round(Math.clamp(value, 0, 1) * (end - start));
        drawRect(start, y + h - 5, end, y + h - 3, INPUT);
        drawRect(start, y + h - 5, handle, y + h - 3, BRASS);
        button(handle - 3, y + h - 10, 7, 9, "", Style.TILE, hover || dragging);
        centered(caption, x + w / 2, y + 3, w - 12, IVORY);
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
        surface(style.face, x + 1, y + 1, w - 2, h - edge - 2, style == Style.DOWN_DISABLED ? 0xffabb8b5 : -1);
        drawRect(x + 1, y + 1, x + w - 1, y + 2, style.highlight);
        drawRect(x + 1, bottom - 1, x + w - 1, bottom, style.shade);
        if (hover) drawRect(x + 1, y + 1, x + w - 1, bottom, 0x26ffffff);
        if (text.isEmpty()) return;
        int caption = y + (h - edge - 8) / 2;
        centered(text, x + w / 2, caption, w - 6, style.caption);
    }

    static void iconButton(int x, int y, int w, int h, Icon icon, Style style, boolean hover) {
        button(x, y, w, h, "", style, hover);
        icon.draw(x + (w - icon.width) / 2, faceCenter(y, h, style), style.caption);
    }

    static int faceCenter(int y, int h, Style style) {
        return y - (style == Style.SELECTED ? 2 : 0) + (h - Math.clamp(h / 7, 2, 4) - 8) / 2;
    }

    static int deltaColor(long delta) {
        return delta > 0 ? POSITIVE : delta < 0 ? NEGATIVE : MUTED;
    }

    static int rankColor(int rank) {
        return switch (rank) {
            case 1 -> 0xfff6dc96;
            case 2 -> 0xffd6deda;
            case 3 -> 0xffda9664;
            default -> 0xffa0aca8;
        };
    }

    /** Use the full-size vanilla figures for score displays, then restore the language's normal font immediately. */
    static void withAsciiNumbers(Runnable action) {
        var font = Minecraft.getMinecraft().fontRenderer;
        boolean unicode = font.getUnicodeFlag();
        try {
            if (unicode) font.setUnicodeFlag(false);
            action.run();
        } finally {
            if (unicode) font.setUnicodeFlag(true);
        }
    }

    static void playClick() {
        Minecraft.getMinecraft().getSoundHandler().playSound(
            net.minecraft.client.audio.PositionedSoundRecord.getMasterRecord(
                net.minecraft.init.SoundEvents.UI_BUTTON_CLICK, 1.0F));
    }

    static void centered(String text, int x, int y, int space, int color) {
        if (space <= 0) return;
        var font = Minecraft.getMinecraft().fontRenderer;
        int w = font.getStringWidth(text);
        float scale = Math.min(1f, (float) space / Math.max(1, w));
        GlStateManager.pushMatrix();
        GlStateManager.translate(x, y + (1 - scale) * 4, 0);
        GlStateManager.scale(scale, scale, 1);
        font.drawString(text, -w / 2, 0, color, color != INK && color != Style.DISABLED.caption);
        GlStateManager.popMatrix();
    }

    static final class Button extends GuiButton {
        private Icon icon;
        private Style active = Style.TILE;

        Button(int id, int x, int y, int w, int h, String text) { super(id, x, y, w, h, text); }

        Button(int id, int x, int y, int w, int h, String text, Style active) {
            this(id, x, y, w, h, text);
            this.active = active;
        }

        Button(int id, int x, int y, int w, int h, Icon icon) {
            this(id, x, y, w, h, "");
            this.icon = icon;
        }

        @Override public void drawButton(Minecraft client, int mouseX, int mouseY, float partialTicks) {
            hovered = mousePressed(client, mouseX, mouseY);
            if (!visible) return;
            Style style = enabled ? active : Style.DISABLED;
            if (icon != null) iconButton(x, y, width, height, icon, style, hovered);
            else button(x, y, width, height, displayString, style, hovered);
        }
    }
}
