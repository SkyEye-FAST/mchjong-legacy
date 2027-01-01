package top.skyeyefast.mchjong.legacy;

import static top.skyeyefast.mchjong.legacy.MahjongUi.*;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import org.lwjgl.opengl.GL11;

/** Point-change frame with staggered plaques, sweeping payment arrows, and rolling point counters. */
final class SettlementPoints {
    private record Run(int x, int y, int end, int color) {}
    private final List<Run> cachedRuns = new ArrayList<>();
    private final List<Run> tempRuns = new ArrayList<>();
    private int cachedLayout;

    void draw(TableResultState state, int left, int top, int width, int height, long started) {
        // The plaques grow with the body but always leave room between the rows for the arrows.
        int cardHeight = Math.clamp((height - 44) / 3, 46, 64);
        int cardWidth = Math.min(Math.clamp(width * 34 / 100, 150, 200), width * 2 / 5 - 8);
        if (height < 3 * cardHeight + 8) {
            // Once the three rows meet, keep the side plaques in separate columns.
            cardHeight = Math.clamp(height / 3, 34, cardHeight);
            cardWidth = Math.min(cardWidth, (width - 16) / 3);
        }
        int middleX = left + width / 2, middleY = top + height / 2;
        var boxes = new ResultFrame.Rect[] {
            new ResultFrame.Rect(middleX - cardWidth / 2, top + height - cardHeight, cardWidth, cardHeight),
            new ResultFrame.Rect(left + width - cardWidth, middleY - cardHeight / 2, cardWidth, cardHeight),
            new ResultFrame.Rect(middleX - cardWidth / 2, top, cardWidth, cardHeight),
            new ResultFrame.Rect(left, middleY - cardHeight / 2, cardWidth, cardHeight)
        };
        int count = state.seats().size();
        int lanes = 0;
        var arrowList = new ArrayList<PaymentArrow>();
        for (var transfer : state.transfers()) {
            if (transfer.payer() < 0 || transfer.payer() >= count
                || transfer.receiver() < 0 || transfer.receiver() >= count
                || transfer.points() <= 0) continue;
            int from = TableBoard.side(transfer.payer(), state.viewerSeat(), count);
            int to = TableBoard.side(transfer.receiver(), state.viewerSeat(), count);
            lanes |= 1 << (4 * from + to);
        }
        for (int from = 0; from < 4; from++) {
            for (int to = 0; to < 4; to++) {
                if ((lanes & (1 << (4 * from + to))) == 0) continue;
                boolean returned = (lanes & (1 << (4 * to + from))) != 0;
                arrowList.add(paymentArrow(boxes, from, to, middleX, middleY, returned));
            }
        }

        long arrowsAt = UiMotion.stagger(started, count - 1, UiMotion.STAGGER) + UiMotion.SLIDE;
        long countAt = arrowList.isEmpty() ? arrowsAt
            : UiMotion.stagger(arrowsAt, arrowList.size() - 1, UiMotion.STAGGER) + UiMotion.SLIDE;
        float tally = UiMotion.easeOut(UiMotion.progress(countAt, 750));

        scissor(left, top, left + width, top + height);
        for (int seat = 0; seat < count; seat++) {
            int side = TableBoard.side(seat, state.viewerSeat(), count);
            float enter = UiMotion.progress(UiMotion.stagger(started, seat, UiMotion.STAGGER), UiMotion.SLIDE);
            float alpha = UiMotion.alpha(enter);
            if (alpha <= .03f) continue;
            float offset = UiMotion.slideOffset(enter, 8);
            GlStateManager.pushMatrix();
            GlStateManager.translate(side == 1 ? offset : side == 3 ? -offset : 0, side == 0 ? offset : side == 2 ? -offset : 0, 0);
            card(state, seat, boxes[side], alpha, tally);
            GlStateManager.popMatrix();
        }
        endScissor();

        if (arrowList.isEmpty()) return;
        int size = java.util.Objects.hash(left, top, width, height, lanes);
        if (UiMotion.progress(countAt - UiMotion.SLIDE, UiMotion.SLIDE) == 1) {
            if (size != cachedLayout) {
                cachedRuns.clear();
                cachedLayout = size;
                for (var arrow : arrowList) rasterize(cachedRuns, arrow, 1f);
            }
            if (!cachedRuns.isEmpty()) drawArrows(cachedRuns);
        } else {
            tempRuns.clear();
            for (int i = 0; i < arrowList.size(); i++) {
                float sweep = UiMotion.easeOut(UiMotion.progress(UiMotion.stagger(arrowsAt, i, UiMotion.STAGGER), UiMotion.SLIDE));
                if (sweep > 0.02f) rasterize(tempRuns, arrowList.get(i), sweep);
            }
            if (!tempRuns.isEmpty()) drawArrows(tempRuns);
        }
    }

    /**
     * A player's plaque: the portrait filling its height, the name and seat wind along the top, the rank large at the
     * left and the points large at the right under their change. The rank turns to the new one when the count ends.
     */
    private static void card(TableResultState state, int seat, ResultFrame.Rect box, float alpha, float tally) {
        var font = Minecraft.getMinecraft().fontRenderer;
        var player = state.seats().get(seat);
        int x = box.left(), y = box.top(), height = box.height(), pad = Math.min(6, (height - 28) / 2);
        int right = box.right() - pad, bottom = y + height - pad;
        plaque(x, y, box.width(), height, seat == state.viewerSeat(), alpha);
        int start = x + pad + (player.occupied() && box.width() - height >= 64
            ? PlayerPortrait.draw(player.id(), player.bot(), player.maid(), player.name(), x + pad, y + pad, height - 2 * pad, alpha) : 0);
        String wind = TableHud.wind(Math.floorMod(seat - state.dealer(), state.seats().size()));
        int windWidth = font.getStringWidth(wind);
        text(player.name(), start, y + pad, right - start - windWidth - 4, fade(IVORY, alpha), true);
        big(true, wind, right, y + pad, fade(MUTED, alpha), 1, 1);

        int rank = state.rank(seat, tally < 1), rankScale = height - 2 * pad - 10 >= 24 ? 3 : 2;
        int rankWidth = number(true, Integer.toString(rank), start, bottom - 8 * rankScale + 1, fade(rankColor(rank), alpha), rankScale, -1);
        long change = state.delta(seat), before = state.points(seat, true);
        int span = right - start - rankWidth - 8, room = bottom - (y + pad + 10) - 10, scale = 3;
        while (scale > 1 && (8 * scale > room || Math.max(number(false, Long.toString(before), 0, 0, 0, scale, 1),
            number(false, Long.toString(player.points()), 0, 0, 0, scale, 1)) > span)) scale--;
        int pointsY = bottom - 8 * scale + 1;
        number(true, Long.toString(before + Math.round(change * (double) tally)), right, pointsY, fade(IVORY, alpha), scale, 1);
        number(true, change > 0 ? "+" + change : Long.toString(change), right, pointsY - 10, fade(deltaColor(change), alpha), 1, 1);
    }

    private static void drawArrows(List<Run> runs) {
        var tessellator = Tessellator.getInstance();
        var buffer = tessellator.getBuffer();
        GlStateManager.enableBlend();
        GlStateManager.disableTexture2D();
        GlStateManager.blendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        buffer.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_COLOR);
        for (var run : runs) {
            int c = run.color(), r = c >> 16 & 255, g = c >> 8 & 255, b = c & 255, a = c >>> 24;
            int x = run.x(), y = run.y(), end = run.end();
            buffer.pos(x, y + 1, 0).color(r, g, b, a).endVertex();
            buffer.pos(end, y + 1, 0).color(r, g, b, a).endVertex();
            buffer.pos(end, y, 0).color(r, g, b, a).endVertex();
            buffer.pos(x, y, 0).color(r, g, b, a).endVertex();
        }
        tessellator.draw();
        GlStateManager.enableTexture2D();
        GlStateManager.disableBlend();
        GlStateManager.color(1, 1, 1, 1);
    }

    private record Point(int x, int y) {}
    /** A payment path from {@code start} to {@code tip}, curving toward {@code control}, or straight without one. */
    private record PaymentArrow(Point start, Point control, Point tip) {}

    /** {@code returned} is set when the receiver also pays the payer, so the two arrows take separate lanes. */
    private static PaymentArrow paymentArrow(ResultFrame.Rect[] boxes, int from, int to, int x, int y, boolean returned) {
        if ((from & 1) == (to & 1)) {
            if ((from & 1) == 0) {
                boolean down = from == 2;
                int lane = x + (returned ? down ? -10 : 10 : 0);
                var top = new Point(lane, boxes[2].bottom() + 3);
                var bottom = new Point(lane, boxes[0].top() - 3);
                return new PaymentArrow(down ? top : bottom, null, down ? bottom : top);
            }
            boolean right = from == 3;
            int lane = y + (returned ? right ? -8 : 8 : 0);
            var west = new Point(boxes[3].right() + 3, lane);
            var east = new Point(boxes[1].left() - 3, lane);
            return new PaymentArrow(right ? west : east, null, right ? east : west);
        }
        boolean fromSide = (from & 1) == 1;
        int side = fromSide ? from : to, end = fromSide ? to : from;
        var sideBox = boxes[side];
        var endBox = boxes[end];
        boolean left = side == 3, top = end == 2;
        int laneX = left ? sideBox.left() + sideBox.width() * (fromSide ? 1 : 2) / 3
            : sideBox.right() - sideBox.width() * (fromSide ? 1 : 2) / 3;
        int inset = endBox.height() * (fromSide ? 30 : 70) / 100;
        int laneY = top ? endBox.top() + inset : endBox.bottom() - inset;
        int endX = left ? endBox.left() - 3 : endBox.right() + 3;
        var sidePoint = new Point(laneX, top ? sideBox.top() - 3 : sideBox.bottom() + 3);
        var endPoint = new Point(endX, laneY);
        return new PaymentArrow(fromSide ? sidePoint : endPoint, new Point(laneX, laneY), fromSide ? endPoint : sidePoint);
    }

    /**
     * An ivory stroke that widens from a faint tail toward a solid head, with a drop shadow, drawn to {@code sweep} of
     * its length so it sweeps in from the payer.
     */
    private static void rasterize(List<Run> output, PaymentArrow arrow, float sweep) {
        if (sweep <= 0.02f) return;
        var a = arrow.start(); var b = arrow.tip();
        var c = arrow.control() == null ? new Point((a.x() + b.x()) / 2, (a.y() + b.y()) / 2) : arrow.control();
        int steps = 4 * (Math.abs(b.x() - a.x()) + Math.abs(b.y() - a.y()) + 8);
        double[] xs = new double[steps + 1], ys = new double[steps + 1], length = new double[steps + 1];
        for (int i = 0; i <= steps; i++) {
            double t = i / (double) steps, u = 1 - t;
            xs[i] = u * u * a.x() + 2 * u * t * c.x() + t * t * b.x();
            ys[i] = u * u * a.y() + 2 * u * t * c.y() + t * t * b.y();
            if (i > 0) length[i] = length[i - 1] + Math.hypot(xs[i] - xs[i - 1], ys[i] - ys[i - 1]);
        }
        double total = length[steps], reach = total * sweep, head = 9, half = 6.5;
        var pixels = new java.util.HashMap<Long, Integer>();
        int front = 0;
        for (int i = 0; i <= steps && length[i] <= reach; i++) {
            front = i;
            if (length[i] > reach - head) continue;
            double along = length[i] / total;
            int stroke = along < .2 ? 1 : along < .45 ? 2 : along < .7 ? 3 : 4, shade = Math.min(3, (int) (along * 4));
            int left = (int) Math.floor(xs[i] - (stroke - 1) / 2.0), top = (int) Math.floor(ys[i] - (stroke - 1) / 2.0);
            for (int dx = 0; dx < stroke; dx++) for (int dy = 0; dy < stroke; dy++)
                pixels.merge(pixel(left + dx, top + dy), shade, Math::max);
        }
        int back = Math.max(0, front - 4);
        double dirX = xs[front] - xs[back], dirY = ys[front] - ys[back], norm = Math.hypot(dirX, dirY);
        if (norm > 0) {
            dirX /= norm; dirY /= norm;
            double tipX = xs[front] + .5, tipY = ys[front] + .5, baseX = tipX - dirX * head, baseY = tipY - dirY * head;
            double[] px = {tipX, baseX - dirY * half, baseX + dirY * half}, py = {tipY, baseY + dirX * half, baseY - dirX * half};
            int minX = (int) Math.floor(Math.min(px[0], Math.min(px[1], px[2]))), maxX = (int) Math.ceil(Math.max(px[0], Math.max(px[1], px[2])));
            int minY = (int) Math.floor(Math.min(py[0], Math.min(py[1], py[2]))), maxY = (int) Math.ceil(Math.max(py[0], Math.max(py[1], py[2])));
            for (int x = minX; x <= maxX; x++) for (int y = minY; y <= maxY; y++)
                if (inside(x + .5, y + .5, px, py)) pixels.put(pixel(x, y), 3);
        }
        var shadow = new java.util.HashMap<Long, Integer>();
        for (long key : pixels.keySet()) {
            long below = pixel((int) (key >> 32) + 1, (int) key + 1);
            if (!pixels.containsKey(below)) shadow.put(below, 0);
        }
        runs(output, shadow, _ -> 0x8c000000);
        runs(output, pixels, shade -> IVORY & 0xffffff | (102 + 51 * shade) << 24);
    }

    private static void runs(List<Run> output, java.util.Map<Long, Integer> pixels, java.util.function.IntUnaryOperator color) {
        var keys = pixels.keySet().stream().sorted(Comparator.comparingInt((Long key) -> (int) (long) key)
            .thenComparingInt(key -> (int) (key >> 32))).toList();
        for (int i = 0; i < keys.size(); ) {
            long first = keys.get(i);
            int x = (int) (first >> 32), y = (int) first, shade = pixels.get(first), end = x + 1;
            int j = i + 1;
            while (j < keys.size() && (int) (long) keys.get(j) == y && (int) (keys.get(j) >> 32) == end
                && pixels.get(keys.get(j)) == shade) { end++; j++; }
            output.add(new Run(x, y, end, color.applyAsInt(shade)));
            i = j;
        }
    }

    private static long pixel(int x, int y) { return (long) x << 32 | y & 0xffffffffL; }

    private static boolean inside(double x, double y, double[] px, double[] py) {
        double d0 = (px[1] - px[0]) * (y - py[0]) - (py[1] - py[0]) * (x - px[0]);
        double d1 = (px[2] - px[1]) * (y - py[1]) - (py[2] - py[1]) * (x - px[1]);
        double d2 = (px[0] - px[2]) * (y - py[2]) - (py[0] - py[2]) * (x - px[2]);
        return (d0 >= 0 && d1 >= 0 && d2 >= 0) || (d0 <= 0 && d1 <= 0 && d2 <= 0);
    }
}
