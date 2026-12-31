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
        render(mesh, view, true, false);
    }

    static void render(ImmersiveTable mesh, TableBoardState view, boolean differences) {
        render(mesh, view, true, differences);
    }

    static void render(ImmersiveTable mesh, TableBoardState view, boolean playing, boolean differences) {
        housing(mesh, view.players(), playing ? view.turn() : -1);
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

    private static boolean showWinds(TableView view) {
        if (view == null) return true;
        if (view.freePlay() != null) {
            var profile = top.skyeyefast.mchjong.engine.VariantDefinitions.freePlayProfile(view.freePlay().profileId()).orElse(null);
            return profile == null || (profile.variant() != top.skyeyefast.mchjong.engine.MahjongVariant.SICHUAN
                && !"zung_jung".equals(profile.variant().key()));
        }
        return !"sichuan".equals(view.variant());
    }

    static void renderText(TableView view, TableBoardState state) {
        renderConsoleLabels(showWinds(view), state.players(), state.dealer(), state.round(),
            state.viewerSeat(), state.honba() < 0 ? TableHud.round(view, state) : "");
    }

    static void renderPublicText(PublicBoard board) {
        String roundTitle = "";
        if (board.honba() < 0 && board.variant() != top.skyeyefast.mchjong.engine.MahjongVariant.RIICHI) {
            int players = board.scores().size();
            roundTitle = net.minecraft.client.resources.I18n.format("ui.mchjong.round",
                TableHud.wind(Math.min(3, board.round() / players)), board.round() % players + 1);
        }
        renderConsoleLabels(board.winds(), board.scores().size(), board.dealer(), board.round(),
            board.viewerSeat(), roundTitle);
    }

    private static void renderConsoleLabels(boolean winds, int players, int dealer, int round, int viewerSeat, String roundTitle) {
        net.minecraft.client.renderer.GlStateManager.disableLighting();
        net.minecraft.client.renderer.GlStateManager.enableTexture2D();
        net.minecraft.client.renderer.GlStateManager.enableBlend();
        net.minecraft.client.renderer.GlStateManager.color(1, 1, 1, 1);
        MahjongUi.withAsciiNumbers(() -> {
            for (int seat = 0; seat < players; seat++) {
                net.minecraft.client.renderer.GlStateManager.pushMatrix();
                net.minecraft.client.renderer.GlStateManager.rotate(90 * seat, 0, 1, 0);
                String seatLabel = winds
                    ? TableHud.shortWind(Math.floorMod(seat - dealer, players))
                    : Integer.toString(seat + 1);
                drawLabel(seatLabel, -.119f * 320, .202f * 320, .05f * 320, .05f * 320);
                if (seat == dealer) {
                    drawLabel(net.minecraft.client.resources.I18n.format("ui.mchjong.dealer"),
                        .10f * 320, .231f * 320, .08f * 320, .012f * 320);
                }
                net.minecraft.client.renderer.GlStateManager.popMatrix();
            }
            net.minecraft.client.renderer.GlStateManager.pushMatrix();
            net.minecraft.client.renderer.GlStateManager.rotate(90 * Math.max(0, viewerSeat), 0, 1, 0);
            if (winds) {
                drawLabel(TableHud.shortWind(Math.min(3, round / players)),
                    -.04f * 320, -.061f * 320, 16, 16);
            }
            if (roundTitle != null && !roundTitle.isEmpty()) {
                drawLabel(roundTitle, 0, .065f * 320, .23f * 320, .035f * 320);
            }
            net.minecraft.client.renderer.GlStateManager.popMatrix();
        });
        net.minecraft.client.renderer.GlStateManager.color(1, 1, 1, 1);
        net.minecraft.client.renderer.GlStateManager.disableBlend();
    }

    private static void drawLabel(String text, float x, float z, float width, float height) {
        if (text == null || text.isEmpty()) return;
        var font = net.minecraft.client.Minecraft.getMinecraft().fontRenderer;
        float scale = Math.min(height / font.FONT_HEIGHT, width / Math.max(1, font.getStringWidth(text)));
        net.minecraft.client.renderer.GlStateManager.pushMatrix();
        net.minecraft.client.renderer.GlStateManager.translate(x, (CONSOLE_HEIGHT + .004f) * 320, z);
        net.minecraft.client.renderer.GlStateManager.rotate(90, 1, 0, 0);
        net.minecraft.client.renderer.GlStateManager.scale(scale, scale, 1);
        font.drawString(text, -font.getStringWidth(text) / 2f, -font.FONT_HEIGHT / 2f, LAMP, false);
        net.minecraft.client.renderer.GlStateManager.popMatrix();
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
