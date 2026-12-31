package top.skyeyefast.mchjong.legacy;

import java.nio.FloatBuffer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.resources.I18n;
import org.lwjgl.BufferUtils;

import static top.skyeyefast.mchjong.legacy.TableSettings.Information.*;

/** Lettering follows the same projected console face as the textured geometry, including its local depth scale. */
final class ImmersiveConsole {
    private static final FloatBuffer MATRIX = BufferUtils.createFloatBuffer(16);
    private static final String[] WIND_KEYS = {"east", "south", "west", "north"};

    private ImmersiveConsole() {}

    static void render(TableBoardState state, TableSettings settings) {
        render(null, state, settings, false);
    }

    static void render(TableBoardState state, TableSettings settings, boolean differences) {
        render(null, state, settings, differences);
    }

    static void render(TableView view, TableBoardState state, TableSettings settings, boolean differences) {
        // Legacy's half-width Unicode numerals lose entire strokes on the projected side panels.
        MahjongUi.withAsciiNumbers(() -> draw(view, state, settings, differences));
    }

    private static void draw(TableView view, TableBoardState state, TableSettings settings, boolean differences) {
        var font = Minecraft.getMinecraft().fontRenderer;
        String round = settings.show(ROUND) ? TableHud.round(view, state) : "";
        String remaining = settings.show(REMAINING) && state.remaining() >= 0
            ? I18n.format("ui.mchjong.remaining.short", state.remaining()) : "";
        int span = Math.max(font.getStringWidth(round), font.getStringWidth(remaining));
        if (settings.faceViewer) {
            if (span == 0) return;
            int step = font.FONT_HEIGHT + 3;
            boolean two = !round.isEmpty() && !remaining.isEmpty();
            float limit = 128f / (font.FONT_HEIGHT + (two ? step : 0));
            float scale = Math.min(134f / span, limit), depth = Math.min(scale / .72f, limit);
            double offset = two ? step * depth / 2 : 0;
            line(font, round, 0, -offset, -font.FONT_HEIGHT / 2f, scale, depth, MahjongUi.GOLD);
            line(font, remaining, 0, offset, -font.FONT_HEIGHT / 2f, scale, depth, MahjongUi.IVORY);
            return;
        }
        float scale = Math.min(3f, 90f / Math.max(1, span));
        line(font, round, 0, 0, -9, scale, scale, MahjongUi.GOLD);
        line(font, remaining, 0, 0, 1, scale, scale, MahjongUi.IVORY);
        boolean sichuan = view != null && "sichuan".equals(view.variant()) && view.scored() != null;
        for (int seat = 0; seat < state.players(); seat++) {
            int wind = Math.floorMod(seat - state.dealer(), state.players());
            boolean diff = TablePointDisplay.showDifference(state, seat, differences);
            long value = TablePointDisplay.displayedValue(state, seat, differences);
            String label;
            int baseColor = state.turn() == seat && settings.show(TURN) ? MahjongUi.GOLD : MahjongUi.IVORY;
            if (sichuan) {
                var badge = settings.show(STATUS) ? TableHud.consoleSichuanBadge(view, seat) : null;
                label = badge == null ? "" : badge.text();
                if (badge != null && view.scored().seats().get(seat).exposed()) baseColor = MahjongUi.POSITIVE;
            } else {
                label = settings.show(WINDS) ? I18n.format("wind.mchjong." + WIND_KEYS[wind] + ".short") : "";
            }
            if (settings.show(POINTS)) label += (label.isEmpty() ? "" : " ") + TablePointDisplay.formatted(value, diff);
            float size = Math.min(2f, 96f / Math.max(1, font.getStringWidth(label)));
            int color = TablePointDisplay.color(value, diff, baseColor);
            line(font, label, TableBoard.side(seat, state.viewerSeat(), state.players()), 58, -4, size, size, color);
        }
    }

    private static void line(FontRenderer font, String label, int side, double z, float y,
                             float widthScale, float depthScale, int color) {
        if (label.isEmpty()) return;
        var origin = TableProjection.seat(side, 0, z, 8.5);
        var left = TableProjection.seat(side, -1, z, 8.5);
        var right = TableProjection.seat(side, 1, z, 8.5);
        var top = TableProjection.seat(side, 0, z - 1, 8.5);
        var bottom = TableProjection.seat(side, 0, z + 1, 8.5);
        MATRIX.clear();
        MATRIX.put((right.x() - left.x()) / 2).put((right.y() - left.y()) / 2).put(0).put(0);
        MATRIX.put((bottom.x() - top.x()) / 2).put((bottom.y() - top.y()) / 2).put(0).put(0);
        MATRIX.put(0).put(0).put(1).put(0);
        MATRIX.put(origin.x()).put(origin.y()).put(0).put(1).flip();
        GlStateManager.pushMatrix();
        GlStateManager.multMatrix(MATRIX);
        GlStateManager.scale(widthScale, depthScale, 1);
        font.drawString(label, -font.getStringWidth(label) / 2f, y, color, false);
        GlStateManager.popMatrix();
    }
}
