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
    ImmersiveTable(TileDimensions dimensions) { this.dimensions = dimensions; ratio = dimensions.ratio(); }
    double thickness(double width) { return width * dimensions.depth() / dimensions.width(); }
    static final int BONE_COLOR = 0xffe7dfca;
    private static final int backColor = BONE_COLOR, bodyColor = BONE_COLOR;
    private static final ResourceLocation BONE = new ResourceLocation("mchjong:textures/tile_material/bone.png");
    private static final ResourceLocation BACK = new ResourceLocation("mchjong:textures/tile/back.png");
    private static final ResourceLocation CLOTH = new ResourceLocation("mchjong:textures/furniture/cloth_pattern.png");
    record Vertex(double x, double z, double h) {}
    record Face(Vertex[] vertices, ResourceLocation texture, float u0, float v0, float u1, float v1, int color, boolean contact) {
        double depth() {
            double sum = 0;
            for (var v : vertices) sum += .694 * v.z() + .72 * v.h();
            return sum / 4;
        }
    }
    private final List<Face> faces = new ArrayList<>();
    int size() { return faces.size(); }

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
        faces.add(new Face(rectangle(side, x0, z0, x1, z1, h),
            CLOTH, 0, 0, 1, 1, 0xffffffff, false));
    }

    void paint() {
        paint(v -> TableProjection.project(v.x(), v.z(), v.h()), Face::depth, true);
    }

    void place(ChineseTableScene.Piece piece, double lift, boolean highlight) {
        int first = size();
        double width = dimensions.width() * 320;
        if (highlight) {
            double half = width / 2 + 2, depth = piece.flat() ? half * ratio : thickness(width) / 2 + 2;
            flat(0, -half, -depth, half, depth, .2, MahjongUi.GOLD);
        }
        if (piece.flat()) tile(piece.tile(), 0, 0, 0, width, piece.back(), false, false, 0);
        else standing(piece.tile(), 0, 0, 0, width);
        double angle = Math.toRadians(piece.yaw()), c = Math.cos(angle), s = Math.sin(angle);
        var p = piece.position();
        double base = (p.y - TableGeometry.FELT_Y + lift) * 320
            - (piece.flat() ? thickness(width) : width * ratio) / 2;
        // The physical mesh has a narrow bevel. Preserve a seam even between adjacent opaque tiles.
        transformFrom(first, v -> new Vertex(p.x * 320 + .965 * c * v.x() + .98 * s * v.z(),
            p.z * 320 + .98 * c * v.z() - .965 * s * v.x(), base + v.h()));
    }

    void deal(top.skyeyefast.mchjong.engine.RiichiView view, ChineseTableScene.Piece target,
              double fraction, long started, long now) {
        int players = view.rules().players(), offset = Math.floorMod(target.seat() - view.dealer(), players);
        int index = target.index();
        int slot = index < 12 ? index / 4 * players * 4 + offset * 4 + index % 4
            : index == 12 ? 12 * players + offset : 13 * players;
        var source = RiichiTableScene.wallPiece(view, slot, true);
        double progress = ImmersiveMotion.smooth(fraction);
        var from = source.position();
        var center = from.add(target.position().subtract(from).scale(progress)).add(0,
            fraction == 0 ? WallLift.offset(started, now) : Math.sin(Math.PI * fraction) * .16, 0);
        double yaw = Math.toRadians(source.yaw() + Math.IEEEremainder(target.yaw() - source.yaw(), 360) * progress);
        double pitch = Math.toRadians(90 + (target.pitch() - 90) * progress);
        double cy = Math.cos(yaw), sy = Math.sin(yaw), cp = Math.cos(pitch), sp = Math.sin(pitch);
        int first = size();
        standing(fraction < .45 ? -1 : target.tile(), 0, 0, 0, dimensions.width() * 320);
        transformFrom(first, v -> {
            double h = v.h() - dimensions.height() * 160;
            double z = v.z() * cp + h * sp;
            return new Vertex(center.x * 320 + v.x() * cy + z * sy, center.z * 320 + z * cy - v.x() * sy,
                (center.y - TableGeometry.FELT_Y) * 320 + h * cp - v.z() * sp);
        });
    }

    void paint(Function<Vertex, TableProjection.Point> projection, ToDoubleFunction<Face> depth, boolean useDepth) {
        faces.sort(Comparator.comparingInt((Face face) -> face.contact() ? 0 : 1).thenComparingDouble(depth));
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
        double w = sideways ? width * ratio : width, d = sideways ? width : width * ratio;
        double top = h + thickness(width);
        double scale = thickness(width) / TileDimensions.CANONICAL.depth();
        double backLayer = ((-.011f) + TileDimensions.CANONICAL.depth() / 2) * scale;
        double bodyLayer = (.0255f - (-.011f)) * scale;
        double faceLayer = thickness(width) - backLayer - bodyLayer;
        boolean showBack = back || tile < 0;
        double bottomLayer = showBack ? faceLayer : backLayer;
        int faceColor = dim ? 0xffb1b9b2 : 0xfff4f0e5;
        int bottomColor = showBack ? faceColor : backColor;
        int topColor = showBack ? backColor : faceColor;
        contact(side, x, z, w, d);
        if (showBack) {
            box(side, x, z, w, d, h, h + bottomLayer, bottomColor, bottomColor);
            texturedBox(side, x, z, w, d, h + bottomLayer, h + bottomLayer + bodyLayer, BONE, bodyColor, width);
            texturedBox(side, x, z, w, d, h + bottomLayer + bodyLayer, top, BONE, topColor, width);
        } else {
            texturedBox(side, x, z, w, d, h, h + bottomLayer, BONE, bottomColor, width);
            texturedBox(side, x, z, w, d, h + bottomLayer, h + bottomLayer + bodyLayer, BONE, bodyColor, width);
            box(side, x, z, w, d, h + bottomLayer + bodyLayer, top, topColor, topColor);
        }
        Vertex[] face = rectangle(side, x - w / 2 + 1, z - d / 2 + 1, x + w / 2 - 1, z + d / 2 - 1, top + .2);
        if (sideways) face = new Vertex[]{face[1], face[2], face[3], face[0]};
        artwork(face, tile, back, dim, (float) ((width * ratio - 2) / (width - 2)));
    }

    void standing(int tile, int side, double x, double z, double w) {
        double d = thickness(w), h = w * ratio;
        double scale = thickness(w) / TileDimensions.CANONICAL.depth();
        double coreBack = (-.011f) * scale, coreFront = .0255f * scale;
        contact(side, x, z, w, d);
        texturedBox(side, x, z + (coreBack - d / 2) / 2, w, coreBack + d / 2, 0, h, BONE, backColor, w);
        texturedBox(side, x, z + (coreBack + coreFront) / 2, w, coreFront - coreBack, 0, h, BONE, bodyColor, w);
        // Keep the opaque face plate closed so its rear is visible through glass.
        box(side, x, z + (coreFront + d / 2) / 2, w, d / 2 - coreFront, 0, h, 0xfff4f0e5, 0xfff4f0e5);
        artwork(new Vertex[]{vertex(side, x + w / 2.0 - 1, z - d / 2 - .1, h - 2),
            vertex(side, x - w / 2.0 + 1, z - d / 2 - .1, h - 2),
            vertex(side, x - w / 2.0 + 1, z - d / 2 - .1, 2),
            vertex(side, x + w / 2.0 - 1, z - d / 2 - .1, 2)}, -1, true, false, 0);
        var front = new Vertex[]{vertex(side, x - w / 2.0, z + d / 2 + .1, h),
            vertex(side, x + w / 2.0, z + d / 2 + .1, h),
            vertex(side, x + w / 2.0, z + d / 2 + .1, 0),
            vertex(side, x - w / 2.0, z + d / 2 + .1, 0)};
        solid(front, 0xfff4f0e5);
        if (tile >= 0) {
            artwork(new Vertex[]{vertex(side, x - w / 2.0 + 1, z + d / 2 + .2, h - 2),
                vertex(side, x + w / 2.0 - 1, z + d / 2 + .2, h - 2),
                vertex(side, x + w / 2.0 - 1, z + d / 2 + .2, 2),
                vertex(side, x - w / 2.0 + 1, z + d / 2 + .2, 2)}, tile, false, false, (float) ((h - 4) / (w - 2)));
        }
    }

    void box(int side, double x, double z, double w, double d, double bottom, double top, int body, int cap) {
        box(side, x, z, w, d, bottom, top, body, cap, null, 0);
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
    private void artwork(Vertex[] vertices, int tile, boolean back, boolean dim, float aspect) {
        if (back || tile < 0) {
            faces.add(new Face(vertices, BONE, 0, 0, 1, 1, backColor, false));
            faces.add(new Face(vertices, BACK, 0, 0, 1, 1, 0xffffffff, false));
            return;
        }
        float crop = Math.max(0, (1 - aspect / 1.5f) / 2);
        faces.add(new Face(vertices, TableScreen.face(tile), 0, crop, 1, 1 - crop,
            dim ? 0xffa5afa9 : 0xffffffff, false));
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
