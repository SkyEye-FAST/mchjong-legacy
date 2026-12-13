package top.skyeyefast.mchjong.legacy;

import java.util.ArrayList;
import net.minecraft.util.math.Vec3d;

/** Each face of the foot, body, lid and clasp occupies its own rectangle on the 64-pixel atlas. */
final class MahjongBoxMesh extends FurnitureShape {
    MahjongBoxMesh() {
        part(-12, 0, -9, 24, 1, 18, 24,0, 24,0, 24,38, 0,38, 0,39, 18,39);
        part(-11, 1, -8, 22, 7, 16, 24,0, 24,0, 22,18, 0,18, 0,25, 16,25);
        part(-12, 8, -9, 24, 3, 18, 24,0, 0,0, 24,32, 0,32, 0,35, 18,35);
        part(-1, 5, 8, 2, 4, 2, 52,0, 50,0, 50,2, 54,2, 48,2, 52,2);

        // The lid carries an inset Kansai Green Dragon at 1.75 times the canonical tile size.
        float top = 11 / 32f, face = top - .055f + 1.75f * .0359f;
        float x = 1.75f * TileDimensions.CANONICAL.width() / 2, z = 1.75f * TileDimensions.CANONICAL.height() / 2;
        bevel("plate", -x, top - .001f, -z, x, face, z, .003f, -1);
        x = .048f * 1.75f;
        z = .073f * 1.75f;
        float y = top - .055f + 1.75f * TileDimensions.CANONICAL.depth() / 2;
        face("green_dragon", 0, 0, 64, 64, -x,y,z, x,y,z, x,y,-z, -x,y,-z);
    }

    private void part(int x, int y, int z, int width, int height, int depth, int... uv) {
        float x0 = x / 32f, y0 = y / 32f, z0 = z / 32f;
        float x1 = (x + width) / 32f, y1 = (y + height) / 32f, z1 = (z + depth) / 32f;
        face("mahjong_box", uv[0], uv[1], width, depth, x0,y0,z0, x1,y0,z0, x1,y0,z1, x0,y0,z1);
        face("mahjong_box", uv[2], uv[3], width, depth, x0,y1,z1, x1,y1,z1, x1,y1,z0, x0,y1,z0);
        face("mahjong_box", uv[4], uv[5], width, height, x1,y0,z0, x0,y0,z0, x0,y1,z0, x1,y1,z0);
        face("mahjong_box", uv[6], uv[7], width, height, x0,y0,z1, x1,y0,z1, x1,y1,z1, x0,y1,z1);
        face("mahjong_box", uv[8], uv[9], depth, height, x0,y0,z0, x0,y0,z1, x0,y1,z1, x0,y1,z0);
        face("mahjong_box", uv[10], uv[11], depth, height, x1,y0,z1, x1,y0,z0, x1,y1,z0, x1,y1,z1);
    }

    private void face(String surface, int u, int v, int width, int height, float... p) {
        var layer = surfaces.computeIfAbsent(surface, key -> new ArrayList<>());
        var a = new Vec3d(p[3]-p[0], p[4]-p[1], p[5]-p[2]);
        var b = new Vec3d(p[9]-p[0], p[10]-p[1], p[11]-p[2]);
        double brightness = .8 + .2 * a.crossProduct(b).normalize().y;
        for (int i = 0; i < 4; i++) {
            var pos = new Vec3d(p[3*i], p[3*i+1], p[3*i+2]);
            layer.add(new Vertex(pos, (u + (i == 1 || i == 2 ? width : 0)) / 64f,
                (v + (i < 2 ? height : 0)) / 64f, ImmersiveTable.shade(-1, brightness)));
        }
    }
}
