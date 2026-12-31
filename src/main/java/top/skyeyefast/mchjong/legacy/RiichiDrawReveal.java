package top.skyeyefast.mchjong.legacy;

import static top.skyeyefast.mchjong.legacy.MahjongUi.*;

import java.util.ArrayList;
import java.util.List;
import top.skyeyefast.mchjong.engine.Meld;
import top.skyeyefast.mchjong.engine.RiichiHandAnalyzer;
import top.skyeyefast.mchjong.engine.Tile;

/** Wait-tile grooves shown over revealed hands during an exhaustive draw reveal. */
final class RiichiDrawReveal {
    record Rect(int left, int top, int width, int height) {
        int right() { return left + width; }
        int bottom() { return top + height; }
    }

    private RiichiDrawReveal() {}

    static List<Integer> waits(boolean ready, List<Integer> hand, List<Meld> melds, boolean sanma) {
        if (!ready || hand.stream().anyMatch(tile -> tile < 0)) return List.of();
        return RiichiHandAnalyzer.waits(hand, melds).stream()
            .filter(kind -> !sanma || kind == 0 || kind >= 8)
            .map(kind -> Tile.id(kind, 0, false)).toList();
    }

    static void render(TableAppearance appearance, List<Integer> waits, int centerX, int handTop,
                       int width, int height, List<Rect> occupied) {
        if (waits.isEmpty()) return;
        int tile = 12, depth = 2, padding = 3;
        int rowWidth = 2 * padding + waits.size() * tile;
        int rowHeight = 2 * padding + Math.round(tile * TileDimensions.SMALL.ratio()) + depth;
        int gap = 3;
        var bounds = place(centerX - rowWidth / 2, handTop - rowHeight - gap, rowWidth, rowHeight, width, height, gap, occupied);
        if (bounds == null) return;
        occupied.add(bounds);
        groove(bounds.left(), bounds.top(), bounds.width(), bounds.height(), false, false);
        for (int i = 0; i < waits.size(); i++) {
            TableHud.riichiTile(appearance, waits.get(i), bounds.left() + padding + i * tile,
                bounds.top() + padding, tile, depth, false);
        }
    }

    /** Move the centered row only as far as needed to clear nearby controls, cards and other hand rows. */
    private static Rect place(int x, int y, int width, int height, int canvasWidth, int canvasHeight, int gap,
                              List<Rect> occupied) {
        int maxX = canvasWidth - gap - width, maxY = canvasHeight - gap - height;
        if (maxX < gap || maxY < gap) return null;
        var xs = new ArrayList<Integer>();
        var ys = new ArrayList<Integer>();
        xs.add(Math.clamp(x, gap, maxX));
        ys.add(Math.clamp(y, gap, maxY));
        for (var obstacle : occupied) {
            xs.add(Math.clamp(obstacle.left() - gap - width, gap, maxX));
            xs.add(Math.clamp(obstacle.right() + gap, gap, maxX));
            ys.add(Math.clamp(obstacle.top() - gap - height, gap, maxY));
            ys.add(Math.clamp(obstacle.bottom() + gap, gap, maxY));
        }
        Rect best = null;
        double distance = Double.POSITIVE_INFINITY;
        for (int top : ys) {
            for (int left : xs) {
                double dx = (double) left - x, dy = (double) top - y;
                double cost = dx * dx + dy * dy;
                if (cost >= distance || occupied.stream().anyMatch(obstacle ->
                    left < obstacle.right() + gap && left + width + gap > obstacle.left()
                        && top < obstacle.bottom() + gap && top + height + gap > obstacle.top())) continue;
                best = new Rect(left, top, width, height);
                if (cost == 0) return best;
                distance = cost;
            }
        }
        return best;
    }
}
