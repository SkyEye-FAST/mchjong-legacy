package top.skyeyefast.mchjong.legacy;

import net.minecraft.util.ResourceLocation;

final class TableIndicator {
    private TableIndicator() {}
    public static final float CONSOLE_HEIGHT = .039f;
    static final double HALF_WIDTH = .265;
    static final ResourceLocation CONSOLE_TEXTURE = new ResourceLocation("mchjong:textures/furniture/console.png");
    private static final int LAMP = 0xffffd58a, DIGIT = 0xffb9efcf;
    private static final int[] DIGITS = {0x3f, 0x06, 0x5b, 0x4f, 0x66, 0x6d, 0x7d, 0x07, 0x7f, 0x6f};

    static void housing(ImmersiveTable mesh, int seats, int turn) {
        double top = CONSOLE_HEIGHT * 320;
        mesh.texturedBox(0, 0, 0, HALF_WIDTH * 640, HALF_WIDTH * 640, 0, top - 1.28, CONSOLE_TEXTURE,
            0, 0, 48f / 64f, 48f / 64f, 0, 48f / 64f, 48f / 64f, 54f / 64f);
        mesh.texturedBox(0, 0, 0, 160, 160, top - 1.28, top, CONSOLE_TEXTURE,
            2f / 64f, 2f / 64f, 46f / 64f, 46f / 64f, 0, 54f / 64f, 48f / 64f, 56f / 64f);
        for (int seat = 0; seat < seats; seat++) {
            mesh.texturedFlat(seat, -48, 53.12, 48, 78.08, top + .32, CONSOLE_TEXTURE,
                0, 56f / 64f, 30f / 64f, 1f);
            panel(mesh, seat, -.14f, .237f, .14f, .242f, seat == turn ? LAMP : 0xff405052);
        }
    }

    static void render(ImmersiveTable mesh, TableBoardState view) {
        render(mesh, view, false);
    }

    static void render(ImmersiveTable mesh, TableBoardState view, boolean differences) {
        housing(mesh, view.players(), view.turn());
        for (int seat = 0; seat < view.players(); seat++) {
            boolean diff = TablePointDisplay.showDifference(view, seat, differences);
            long value = TablePointDisplay.displayedValue(view, seat, differences);
            number(mesh, seat, TablePointDisplay.formatted(value, diff), .032f, .176f, .048f, .214f,
                TablePointDisplay.color(value, diff, DIGIT));
        }
        int side = Math.max(view.viewerSeat(), 0);
        // Round number is a row of pips; the wall and stick pictograms identify their counters.
        for (int pip = 0; pip <= view.round() % view.players(); pip++)
            panel(mesh, side, .002f + pip * .022f, -.066f, .012f + pip * .022f, -.056f, LAMP);
        for (int tile = 0; tile < 3; tile++)
            panel(mesh, side, -.083f + tile * .015f, -.012f, -.071f + tile * .015f, .016f, DIGIT);
        number(mesh, side, view.remaining(), .03f, -.022f, .046f, .08f, DIGIT);
        if (view.honba() >= 0) {
        panel(mesh, side, -.104f, .065f, -.059f, .071f, LAMP);
        number(mesh, side, view.honba(), -.026f, .047f, .036f, .068f, LAMP);
        panel(mesh, side, .023f, .065f, .068f, .071f, DIGIT);
        number(mesh, side, view.tableDepositCount(), .102f, .047f, .036f, .068f, DIGIT);
        }
    }

    private static void panel(ImmersiveTable mesh, int side, float x0, float z0, float x1, float z1, int color) {
        mesh.flat(side, x0 * 320, z0 * 320, x1 * 320, z1 * 320, (CONSOLE_HEIGHT + .003) * 320, color);
    }

    public static int segments(char character) {
        if (character == '-') return 0x40;
        if (character == '+') return 0xc0;
        if (character < '0' || character > '9') throw new IllegalArgumentException("Not a display digit");
        return DIGITS[character - '0'];
    }

    private static void number(ImmersiveTable mesh, int side, long value, float center, float z,
                               float height, float maxWidth, int color) {
        number(mesh, side, Long.toString(value), center, z, height, maxWidth, color);
    }

    private static void number(ImmersiveTable mesh, int side, String digits, float center, float z,
                               float height, float maxWidth, int color) {
        height = Math.min(height, maxWidth / (.5f + (digits.length() - 1) * .675f));
        float width = height * .5f, pitch = width * 1.35f;
        float x = center - (digits.length() * pitch - (pitch - width)) / 2;
        for (char digit : digits.toCharArray()) {
            int mask = segments(digit);
            float t = height * .12f, middle = height / 2;
            float arm = width / 2 - t;
            float[][] bars = {
                {t, 0, width - t, t}, {width - t, t, width, middle - t / 2},
                {width - t, middle + t / 2, width, height - t}, {t, height - t, width - t, height},
                {0, middle + t / 2, t, height - t}, {0, t, t, middle - t / 2},
                {t, middle - t / 2, width - t, middle + t / 2},
                {width / 2 - t / 2, middle - arm, width / 2 + t / 2, middle + arm}
            };
            for (int bar = 0; bar < bars.length; bar++) if ((mask & 1 << bar) != 0) {
                var b = bars[bar];
                panel(mesh, side, x + b[0], z + b[1], x + b[2], z + b[3], color);
            }
            x += pitch;
        }
    }
    static boolean overlapsConsole(double cellX, double cellZ, TileDimensions dimensions,
                                   double maxYawDegrees, double jitter, double margin) {
        double maxAngle = Math.toRadians(maxYawDegrees);
        double w = dimensions.width(), h = dimensions.height();
        double ax = Math.min(maxAngle, Math.atan2(h, w));
        double az = Math.min(maxAngle, Math.atan2(w, h));
        double halfX = (w * Math.cos(ax) + h * Math.sin(ax)) / 2;
        double halfZ = (w * Math.sin(az) + h * Math.cos(az)) / 2;
        return Math.abs(cellX) < HALF_WIDTH + halfX + jitter + margin
            && Math.abs(cellZ) < HALF_WIDTH + halfZ + jitter + margin;
    }

}
