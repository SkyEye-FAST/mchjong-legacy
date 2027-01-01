package top.skyeyefast.mchjong.legacy;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Function;
import java.util.function.ToDoubleFunction;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.opengl.GL11;

/** Rule-independent tile solids, materials and depth painting through TableProjection. */
final class ImmersiveTable {
    private final TileDimensions dimensions;
    private final double ratio;
    private final TileFaces faceset;

    ImmersiveTable(TileDimensions dimensions, TileFaces faceset) {
        this(dimensions, faceset, TableAppearance.EMPTY);
    }

    ImmersiveTable(TileDimensions dimensions, TileFaces faceset, TableAppearance appearance) {
        this.appearance = appearance;
        this.glassAppearance = appearance.forGlass();
        bodyColor = appearance.bodyTint();
        backColor = appearance.backTint();
        bodyTexture = TileMesh.material(appearance.material());
        backTexture = appearance.back() >= 0 && appearance.material() != Equipment.Material.GLASS
            ? new ResourceLocation("mchjong:textures/tile/plain.png") : bodyTexture;
        this.dimensions = dimensions;
        this.faceset = faceset;
        ratio = dimensions.ratio();
    }

    double thickness(double width) { return width * dimensions.depth() / dimensions.width(); }
    private final int backColor, bodyColor;
    private final TableAppearance appearance, glassAppearance;
    private boolean hasGlass;
    private final ResourceLocation bodyTexture, backTexture;
    private static final ResourceLocation GLASS_TEXTURE = TileMesh.material(Equipment.Material.GLASS);
    private static final ResourceLocation BACK = new ResourceLocation("mchjong:textures/tile/back.png");
    private static final ResourceLocation CLOTH_PATTERN = new ResourceLocation("mchjong:textures/furniture/cloth_pattern.png");

    record Vertex(double x, double z, double h) {}
    record Face(Vertex[] vertices, ResourceLocation texture, float u0, float v0, float u1, float v1, int color, boolean contact) {
        double depth() {
            double sum = 0;
            for (var v : vertices) sum += .694 * v.z() + .72 * v.h();
            return sum / 4;
        }
        double nearness() {
            double sum = 0;
            for (var v : vertices) sum += TableProjection.distanceSquared(v.x(), v.z(), v.h());
            return -sum / 4;
        }
    }
    private final List<Face> faces = new ArrayList<>();
    private final List<Face> outlines = new ArrayList<>();
    int size() { return faces.size(); }
    void setHasGlass(boolean value) { hasGlass = value; }

    /** Transform a queued solid while removing its stationary contact shadow. */
    void transformFrom(int first, java.util.function.UnaryOperator<Vertex> transform) {
        for (int i = faces.size() - 1; i >= first; i--) {
            var face = faces.get(i);
            if (face.contact()) { faces.remove(i); continue; }
            var vertices = new Vertex[4];
            for (int j = 0; j < 4; j++) vertices[j] = transform.apply(face.vertices()[j]);
            faces.set(i, new Face(vertices, face.texture(), face.u0(), face.v0(), face.u1(), face.v1(), face.color(), false));
        }
    }

    void cloth(int side, double x0, double z0, double x1, double z1, double h) {
        // The immersive projection uses solid felt with only the pack's transparent artwork on top.
        faces.add(new Face(rectangle(side, x0, z0, x1, z1, h),
            CLOTH_PATTERN, 0, 0, 1, 1, 0xffffffff, false));
    }

    void texturedFlat(int side, double x0, double z0, double x1, double z1, double h,
                      ResourceLocation texture, float u0, float v0, float u1, float v1) {
        faces.add(new Face(rectangle(side, x0, z0, x1, z1, h), texture, u0, v0, u1, v1, 0xffffffff, false));
    }

    void texturedBox(int side, double x, double z, double w, double d, double bottom, double top,
                     ResourceLocation texture, float tu0, float tv0, float tu1, float tv1,
                     float su0, float sv0, float su1, float sv1) {
        Vertex[] low = rectangle(side, x - w / 2, z - d / 2, x + w / 2, z + d / 2, bottom);
        Vertex[] high = rectangle(side, x - w / 2, z - d / 2, x + w / 2, z + d / 2, top);
        for (int i = 0; i < 4; i++) {
            int j = (i + 1) % 4;
            Vertex[] quad = {low[i], low[j], high[j], high[i]};
            // draw() maps v0 to vertices 0..1 (low) and v1 to vertices 2..3 (high), so sv0 stays at the top bevel.
            faces.add(new Face(quad, texture, su0, sv1, su1, sv0,
                shade(0xffffffff, i == 0 || i == 3 ? .82 : .94), false));
        }
        faces.add(new Face(high, texture, tu0, tv0, tu1, tv1, 0xffffffff, false));
    }

    void paint() {
        paint(v -> TableProjection.project(v.x(), v.z(), v.h()), Face::nearness, !hasGlass);
    }

    void paint(Function<Vertex, TableProjection.Point> projection, ToDoubleFunction<Face> depth, boolean useDepth) {
        faces.sort(Comparator.comparingInt((Face face) -> face.contact() ? 0 : 1).thenComparingDouble(depth));
        // Glass tiles are painted without a depth test, so an outline has to follow every tile.
        faces.addAll(outlines);
        outlines.clear();
        draw(projection, useDepth);
        faces.clear();
    }

    // Keep the main mod's vertex positions. In the world, Minecraft supplies the projection.
    void draw(Function<Vertex, TableProjection.Point> projection, boolean useDepth) {
        GlStateManager.disableLighting();
        GlStateManager.disableCull();
        GlStateManager.enableBlend();
        GlStateManager.alphaFunc(GL11.GL_GREATER, .001f);
        GlStateManager.blendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GlStateManager.color(1, 1, 1, 1);
        GlStateManager.depthMask(true);
        if (useDepth) GlStateManager.enableDepth();
        else GlStateManager.disableDepth();
        var tess = Tessellator.getInstance();
        var out = tess.getBuffer();
        ResourceLocation bound = null;
        boolean drawing = false;
        for (var face : faces) {
            if (!drawing || !java.util.Objects.equals(bound, face.texture())) {
                if (drawing) tess.draw();
                bound = face.texture();
                if (bound == null) GlStateManager.disableTexture2D();
                else {
                    GlStateManager.enableTexture2D();
                    Minecraft.getMinecraft().getTextureManager().bindTexture(bound);
                }
                out.begin(GL11.GL_QUADS, bound == null ? DefaultVertexFormats.POSITION_COLOR : DefaultVertexFormats.POSITION_TEX_COLOR);
                drawing = true;
            }
            int c = face.color();
            for (int i = 3; i >= 0; i--) {
                var v = face.vertices()[i];
                if (projection == null) out.pos(v.x(), v.h(), v.z());
                else {
                    var p = projection.apply(v);
                    out.pos(p.x(), p.y(), useDepth ? -100 + 100 * (TableProjection.scale(v.z(), v.h()) - 1) : 0);
                }
                if (bound != null) out.tex(i == 0 || i == 3 ? face.u0() : face.u1(), i < 2 ? face.v0() : face.v1());
                out.color(c >> 16 & 255, c >> 8 & 255, c & 255, c >>> 24).endVertex();
            }
        }
        if (drawing) tess.draw();
        GlStateManager.enableTexture2D();
        GlStateManager.enableCull();
        GlStateManager.alphaFunc(GL11.GL_GREATER, .1f);
        GlStateManager.disableBlend();
        GlStateManager.color(1, 1, 1, 1);
    }

    void tile(int tile, int side, double x, double z, double width, boolean back, boolean sideways, boolean dim, double h) {
        tile(tile, side, x, z, width, back, sideways, dim, h, false);
    }

    void tile(int tile, int side, double x, double z, double width, boolean back, boolean sideways, boolean dim, double h,
              boolean glass) {
        double w = sideways ? width * ratio : width, d = sideways ? width : width * ratio;
        double top = h + thickness(width);
        double scale = thickness(width) / TileDimensions.CANONICAL.depth();
        double backLayer = ((-.011f) + TileDimensions.CANONICAL.depth() / 2) * scale;
        double bodyLayer = (.0255f - (-.011f)) * scale;
        double faceLayer = thickness(width) - backLayer - bodyLayer;
        boolean showBack = back || tile < 0;
        double bottomLayer = showBack ? faceLayer : backLayer;
        int faceColor = dim ? 0xffb1b9b2 : 0xfff4f0e5;
        int tileBodyColor = glass ? glassAppearance.bodyTint() : bodyColor;
        int tileBackColor = glass ? glassAppearance.backTint() : backColor;
        ResourceLocation tileBodyTex = glass ? GLASS_TEXTURE : bodyTexture;
        ResourceLocation tileBackTex = glass ? GLASS_TEXTURE : backTexture;
        int bottomColor = showBack ? faceColor : tileBackColor;
        int topColor = showBack ? tileBackColor : faceColor;
        contact(side, x, z, w, d);
        if (showBack) {
            box(side, x, z, w, d, h, h + bottomLayer, bottomColor, bottomColor);
            texturedBox(side, x, z, w, d, h + bottomLayer, h + bottomLayer + bodyLayer, tileBodyTex, tileBodyColor, width);
            texturedBox(side, x, z, w, d, h + bottomLayer + bodyLayer, top, tileBackTex, topColor, width);
        } else {
            texturedBox(side, x, z, w, d, h, h + bottomLayer, tileBackTex, bottomColor, width);
            texturedBox(side, x, z, w, d, h + bottomLayer, h + bottomLayer + bodyLayer, tileBodyTex, tileBodyColor, width);
            box(side, x, z, w, d, h + bottomLayer + bodyLayer, top, topColor, topColor);
        }
        Vertex[] face = rectangle(side, x - w / 2 + 1, z - d / 2 + 1, x + w / 2 - 1, z + d / 2 - 1, top + .2);
        if (sideways) face = new Vertex[]{face[1], face[2], face[3], face[0]};
        artwork(face, tile, back, dim, (float) ((width * ratio - 2) / (width - 2)), glass);
    }

    void standing(int tile, int side, double x, double z, double w) {
        standing(tile, side, x, z, w, false);
    }

    /** Frames the top of a tile lying on the cloth, inside its edge so that adjacent tiles cannot cover the frame. */
    void outline(int side, double x, double z, double width, boolean sideways, int color) {
        double w = (sideways ? width * ratio : width) / 2, d = (sideways ? width : width * ratio) / 2;
        double h = thickness(width) + .4, line = width * .1;
        int first = faces.size();
        flat(side, x - w, z - d, x + w, z - d + line, h, color);
        flat(side, x - w, z + d - line, x + w, z + d, h, color);
        flat(side, x - w, z - d + line, x - w + line, z + d - line, h, color);
        flat(side, x + w - line, z - d + line, x + w, z + d - line, h, color);
        var frame = faces.subList(first, faces.size());
        outlines.addAll(frame);
        frame.clear();
    }

    void standing(int tile, int side, double x, double z, double w, boolean glass) {
        double d = thickness(w), h = w * ratio;
        double scale = thickness(w) / TileDimensions.CANONICAL.depth();
        double coreBack = (-.011f) * scale, coreFront = .0255f * scale;
        int tileBodyColor = glass ? glassAppearance.bodyTint() : bodyColor;
        int tileBackColor = glass ? glassAppearance.backTint() : backColor;
        ResourceLocation tileBodyTex = glass ? GLASS_TEXTURE : bodyTexture;
        ResourceLocation tileBackTex = glass ? GLASS_TEXTURE : backTexture;
        contact(side, x, z, w, d);
        if (glass && tile >= 0) {
            // Paint the white face plate and opaque engraving first so translucent glass blends over them.
            box(side, x, z + (coreFront + d / 2) / 2, w, d / 2 - coreFront, 0, h, 0xfff4f0e5, 0xfff4f0e5);
            solid(new Vertex[]{vertex(side, x + w / 2.0, z + coreFront - .05, h),
                vertex(side, x - w / 2.0, z + coreFront - .05, h),
                vertex(side, x - w / 2.0, z + coreFront - .05, 0),
                vertex(side, x + w / 2.0, z + coreFront - .05, 0)}, 0xfff4f0e5);
            // Seen from behind, the engraving reads mirrored: its corners follow the front of the plate.
            artwork(new Vertex[]{vertex(side, x - w / 2.0 + 1, z + coreFront - .1, h - 2),
                vertex(side, x + w / 2.0 - 1, z + coreFront - .1, h - 2),
                vertex(side, x + w / 2.0 - 1, z + coreFront - .1, 2),
                vertex(side, x - w / 2.0 + 1, z + coreFront - .1, 2)}, tile, false, false, (float) ((h - 4) / (w - 2)), true);
            texturedBox(side, x, z + (coreBack + coreFront) / 2, w, coreFront - coreBack, 0, h, tileBodyTex, tileBodyColor, w);
            texturedBox(side, x, z + (coreBack - d / 2) / 2, w, coreBack + d / 2, 0, h, tileBackTex, tileBackColor, w);
        } else {
            texturedBox(side, x, z + (coreBack - d / 2) / 2, w, coreBack + d / 2, 0, h, tileBackTex, tileBackColor, w);
            texturedBox(side, x, z + (coreBack + coreFront) / 2, w, coreFront - coreBack, 0, h, tileBodyTex, tileBodyColor, w);
            // Keep the opaque face plate closed so its rear is visible through glass.
            box(side, x, z + (coreFront + d / 2) / 2, w, d / 2 - coreFront, 0, h, 0xfff4f0e5, 0xfff4f0e5);
            artwork(new Vertex[]{vertex(side, x + w / 2.0 - 1, z - d / 2 - .1, h - 2),
                vertex(side, x - w / 2.0 + 1, z - d / 2 - .1, h - 2),
                vertex(side, x - w / 2.0 + 1, z - d / 2 - .1, 2),
                vertex(side, x + w / 2.0 - 1, z - d / 2 - .1, 2)}, -1, true, false, 0, glass);
        }
        var front = new Vertex[]{vertex(side, x - w / 2.0, z + d / 2 + .1, h),
            vertex(side, x + w / 2.0, z + d / 2 + .1, h),
            vertex(side, x + w / 2.0, z + d / 2 + .1, 0),
            vertex(side, x - w / 2.0, z + d / 2 + .1, 0)};
        solid(front, 0xfff4f0e5);
        if (tile >= 0) {
            artwork(new Vertex[]{vertex(side, x - w / 2.0 + 1, z + d / 2 + .2, h - 2),
                vertex(side, x + w / 2.0 - 1, z + d / 2 + .2, h - 2),
                vertex(side, x + w / 2.0 - 1, z + d / 2 + .2, 2),
                vertex(side, x - w / 2.0 + 1, z + d / 2 + .2, 2)}, tile, false, false, (float) ((h - 4) / (w - 2)), glass);
        }
    }

    void box(int side, double x, double z, double w, double d, double bottom, double top, int body, int cap) {
        box(side, x, z, w, d, bottom, top, body, cap, null, 0);
    }

    void stick(int side, double z, double length, double width, double bottom, double height, ResourceLocation texture) {
        var low = rectangle(side, -length / 2, z - width / 2, length / 2, z + width / 2, bottom);
        var high = rectangle(side, -length / 2, z - width / 2, length / 2, z + width / 2, bottom + height);
        for (int i = 0; i < 4; i++) {
            int j = (i + 1) % 4;
            faces.add(new Face(new Vertex[]{low[i], low[j], high[j], high[i]}, texture,
                0, 0, i % 2 == 0 ? 1 : .08f, .15f, 0xffb8b8b8, false));
        }
        faces.add(new Face(high, texture, 0, 0, 1, 1, 0xffffffff, false));
    }

    void endRodStick(int side, double z, double length, double width, double bottom, double height) {
        double shaft = length * .725;
        int body = 0xffddd5e0;
        box(side, 0, z, shaft, width / 2, bottom, bottom + height / 2, body, body);
        var p = rectangle(side, -shaft / 2, z - width / 4, shaft / 2, z + width / 4, bottom + height / 2 + .01);
        faces.add(new Face(new Vertex[]{p[3], p[0], p[1], p[2]},
            new ResourceLocation("minecraft:textures/blocks/end_rod.png"),
            .5f / 16f, .5f / 16f, 1.5f / 16f, 14.5f / 16f, 0xffffffff, false));
        box(side, shaft / 2 - 2, z, Math.max(4, width * .9), width, bottom, bottom + height, body, body);
    }

    private void texturedBox(int side, double x, double z, double w, double d, double bottom, double top,
                             ResourceLocation texture, int color, double tileWidth) {
        box(side, x, z, w, d, bottom, top, color, color, texture, tileWidth);
    }

    private void box(int side, double x, double z, double w, double d, double bottom, double top, int body, int cap,
                     ResourceLocation texture, double tileWidth) {
        Vertex[] low = rectangle(side, x - w / 2, z - d / 2, x + w / 2, z + d / 2, bottom);
        Vertex[] high = rectangle(side, x - w / 2, z - d / 2, x + w / 2, z + d / 2, top);
        float vSide = texture == null ? 0 : (float) Math.min(1, (top - bottom) / (tileWidth * ratio));
        for (int i = 0; i < 4; i++) {
            int j = (i + 1) % 4;
            Vertex[] quad = {low[i], low[j], high[j], high[i]};
            int shaded = shade(body, i == 0 || i == 3 ? .74 : .9);
            if (texture == null) solid(quad, shaded);
            else {
                float uSide = (float) Math.min(1, (i % 2 == 0 ? w : d) / tileWidth);
                faces.add(new Face(quad, texture, 0, 0, uSide, vSide, shaded, false));
            }
        }
        if (texture == null) solid(high, cap);
        else faces.add(new Face(high, texture, 0, 0, (float) Math.min(1, w / tileWidth),
            (float) Math.min(1, d / (tileWidth * ratio)), cap, false));
    }

    static int shade(int color, double scale) {
        return (color & 0xff000000) | (int) (((color >> 16) & 255) * scale) << 16
            | (int) (((color >> 8) & 255) * scale) << 8 | (int) ((color & 255) * scale);
    }

    void flat(int side, double x0, double z0, double x1, double z1, double h, int color) {
        solid(rectangle(side, x0, z0, x1, z1, h), color);
    }
    private void solid(Vertex[] vertices, int color) {
        faces.add(new Face(vertices, null, 0, 0, 1, 1, color, false));
    }
    private void contact(int side, double x, double z, double w, double d) {
        faces.add(new Face(rectangle(side, x - w / 2 - 1, z - d / 2 - 1, x + w / 2 + 1, z + d / 2 + 1, .1),
            null, 0, 0, 1, 1, 0x33000000, true));
    }
    void face(int tile, int side, double x, double z, double w) {
        double d = w * ratio;
        solid(rectangle(side, x - w / 2, z - d / 2, x + w / 2, z + d / 2, .3), 0xfff4f0e5);
        artwork(rectangle(side, x - w / 2 + 1, z - d / 2 + 1, x + w / 2 - 1, z + d / 2 - 1, .4),
            tile, false, false, (float) ((d - 2) / (w - 2)), false);
    }

    void face(Vertex[] vertices, int tile, float aspect, boolean glass) {
        artwork(vertices, tile, false, false, aspect, glass);
    }

    private void artwork(Vertex[] vertices, int tile, boolean back, boolean dim, float aspect, boolean glass) {
        if (back || tile < 0) {
            faces.add(new Face(vertices, backTexture, 0, 0, 1, 1, backColor, false));
            faces.add(new Face(vertices, ClientPresets.back(glass ? glassAppearance.backPreset() : appearance.backPreset(), BACK),
                0, 0, 1, 1, 0xffffffff, false));
            return;
        }
        var crop = TileFaces.crop(aspect);
        int color = dim ? 0xffa5afa9 : 0xffffffff;
        faces.add(new Face(vertices, faceset.texture(tile), crop.u(), crop.v(), 1 - crop.u(), 1 - crop.v(),
            color, false));
    }
    private static Vertex[] rectangle(int side, double x0, double z0, double x1, double z1, double h) {
        return new Vertex[]{vertex(side, x0, z0, h), vertex(side, x1, z0, h), vertex(side, x1, z1, h), vertex(side, x0, z1, h)};
    }
    static Vertex vertex(int side, double x, double z, double h) {
        return switch (side) {
            case 1 -> new Vertex(z, -x, h);
            case 2 -> new Vertex(-x, -z, h);
            case 3 -> new Vertex(-z, x, h);
            default -> new Vertex(x, z, h);
        };
    }

}
