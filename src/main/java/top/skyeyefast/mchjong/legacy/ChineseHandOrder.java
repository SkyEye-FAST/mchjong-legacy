package top.skyeyefast.mchjong.legacy;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.util.math.BlockPos;
import top.skyeyefast.mchjong.engine.Tile;

/** Client-side hand ordering for Chinese variants, persisted per table position across GUI reopens. */
final class ChineseHandOrder {
    private static final Map<BlockPos, ChineseHandOrder> ORDERS = new HashMap<>();

    private boolean autoSort = true;
    private UUID incarnation;
    private int handNumber = -1;
    private final List<Integer> order = new ArrayList<>();

    static ChineseHandOrder of(BlockPos pos) {
        if (ORDERS.size() > 32) ORDERS.clear();
        return ORDERS.computeIfAbsent(pos.toImmutable(), _ -> new ChineseHandOrder());
    }

    boolean autoSort() { return autoSort; }

    void toggleAutoSort() { autoSort = !autoSort; }

    /** The hand as its player sees it. A tile just drawn is the last one until the player moves it. */
    List<Integer> apply(List<Integer> hand, int drawn, UUID nextIncarnation, int nextHand) {
        if (hand == null || hand.isEmpty()) return List.of();
        if (hand.stream().anyMatch(id -> id < 0)) return hand;
        // Turned off, sorting leaves the tiles where they are.
        if (autoSort || !nextIncarnation.equals(incarnation) || handNumber != nextHand) order.clear();
        incarnation = nextIncarnation;
        handNumber = nextHand;
        order.removeIf(tile -> !hand.contains(tile));
        for (int tile : hand) if (tile != drawn && !order.contains(tile)) order.add(tile);
        if (hand.contains(drawn) && !order.contains(drawn)) order.add(drawn);
        return List.copyOf(order);
    }

    boolean reorder(int source, int target, boolean after) {
        if (autoSort || source == target || source == Tile.ABSENT || target == Tile.ABSENT) return false;
        int from = order.indexOf(source);
        int to = order.indexOf(target);
        if (from < 0 || to < 0) return false;
        order.remove(from);
        to = order.indexOf(target);
        if (to < 0) return false;
        order.add(after ? to + 1 : to, source);
        return true;
    }
}
