package top.skyeyefast.mchjong.legacy;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.util.math.Vec3d;

/** Main mod furniture primitives baked once in table coordinates for the 1.12 renderer. */
class FurnitureShape {
    record Vertex(Vec3d pos, float u, float v, int color) {}
    final Map<String, List<Vertex>> surfaces = new LinkedHashMap<>();
    int side;
    boolean brace;

    private Vec3d transform(double x, double y, double z) {
        if (brace) {
            double angle = Math.toRadians(63.435);
            double dy = Math.cos(angle) * y - Math.sin(angle) * z;
            z = .31 + Math.sin(angle) * y + Math.cos(angle) * z;
            y = .49 + dy;
        }
        return TableGeometry.orient(x, y, z, side);
    }

    void clothTop(float half) {
        var layer = surfaces.computeIfAbsent("cloth", _ -> new ArrayList<>());
        for (int i = 0; i < 4; i++) {
            float u = i == 1 || i == 2 ? 1 : 0, v = i < 2 ? 1 : 0;
            layer.add(new Vertex(new Vec3d((2 * u - 1) * half, TableGeometry.FELT_Y, (2 * v - 1) * half), u, v, -1));
        }
    }

    void box(String out, float x0, float y0, float z0,
            float x1, float y1, float z1, int color) {
        box(out, x0, y0, z0, x1, y1, z1, color, true, true);
    }

    void box(String out, float x0, float y0, float z0,
            float x1, float y1, float z1, int color, boolean top, boolean bottom) {
        sides(out, x0, y0, z0, x1, y1, z1, 0, color, top, bottom);
    }

    /** Inset the bottom footprint to make a solid tapered leg, not a stack of floating cubes. */
    void tapered(String out, float x0, float y0, float z0,
            float x1, float y1, float z1, float inset, int color) {
        sides(out, x0, y0, z0, x1, y1, z1, inset, color, true, true);
    }

    private void sides(String out, float x0, float y0, float z0,
            float x1, float y1, float z1, float inset, int color, boolean top, boolean bottom) {
        float a = x0 + inset, b = x1 - inset, c = z0 + inset, d = z1 - inset;
        quad(out, color, Plane.XY, a,y0,d, b,y0,d, x1,y1,z1, x0,y1,z1);
        quad(out, color, Plane.XY, b,y0,c, a,y0,c, x0,y1,z0, x1,y1,z0);
        if (top) quad(out, color, Plane.XZ, x0,y1,z1, x1,y1,z1, x1,y1,z0, x0,y1,z0);
        if (bottom) quad(out, color, Plane.XZ, a,y0,c, b,y0,c, b,y0,d, a,y0,d);
        quad(out, color, Plane.ZY, b,y0,d, b,y0,c, x1,y1,z0, x1,y1,z1);
        quad(out, color, Plane.ZY, a,y0,c, a,y0,d, x0,y1,z1, x0,y1,z0);
    }

    /** Clipped corners and a sloped top edge catch the light without rounded high-poly meshes. */
    void bevel(String out, float x0, float y0, float z0,
            float x1, float y1, float z1, float radius, int color) {
        bevel(out, x0, y0, z0, x1, y1, z1, radius, color, true);
    }

    void bevel(String out, float x0, float y0, float z0,
            float x1, float y1, float z1, float radius, int color, boolean topCap) {
        float r = Math.min(radius, Math.min((y1 - y0) / 2, Math.min(x1 - x0, z1 - z0) / 4));
        float[] base = ring(x0, z0, x1, z1, r);
        float[] top = ring(x0 + r, z0 + r, x1 - r, z1 - r, r / 2);
        for (int i = 0; i < 8; i++) {
            int j = (i + 1) % 8;
            quad(out, color, wallPlane(i),
                base[2*i],y0,base[2*i+1], base[2*i],y1-r,base[2*i+1],
                base[2*j],y1-r,base[2*j+1], base[2*j],y0,base[2*j+1]);
            quad(out, color, Plane.XZ,
                base[2*i],y1-r,base[2*i+1], top[2*i],y1,top[2*i+1],
                top[2*j],y1,top[2*j+1], base[2*j],y1-r,base[2*j+1]);
        }
        cap(out, base, y0, false, color);
        if (topCap) cap(out, top, y1, true, color);
    }

    /** A continuous mitered rim. Adjacent sides share edges instead of overlapping at the corners. */
    void frame(String out, float inner, float outer,
                              float y0, float y1, float bevel, int color) {
        float[] outside = ring(-outer, -outer, outer, outer, bevel);
        float[] topOutside = ring(-outer + bevel, -outer + bevel, outer - bevel, outer - bevel, bevel / 2);
        float[] inside = ring(-inner, -inner, inner, inner, bevel / 2);
        float[] topInside = ring(-inner - bevel, -inner - bevel, inner + bevel, inner + bevel, bevel / 2);
        float shoulder = y1 - bevel;
        for (int i = 0; i < 8; i++) {
            int j = (i + 1) % 8;
            quad(out, color, wallPlane(i),
                outside[2*i],y0,outside[2*i+1], outside[2*i],shoulder,outside[2*i+1],
                outside[2*j],shoulder,outside[2*j+1], outside[2*j],y0,outside[2*j+1]);
            quad(out, color, Plane.XZ,
                outside[2*i],shoulder,outside[2*i+1], topOutside[2*i],y1,topOutside[2*i+1],
                topOutside[2*j],y1,topOutside[2*j+1], outside[2*j],shoulder,outside[2*j+1]);
            quad(out, color, Plane.XZ,
                topOutside[2*i],y1,topOutside[2*i+1], topInside[2*i],y1,topInside[2*i+1],
                topInside[2*j],y1,topInside[2*j+1], topOutside[2*j],y1,topOutside[2*j+1]);
            quad(out, color, Plane.XZ,
                topInside[2*i],y1,topInside[2*i+1], inside[2*i],shoulder,inside[2*i+1],
                inside[2*j],shoulder,inside[2*j+1], topInside[2*j],y1,topInside[2*j+1]);
            quad(out, color, wallPlane(i),
                inside[2*i],shoulder,inside[2*i+1], inside[2*i],y0,inside[2*i+1],
                inside[2*j],y0,inside[2*j+1], inside[2*j],shoulder,inside[2*j+1]);
            quad(out, color, Plane.XZ,
                outside[2*i],y0,outside[2*i+1], outside[2*j],y0,outside[2*j+1],
                inside[2*j],y0,inside[2*j+1], inside[2*i],y0,inside[2*i+1]);
        }
    }

    private static float[] ring(float x0, float z0, float x1, float z1, float r) {
        return new float[]{x0+r,z0, x1-r,z0, x1,z0+r, x1,z1-r,
            x1-r,z1, x0+r,z1, x0,z1-r, x0,z0+r};
    }

    static void octagon(double[] out, float radius) {
        double step = Math.PI / 4;
        for (int i = 0; i < 8; i++) {
            double a = (i + .5) * step;
            out[2 * i] = Math.cos(a) * radius;
            out[2 * i + 1] = Math.sin(a) * radius;
        }
    }

    static void turned(net.minecraft.client.renderer.BufferBuilder out, int primary, int alternate, float... profile) {
        int sides = 12;
        double step = Math.PI * 2 / sides;
        for (int r = 0; r + 3 < profile.length; r += 2) {
            float r0 = profile[r], y0 = profile[r + 1];
            float r1 = profile[r + 2], y1 = profile[r + 3];
            for (int i = 0; i < sides; i++) {
                double a0 = i * step, a1 = (i + 1) * step;
                double c0 = Math.cos(a0), s0 = Math.sin(a0);
                double c1 = Math.cos(a1), s1 = Math.sin(a1);
                int base = (i & 1) == 0 ? primary : alternate;
                double shade = .8 + .18 * Math.sin((a0 + a1) / 2);
                int c = ImmersiveTable.shade(base, shade);
                int cr = c >> 16 & 255, cg = c >> 8 & 255, cb = c & 255;
                out.pos(c0 * r0, y0, s0 * r0).color(cr, cg, cb, 255).endVertex();
                out.pos(c1 * r0, y0, s1 * r0).color(cr, cg, cb, 255).endVertex();
                out.pos(c1 * r1, y1, s1 * r1).color(cr, cg, cb, 255).endVertex();
                out.pos(c0 * r1, y1, s0 * r1).color(cr, cg, cb, 255).endVertex();
            }
        }
    }

    private void cap(String out, float[] ring, float y, boolean up, int color) {
        for (int[] corners : new int[][]{{0,1,4,5}, {1,2,3,4}, {5,6,7,0}}) {
            float[] points = new float[12];
            for (int i = 0; i < 4; i++) {
                int corner = corners[up ? 3 - i : i];
                points[3*i] = ring[2*corner];
                points[3*i+1] = y;
                points[3*i+2] = ring[2*corner+1];
            }
            quad(out, color, Plane.XZ, points);
        }
    }

    private enum Plane { XY, ZY, XZ, DIAGONAL_NE, DIAGONAL_SE }

    private static Plane wallPlane(int edge) {
        return switch (edge) {
            case 0, 4 -> Plane.XY;
            case 2, 6 -> Plane.ZY;
            case 1, 5 -> Plane.DIAGONAL_NE;
            default -> Plane.DIAGONAL_SE;
        };
    }

    private void quad(String out, int color, Plane plane, float... p) {
        var across = new Vec3d(p[3]-p[0], p[4]-p[1], p[5]-p[2]);
        var along = new Vec3d(p[9]-p[0], p[10]-p[1], p[11]-p[2]);
        var normal = across.crossProduct(along).normalize();
        // Face-local bases never change with aspect ratio or a nearly equal slope normal.
        // Bevel tops and split caps use X/Z; diagonal walls use their edge tangent.
        for (int i = 0; i < 4; i++) {
            float x = p[3*i], y = p[3*i+1], z = p[3*i+2];
            float u = switch (plane) {
                case XY, XZ -> x;
                case ZY -> z;
                case DIAGONAL_NE -> (x + z) * .70710678f;
                case DIAGONAL_SE -> (x - z) * .70710678f;
            };
            float v = plane == Plane.XZ ? z : y;
            var pos = transform(x, y, z);
            double shade = normal.y > 0 ? .8 + .2 * normal.y : .8 + .25 * normal.y;
            surfaces.computeIfAbsent(out, _ -> new ArrayList<>()).add(
                new Vertex(pos, u, v, ImmersiveTable.shade(color, shade)));
        }
    }
}
