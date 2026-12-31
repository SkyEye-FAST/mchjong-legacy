package top.skyeyefast.mchjong.legacy;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import net.minecraft.util.math.BlockPos;
import top.skyeyefast.mchjong.engine.FlowerTile;
import top.skyeyefast.mchjong.engine.FreePlayView;
import top.skyeyefast.mchjong.engine.Tile;

/** Client-local auto-sort toggle and manual hand tile ordering per free play table, keyed by tile index. */
final class FreePlayHandOrder {
    private static final Map<BlockPos, FreePlayHandOrder> ORDERS = new HashMap<>();

    static final Comparator<Integer> TILE_ORDER = Comparator
        .<Integer>comparingInt(tile -> Tile.isFlower(tile) ? 34 + FlowerTile.of(tile).ordinal() : Tile.kind(tile))
        .thenComparingInt(Integer::intValue);

    private boolean autoSort = true;
    private UUID incarnation;
    private final List<Integer> order = new ArrayList<>();

    static FreePlayHandOrder of(BlockPos pos) {
        if (ORDERS.size() > 32) ORDERS.clear();
        return ORDERS.computeIfAbsent(pos.toImmutable(), _ -> new FreePlayHandOrder());
    }

    boolean autoSort() { return autoSort; }

    void toggleAutoSort(FreePlayView view, UUID inc) {
        if (autoSort && view != null) seedFromView(view, inc);
        autoSort = !autoSort;
    }

    boolean move(int sourceIndex, int targetIndex, boolean after) {
        if (autoSort || sourceIndex == targetIndex) return false;
        int targetPos = order.indexOf(targetIndex);
        if (targetPos < 0 || !order.remove(Integer.valueOf(sourceIndex))) return false;
        int insertAt = order.indexOf(targetIndex) + (after ? 1 : 0);
        order.add(insertAt, sourceIndex);
        return true;
    }

    List<FreePlayView.HandTile> ordered(FreePlayView view, UUID inc) {
        if (view == null || view.viewerSeat() < 0) return List.of();
        resetIfNewMatch(inc);
        var serverHand = view.seats().get(view.viewerSeat()).hand();
        if (serverHand.isEmpty()) {
            order.clear();
            return List.of();
        }
        if (autoSort) {
            var sorted = new ArrayList<>(serverHand);
            sorted.sort((a, b) -> TILE_ORDER.compare(a.tile(), b.tile()));
            order.clear();
            for (var tile : sorted) order.add(tile.index());
            return List.copyOf(sorted);
        }
        var byIndex = new HashMap<Integer, FreePlayView.HandTile>(serverHand.size());
        for (var tile : serverHand) byIndex.put(tile.index(), tile);
        order.removeIf(index -> !byIndex.containsKey(index));
        var tracked = new HashSet<>(order);
        for (var tile : serverHand) {
            if (tracked.add(tile.index())) order.add(tile.index());
        }
        var result = new ArrayList<FreePlayView.HandTile>(order.size());
        for (int index : order) {
            var tile = byIndex.get(index);
            if (tile != null) result.add(tile);
        }
        return List.copyOf(result);
    }

    private void resetIfNewMatch(UUID inc) {
        if (!Objects.equals(incarnation, inc)) {
            incarnation = inc;
            order.clear();
        }
    }

    private void seedFromView(FreePlayView view, UUID inc) {
        if (view.viewerSeat() < 0) return;
        resetIfNewMatch(inc);
        var sorted = new ArrayList<>(view.seats().get(view.viewerSeat()).hand());
        sorted.sort((a, b) -> TILE_ORDER.compare(a.tile(), b.tile()));
        order.clear();
        for (var tile : sorted) order.add(tile.index());
    }
}
