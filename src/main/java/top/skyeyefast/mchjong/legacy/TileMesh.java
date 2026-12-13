package top.skyeyefast.mchjong.legacy;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.Vec3d;
import org.lwjgl.opengl.GL11;
import top.skyeyefast.mchjong.engine.RiichiView;

/** The main mod's clipped tile envelope, in blocks, batched by material for the seated view. */
final class TileMesh {
    private static final float W = TileDimensions.CANONICAL.width() / 2, H = TileDimensions.CANONICAL.height() / 2;
    private static final float D = TileDimensions.CANONICAL.depth() / 2;
    private static final float[] RIM = ring(W, H, .003f), CAP = ring(W - .0015f, H - .0015f, .002f);
    private static final int[][] QUADS = {{0,1,4,5}, {1,2,3,4}, {5,6,7,0}};
    private static final ResourceLocation BONE = new ResourceLocation("mchjong:textures/tile_material/bone.png");
    private static final ResourceLocation PLAIN = new ResourceLocation("mchjong:textures/tile/plain.png");
    private static final ResourceLocation BACK = new ResourceLocation("mchjong:textures/tile/back.png");

    private record Vertex(float x, float y, float z, float u, float v, float ny, float nz, boolean bevel) {}
    private static final List<Vertex> BODY = new ArrayList<>(), PLATE = new ArrayList<>(), PATTERN = new ArrayList<>();
    static {
        band(BODY, CAP, -D, RIM, -.0343f);
        band(BODY, RIM, -.0343f, RIM, -.011f);
        band(BODY, RIM, -.011f, RIM, .0255f);
        cap(BODY, -D, true);
        band(PLATE, RIM, .0255f, RIM, .0343f);
        band(PLATE, RIM, .0343f, CAP, .0359f);
        cap(PLATE, .0359f, false);
        cap(PATTERN, -D - .0001f, true);
    }

    private static float[] ring(float w, float h, float r) {
        return new float[]{-w+r,-h, w-r,-h, w,-h+r, w,h-r, w-r,h, -w+r,h, -w,h-r, -w,-h+r};
    }

    private static void band(List<Vertex> layer, float[] a, float z0, float[] b, float z1) {
        float[] distance = new float[9];
        for (int i = 0; i < 8; i++) {
            int j = (i + 1) % 8;
            distance[i + 1] = distance[i] + (float) Math.hypot(a[2*j] - a[2*i], a[2*j+1] - a[2*i+1]);
        }
        for (int i = 0; i < 8; i++) {
            int j = (i + 1) % 8;
            float dx = a[2*j] - a[2*i], dy = a[2*j+1] - a[2*i+1];
            float nx = dy * (z1 - z0), ny = -dx * (z1 - z0);
            float nz = dx * (b[2*j+1] - a[2*i+1]) - dy * (b[2*j] - a[2*i]);
            float length = (float) Math.sqrt(nx*nx + ny*ny + nz*nz);
            ny /= length;
            nz /= length;
            float u0 = distance[i] / distance[8], u1 = distance[i+1] / distance[8];
            layer.add(new Vertex(a[2*i], a[2*i+1], z0, u0, 0, ny, nz, a != b));
            layer.add(new Vertex(a[2*j], a[2*j+1], z0, u1, 0, ny, nz, a != b));
            layer.add(new Vertex(b[2*j], b[2*j+1], z1, u1, 1, ny, nz, a != b));
            layer.add(new Vertex(b[2*i], b[2*i+1], z1, u0, 1, ny, nz, a != b));
        }
    }

    private static void cap(List<Vertex> layer, float z, boolean back) {
        for (int[] quad : QUADS) for (int i = 0; i < 4; i++) {
            int corner = quad[back ? 3 - i : i];
            float x = CAP[2*corner], y = CAP[2*corner+1];
            layer.add(new Vertex(x, y, z, .5f - x / (2 * W - .003f), .5f - y / (2 * H - .003f),
                0, back ? -1 : 1, false));
        }
    }

    private record Pose(Vec3d p, double cy, double sy, double cp, double sp, boolean highlight) {}
    private final List<Pose> tiles = new ArrayList<>();
    private final Map<ResourceLocation, List<Pose>> faces = new LinkedHashMap<>();
    private final TileFaces faceset;
    private final double sx, sy, sz;
    private final List<Vertex> artwork;

    TileMesh(TileDimensions dimensions, TileFaces faceset) {
        this.faceset = faceset;
        sx = dimensions.width() / (2 * W);
        sy = dimensions.height() / (2 * H);
        sz = dimensions.depth() / (2 * D);
        float w = .048f, h = .073f;
        var crop = TileFaces.crop(h / w * dimensions.ratio() / TileDimensions.CANONICAL.ratio());
        float u = crop.u(), v = crop.v();
        artwork = List.of(new Vertex(-w, -h, D, u, 1-v, 0, 1, false), new Vertex(w, -h, D, 1-u, 1-v, 0, 1, false),
            new Vertex(w, h, D, 1-u, v, 0, 1, false), new Vertex(-w, h, D, u, v, 0, 1, false));
    }

    private void add(int tile, Vec3d pos, double yaw, double pitch, boolean highlight) {
        var pose = new Pose(pos, Math.cos(yaw), Math.sin(yaw), Math.cos(pitch), Math.sin(pitch), highlight);
        tiles.add(pose);
        // A closed hand and a wall never request an engraving, even under a free camera.
        if (tile >= 0) faces.computeIfAbsent(faceset.texture(tile), key -> new ArrayList<>()).add(pose);
    }

    void place(ChineseTableScene.Piece piece, double lift, boolean highlight) {
        add(piece.back() ? -1 : piece.tile(), piece.position().add(0, lift, 0),
            Math.toRadians(piece.yaw()), Math.toRadians(piece.pitch()), highlight);
    }

    void deal(RiichiView view, ChineseTableScene.Piece target,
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
        add(fraction < .45 || target.back() ? -1 : target.tile(), center, yaw, pitch, false);
    }

    void draw() {
        GlStateManager.disableLighting();
        GlStateManager.enableCull();
        GlStateManager.enableDepth();
        GlStateManager.depthMask(true);
        GlStateManager.enableTexture2D();
        GlStateManager.color(1, 1, 1, 1);
        draw(BONE, BODY, tiles, ImmersiveTable.BONE_COLOR);
        draw(PLAIN, PLATE, tiles, 0xffffffff);
        faces.forEach((texture, poses) -> draw(texture, artwork, poses, 0xffffffff));
        GlStateManager.enableBlend();
        GlStateManager.blendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        draw(BACK, PATTERN, tiles, 0xffffffff);
        GlStateManager.disableBlend();
    }

    private void draw(ResourceLocation texture, List<Vertex> layer, List<Pose> poses, int color) {
        if (poses.isEmpty()) return;
        Minecraft.getMinecraft().getTextureManager().bindTexture(texture);
        var tess = Tessellator.getInstance();
        var out = tess.getBuffer();
        out.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX_COLOR);
        for (var pose : poses) {
            var p = pose.p;
            boolean rotate = pose.sp > 0 && (layer == PATTERN || layer == BODY);
            for (var vertex : layer) {
                double x = vertex.x * sx, y = vertex.y * sy, z = vertex.z * sz;
                double depth = z * pose.cp + y * pose.sp;
                double up = vertex.ny * pose.cp - vertex.nz * pose.sp;
                int c = pose.highlight && vertex.bevel ? MahjongUi.GOLD
                    : ImmersiveTable.shade(color, .83 + .17 * up);
                boolean flip = rotate && vertex.nz == -1;
                out.pos(p.x + x * pose.cy + depth * pose.sy, p.y - TableGeometry.FELT_Y + y * pose.cp - z * pose.sp,
                    p.z + depth * pose.cy - x * pose.sy).tex(flip ? 1 - vertex.u : vertex.u, flip ? 1 - vertex.v : vertex.v)
                    .color(c >> 16 & 255, c >> 8 & 255, c & 255, 255).endVertex();
            }
        }
        tess.draw();
    }
}
