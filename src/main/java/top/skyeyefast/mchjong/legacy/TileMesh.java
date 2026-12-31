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
    private final TableAppearance appearance;
    private final ResourceLocation material;
    private static final ResourceLocation PLAIN = new ResourceLocation("mchjong:textures/tile/plain.png");
    private static final ResourceLocation BACK = new ResourceLocation("mchjong:textures/tile/back.png");

    private record Vertex(float x, float y, float z, float u, float v, float nx, float ny, float nz, boolean bevel) {}
    private static final List<Vertex> BODY = new ArrayList<>(), REAR = new ArrayList<>(),
        PLATE = new ArrayList<>(), PATTERN = new ArrayList<>();
    static {
        band(REAR, CAP, -D, RIM, -.0343f);
        band(REAR, RIM, -.0343f, RIM, -.011f);
        band(BODY, RIM, -.011f, RIM, .0255f);
        cap(REAR, -D, true);
        cap(PLATE, .0255f, true);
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
            nx /= length;
            ny /= length;
            nz /= length;
            float u0 = distance[i] / distance[8], u1 = distance[i+1] / distance[8];
            layer.add(new Vertex(a[2*i], a[2*i+1], z0, u0, 0, nx, ny, nz, a != b));
            layer.add(new Vertex(a[2*j], a[2*j+1], z0, u1, 0, nx, ny, nz, a != b));
            layer.add(new Vertex(b[2*j], b[2*j+1], z1, u1, 1, nx, ny, nz, a != b));
            layer.add(new Vertex(b[2*i], b[2*i+1], z1, u0, 1, nx, ny, nz, a != b));
        }
    }

    private static void cap(List<Vertex> layer, float z, boolean back) {
        for (int[] quad : QUADS) for (int i = 0; i < 4; i++) {
            int corner = quad[back ? 3 - i : i];
            float x = CAP[2*corner], y = CAP[2*corner+1];
            layer.add(new Vertex(x, y, z, .5f - x / (2 * W - .003f), .5f - y / (2 * H - .003f),
                0, 0, back ? -1 : 1, false));
        }
    }

    private record Pose(Vec3d p, double cy, double sy, double cp, double sp, boolean highlight, boolean glass) {}
    private final List<Pose> opaqueTiles = new ArrayList<>(), glassTiles = new ArrayList<>();
    private final Map<ResourceLocation, List<Pose>> opaqueFaces = new LinkedHashMap<>(),
        glassFaces = new LinkedHashMap<>(), glassRearFaces = new LinkedHashMap<>(),
        projectedFaces = new LinkedHashMap<>();
    private final TileFaces faceset;
    private final TableAppearance glassAppearance;
    private final ResourceLocation glassMaterial;
    private final double sx, sy, sz;
    private final List<Vertex> artwork, rearArtwork;
    private boolean item;

    static ResourceLocation material(Equipment.Material material) {
        return new ResourceLocation("mchjong:textures/tile_material/" + material.texture() + ".png");
    }

    TileMesh(TileDimensions dimensions, TileFaces faceset, TableAppearance appearance) {
        this.appearance = appearance;
        this.glassAppearance = appearance.forGlass();
        this.material = material(appearance.material());
        this.glassMaterial = material(Equipment.Material.GLASS);
        this.faceset = faceset;
        sx = dimensions.width() / (2 * W);
        sy = dimensions.height() / (2 * H);
        sz = dimensions.depth() / (2 * D);
        float w = .048f, h = .073f;
        var crop = TileFaces.crop(h / w * dimensions.ratio() / TileDimensions.CANONICAL.ratio());
        float u = crop.u(), v = crop.v();
        artwork = List.of(new Vertex(-w, -h, D, u, 1-v, 0, 0, 1, false), new Vertex(w, -h, D, 1-u, 1-v, 0, 0, 1, false),
            new Vertex(w, h, D, 1-u, v, 0, 0, 1, false), new Vertex(-w, h, D, u, v, 0, 0, 1, false));
        // Mirrored engraving visible from behind a Washizu glass tile.
        rearArtwork = List.of(new Vertex(w, -h, -D - .0002f, u, 1-v, 0, 0, -1, false),
            new Vertex(-w, -h, -D - .0002f, 1-u, 1-v, 0, 0, -1, false),
            new Vertex(-w, h, -D - .0002f, 1-u, v, 0, 0, -1, false),
            new Vertex(w, h, -D - .0002f, u, v, 0, 0, -1, false));
    }

    private void add(int tile, Vec3d pos, double yaw, double pitch, boolean highlight, boolean glass) {
        var pose = new Pose(pos, Math.cos(yaw), Math.sin(yaw), Math.cos(pitch), Math.sin(pitch), highlight, glass);
        (glass ? glassTiles : opaqueTiles).add(pose);
        // A closed hand and a wall never request an engraving, even under a free camera.
        if (tile >= 0) {
            var tex = faceset.texture(tile, !item);
            if (glass) {
                glassFaces.computeIfAbsent(tex, _ -> new ArrayList<>()).add(pose);
                glassRearFaces.computeIfAbsent(tex, _ -> new ArrayList<>()).add(pose);
            } else {
                opaqueFaces.computeIfAbsent(tex, _ -> new ArrayList<>()).add(pose);
            }
        }
    }

    void place(ChineseTableScene.Piece piece, double lift, boolean highlight) {
        place(piece, lift, highlight, 0, false);
    }

    void place(ChineseTableScene.Piece piece, double lift, boolean highlight, float lean) {
        place(piece, lift, highlight, lean, false);
    }

    void place(ChineseTableScene.Piece piece, double lift, boolean highlight, float lean, boolean glass) {
        add(piece.back() && !glass ? -1 : piece.tile(), SeatedLean.center(piece, lean).add(0, lift, 0),
            Math.toRadians(piece.yaw()), Math.toRadians(SeatedLean.pitch(piece, lean)), highlight, glass);
    }

    void place(TableAnimator.Sample sample, Vec3d extraOffset, double lift, boolean highlight, float lean, boolean glass) {
        boolean applyLean = lean > 0 && !sample.flat() && sample.pitch() == 0;
        Vec3d pos = sample.position();
        double pitch = sample.pitch();
        if (applyLean) {
            double yawRad = Math.toRadians(sample.yaw());
            double pitchRad = Math.toRadians(-lean);
            double half = sample.dimensions().height() / 2.0;
            double z = half * Math.sin(pitchRad);
            pos = pos.add(z * Math.sin(yawRad), half * (Math.cos(pitchRad) - 1), z * Math.cos(yawRad));
            pitch = -lean;
        }
        add(sample.back() && !glass ? -1 : sample.tile(), pos.add(extraOffset).add(0, lift, 0),
            Math.toRadians(sample.yaw()), Math.toRadians(pitch), highlight, glass);
    }

    void place(PublicBoard.Pose pose) {
        add(pose.tile(), pose.position(), pose.yaw(), pose.tilt() * Math.PI / 2, false, pose.glass());
    }

    void place(int tile, Vec3d position, double yaw, double pitch, boolean glass) {
        add(tile, position, yaw, pitch, false, glass);
    }

    void placeProjectedFace(TableAnimator.Sample sample) {
        if (sample.tile() < 0) return;
        Vec3d outward = TableGeometry.orient(0, 0, 1, sample.seat());
        Vec3d pos = sample.position().subtract(outward.scale(sample.dimensions().depth() / 2.0 + 0.005 + sample.dimensions().height() / 2.0));
        double yaw = Math.toRadians(sample.yaw());
        double pitch = -Math.PI / 2.0;
        var pose = new Pose(new Vec3d(pos.x, TableGeometry.FELT_Y + 0.002, pos.z),
            Math.cos(yaw), Math.sin(yaw), Math.cos(pitch), Math.sin(pitch), false, true);
        projectedFaces.computeIfAbsent(faceset.texture(sample.tile(), !item), _ -> new ArrayList<>()).add(pose);
    }

    void deal(RiichiView view, ChineseTableScene.Piece target,
              double fraction, long started, long now, float lean) {
        deal(view, target, fraction, started, now, lean, false, false);
    }

    void deal(RiichiView view, ChineseTableScene.Piece target,
              double fraction, long started, long now, float lean, boolean holeWall, boolean glass) {
        double progress = ImmersiveMotion.smooth(fraction);
        Vec3d from;
        double startYaw;
        if (holeWall) {
            var source = RiichiTableScene.holePiece(view, target.seat(), target.index());
            from = source.position();
            startYaw = source.yaw();
        } else {
            int players = view.rules().players(), offset = Math.floorMod(target.seat() - view.dealer(), players);
            int index = target.index();
            int slot = index < 12 ? index / 4 * players * 4 + offset * 4 + index % 4
                : index == 12 ? 12 * players + offset : 13 * players;
            var source = RiichiTableScene.wallPiece(view, slot, true);
            from = source.position();
            startYaw = source.yaw();
        }
        var center = from.add(SeatedLean.center(target, lean).subtract(from).scale(progress)).add(0,
            fraction == 0 ? WallLift.offset(started, now) : Math.sin(Math.PI * fraction) * .16, 0);
        double yaw = Math.toRadians(startYaw + Math.IEEEremainder(target.yaw() - startYaw, 360) * progress);
        double pitch = Math.toRadians(90 + (SeatedLean.pitch(target, lean) - 90) * progress);
        add(fraction < .45 || (target.back() && !glass) ? -1 : target.tile(), center, yaw, pitch, false, glass);
    }

    static void item(net.minecraft.item.ItemStack stack) {
        var appearance = new TableAppearance(Equipment.Material.OAK, -1, false, Equipment.material(stack),
            Equipment.color(stack), Equipment.preset(stack), -1, false, Equipment.backPreset(stack));
        var mesh = new TileMesh(TileDimensions.CANONICAL, TileFaces.of(null, appearance), appearance);
        int tile = Equipment.tileId(stack);
        mesh.item = true;
        mesh.add(tile, new Vec3d(0, TableGeometry.FELT_Y, 0), 0, 0, false,
            appearance.material() == Equipment.Material.GLASS);
        mesh.draw(tile < 0);
        GlStateManager.enableLighting();
    }

    void draw() { draw(false); }

    private void draw(boolean blank) {
        GlStateManager.disableLighting();
        GlStateManager.enableCull();
        GlStateManager.enableDepth();
        GlStateManager.depthMask(true);
        GlStateManager.enableTexture2D();
        GlStateManager.color(1, 1, 1, 1);
        GlStateManager.enableBlend();
        GlStateManager.blendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        if (!opaqueTiles.isEmpty()) {
            draw(blank ? material : PLAIN, PLATE, opaqueTiles, blank ? appearance.material().tint : 0xffffffff);
            opaqueFaces.forEach((texture, poses) -> draw(texture, artwork, poses, 0xffffffff));
            boolean painted = appearance.back() >= 0 && appearance.material() != Equipment.Material.GLASS;
            draw(painted ? PLAIN : material, REAR, opaqueTiles, appearance.backTint());
            draw(material, BODY, opaqueTiles, appearance.bodyTint());
            draw(ClientPresets.back(appearance.backPreset(), BACK), PATTERN, opaqueTiles, 0xffffffff);
        }
        if (!glassTiles.isEmpty()) {
            glassFaces.forEach((texture, poses) -> draw(texture, artwork, poses, 0xd8ffffff));
            glassRearFaces.forEach((texture, poses) -> draw(texture, rearArtwork, poses, 0xc0ffffff));
            draw(glassMaterial, REAR, glassTiles, glassAppearance.backTint());
            draw(glassMaterial, BODY, glassTiles, glassAppearance.bodyTint());
            draw(ClientPresets.back(appearance.backPreset(), BACK), PATTERN, glassTiles, 0x80ffffff);
        }
        if (!projectedFaces.isEmpty()) {
            projectedFaces.forEach((texture, poses) -> draw(texture, artwork, poses, 0xe8ffffff));
        }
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
            boolean rotate = pose.sp > 0 && (layer == PATTERN || layer == REAR);
            for (var vertex : layer) {
                double x = vertex.x * sx, y = vertex.y * sy, z = vertex.z * sz;
                double depth = z * pose.cp + y * pose.sp;
                double up = vertex.ny * pose.cp - vertex.nz * pose.sp;
                double nz = vertex.nz * pose.cp + vertex.ny * pose.sp;
                int c = pose.highlight && vertex.bevel ? MahjongUi.GOLD
                    : item ? ImmersiveTable.shade(color, .83 + .17 * up)
                    : TableLighting.shade(color, vertex.nx * pose.cy + nz * pose.sy, up,
                        nz * pose.cy - vertex.nx * pose.sy);
                boolean flip = rotate && vertex.nz == -1;
                out.pos(p.x + x * pose.cy + depth * pose.sy, p.y - TableGeometry.FELT_Y + y * pose.cp - z * pose.sp,
                    p.z + depth * pose.cy - x * pose.sy).tex(flip ? 1 - vertex.u : vertex.u, flip ? 1 - vertex.v : vertex.v)
                    .color(c >> 16 & 255, c >> 8 & 255, c & 255, c >>> 24).endVertex();
            }
        }
        tess.draw();
    }
}
