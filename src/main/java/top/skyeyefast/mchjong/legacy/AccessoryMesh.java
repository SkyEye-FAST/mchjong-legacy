package top.skyeyefast.mchjong.legacy;

import java.util.ArrayList;
import net.minecraft.util.math.Vec3d;

/** Folded cloth and the two printed, double-sided payment media. */
final class AccessoryMesh extends FurnitureShape {
    AccessoryMesh() {
        bevel("felt", -.3125f, .1875f, -.28125f, .3125f, .24375f, .28125f, .015625f, 0xffc7c7c7);
        bevel("felt", -.3f, .235f, -.28125f, .3f, .3f, .28125f, .015625f, -1, false);
        face("cloth_folded", .284375f, .265625f, .3f, true);
    }

    AccessoryMesh(boolean card, int points) {
        float x = card ? .32f : .35f, z = card ? .20f : .03f, y = card ? .006f : .025f;
        String surface = (card ? "scoring_card/" : "point_stick/") + points;
        box("plate", -x, 0, -z, x, y, z, 0xffeee9da, false, false);
        face(surface, x, z, y, true);
        face(surface, x, z, 0, false);
    }

    private void face(String surface, float x, float z, float y, boolean top) {
        var vertices = surfaces.computeIfAbsent(surface, _ -> new ArrayList<>());
        for (int i = 0; i < 4; i++) {
            float u = i == 1 || i == 2 ? 1 : 0, v = (i < 2) == top ? 1 : 0;
            vertices.add(new Vertex(new Vec3d((2 * u - 1) * x, y, (2 * v - 1) * z), u, v, -1));
        }
    }
}
