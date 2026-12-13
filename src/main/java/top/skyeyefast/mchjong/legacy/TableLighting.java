package top.skyeyefast.mchjong.legacy;

/** Equivalent of the two opposing diffuse lights used on the modern entity models. */
final class TableLighting {
    private TableLighting() {}

    private static final double DIFFUSE = .6 / Math.sqrt(.2 * .2 + 1 + .7 * .7);

    static int shade(int color, double x, double y, double z) {
        double axis = .2 * x - .7 * z;
        double amount = Math.min(1, .4 + DIFFUSE * (Math.max(0, y + axis) + Math.max(0, y - axis)));
        return ambient(color, amount);
    }

    /** The fixed-function white point is brighter and less blue than the modern world renderer's. */
    static int ambient(int color, double amount) {
        return color & 0xff000000
            | (int) Math.round((color >>> 16 & 255) * .86 * amount) << 16
            | (int) Math.round((color >>> 8 & 255) * .86 * amount) << 8
            | (int) Math.round((color & 255) * .91 * amount);
    }
}
