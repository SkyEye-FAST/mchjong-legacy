package top.skyeyefast.mchjong.legacy;

import static top.skyeyefast.mchjong.legacy.MahjongUi.*;
import static top.skyeyefast.mchjong.legacy.TableResults.big;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import org.lwjgl.opengl.GL11;
import top.skyeyefast.mchjong.engine.RiichiView;

/** Final, non-animated point-change frame. Only explicitly projected seat payments create arrows. */
final class SettlementPoints {
    private record Box(int left, int top, int width, int height) {
        int right() { return left + width; }
        int bottom() { return top + height; }
    }
    private record Run(int x, int y, int end, int color) {}
    private final List<Run> runs = new ArrayList<>();
    private int lastWidth, lastHeight, lastLanes;

    void draw(TableScreen screen, TableView view, TableView.Game game, RiichiView state) {
        int width = screen.width - 32, top = 46, height = screen.height - top - 44;
        int cardHeight = Math.min(height / 3 - 3, Math.clamp((height - 44) / 3, 46, 64));
        int cardWidth = Math.min(Math.clamp(width * 34 / 100, 150, 200), width * 2 / 5 - 8);
        int middleX = screen.width / 2, middleY = top + height / 2;
        var boxes = new Box[] {
            new Box(middleX - cardWidth / 2, top + height - cardHeight, cardWidth, cardHeight),
            new Box(16 + width - cardWidth, middleY - cardHeight / 2, cardWidth, cardHeight),
            new Box(middleX - cardWidth / 2, top, cardWidth, cardHeight),
            new Box(16, middleY - cardHeight / 2, cardWidth, cardHeight)
        };
        int count = game.seats().size();
        for (int seat = 0; seat < count; seat++) {
            int side = TableBoard.side(seat, view.viewer(), count);
            card(screen, view, game, state, seat, boxes[side]);
        }
        int lanes = 0;
        if (state.transfers() != null) for (var transfer : state.transfers()) {
            if (transfer.payer() >= count || transfer.receiver() >= count || transfer.points() <= 0) continue;
            int from = TableBoard.side(transfer.payer(), view.viewer(), count);
            int to = TableBoard.side(transfer.receiver(), view.viewer(), count);
            lanes |= 1 << (4 * from + to);
        }
        // Rasterize the upstream tapered payment paths only once per arrangement, then batch every run into one draw.
        if (width != lastWidth || height != lastHeight || lanes != lastLanes) {
            runs.clear();
            lastLanes = lanes;
            lastWidth = width;
            lastHeight = height;
            for (int from = 0; from < 4; from++) for (int to = 0; to < 4; to++) {
                if ((lanes & (1 << (4 * from + to))) == 0) continue;
                boolean returned = (lanes & (1 << (4 * to + from))) != 0;
                rasterize(runs, paymentArrow(boxes, from, to, middleX, middleY, returned));
            }
        }
        if (!runs.isEmpty()) drawArrows();
    }

    private static void card(TableScreen screen, TableView view, TableView.Game game, RiichiView state, int seat, Box box) {
        var font = Minecraft.getMinecraft().fontRenderer;
        int x = box.left(), y = box.top(), pad = 6, size = box.height() - 2 * pad, right = box.right() - pad;
        plaque(x, y, box.width(), box.height(), seat == view.viewer());
        RoomLobby.portrait(view.members().get(seat), x + pad, y + pad, size);
        int start = x + pad + size + 4;
        String wind = TableHud.wind(Math.floorMod(seat - game.dealer(), game.seats().size()));
        int windWidth = font.getStringWidth(wind);
        big(screen.name(seat), start, y + pad, right - start - windWidth - 4, IVORY, 1);
        big(wind, right - windWidth, y + pad, windWidth, MUTED, 1);
        withAsciiNumbers(() -> numbers(game, state, seat, size, start, right, box.bottom() - pad + 1));
    }

    private static void numbers(TableView.Game game, RiichiView state, int seat, int size, int start, int right, int bottom) {
        var font = Minecraft.getMinecraft().fontRenderer;
        long change = seat < game.deltas().size() ? game.deltas().get(seat) : 0;
        long points = game.seats().get(seat).points();
        int rank = 1;
        if (state.finalRanks().size() == game.seats().size()) rank = state.finalRanks().get(seat);
        else for (int i = 0; i < game.seats().size(); i++) {
            long other = game.seats().get(i).points();
            if (other > points || other == points && !state.rules().sharedRanks() && i < seat) rank++;
        }
        int scale = size >= 34 ? 3 : 2;
        int rankWidth = big(Integer.toString(rank), start, bottom - 8 * scale, 22, rankColor(rank), scale);
        int span = right - start - rankWidth - 7;
        String value = Long.toString(points);
        int scoreWidth = font.getStringWidth(value);
        int scoreScale = 3;
        while (scoreScale > 1 && (scoreScale * 8 > size - 20 || scoreScale * scoreWidth > span)) scoreScale--;
        int actualWidth = Math.min(span, scoreScale * scoreWidth), scoreY = bottom - 8 * scoreScale;
        big(value, right - actualWidth, scoreY, actualWidth, IVORY, scoreScale);
        String delta = change > 0 ? "+" + change : Long.toString(change);
        int deltaWidth = Math.min(span, font.getStringWidth(delta));
        big(delta, right - deltaWidth, scoreY - 10, deltaWidth, deltaColor(change), 1);
    }

    private void drawArrows() {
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
    private static PaymentArrow paymentArrow(Box[] boxes, int from, int to, int x, int y, boolean returned) {
        if ((from & 1) == (to & 1)) {
            if ((from & 1) == 0) {
                // Top and bottom: straight through the middle, or one lane each way beside it.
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
        // Adjacent seats sweep through the empty corner between their plaques: out of the side plaque's top or bottom
        // and into the other plaque's side, or the reverse, with a lane for each direction.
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
     * its length so it sweeps in from the payer. Pixels are collected first so each is drawn once, which keeps the
     * fading tail and the shadow even, then drawn as horizontal runs of equal shade.
     */
    private static void rasterize(List<Run> output, PaymentArrow arrow) {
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
        double total = length[steps], reach = total, head = 9, half = 6.5;
        // Each pixel keeps the brightest of four shades, from the faint tail to the solid head.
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
        // The head points along the path where the sweep has reached.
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
        runs(output, shadow, shade -> 0x8c000000);
        runs(output, pixels, shade -> IVORY & 0xffffff | (102 + 51 * shade) << 24);
    }

    /** Fills each row's runs of consecutive pixels that share a shade with that shade's color. */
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
