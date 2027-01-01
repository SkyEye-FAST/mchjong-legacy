package top.skyeyefast.mchjong.legacy;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.IntUnaryOperator;
import java.util.stream.IntStream;
import top.skyeyefast.mchjong.engine.*;

/** Full walls exist only in authorized, completed replay hands; no live table state is read here. */
record ReplayWall(List<Integer> tiles, List<List<Integer>> sides, int deadStart, List<Integer> dora,
                  List<Integer> ura, List<Integer> drawOrder) {
    private interface Slot { int at(int side, int stack, int layer); }
    record Marks(Set<Integer> used, int next, int revealed) {}

    private static List<List<Integer>> sides(int players, IntUnaryOperator stacks, Slot slot) {
        var sides = new ArrayList<List<Integer>>(players);
        for (int side = 0; side < players; side++) {
            var positions = new ArrayList<Integer>();
            for (int layer = 0; layer < 2; layer++)
                for (int column = 0; column < stacks.applyAsInt(side); column++) positions.add(slot.at(side, column, layer));
            sides.add(List.copyOf(positions));
        }
        return List.copyOf(sides);
    }

    private static List<Integer> order(int count) { return IntStream.range(0, count).boxed().toList(); }

    static ReplayWall of(ReplayMatch match, int hand) {
        int players = match.participants().size();
        return switch (match.variant().key()) {
            case "riichi" -> {
                var wall = match.payload(RiichiReplay.class).hands().get(hand).wall();
                int size = wall.tiles().size(), stacks = size / (2 * players);
                int[] positions = new int[size];
                for (int i = 0; i < size; i++)
                    positions[2 * WallLayout.stack(i, wall.breakOffset(), size) + i % 2] = i;
                var sides = sides(players, _ -> stacks, (s, c, layer) -> positions[2 * (s * stacks + c) + layer]);
                yield new ReplayWall(wall.tiles(), sides, size - 14, wall.dora(), wall.ura(), order(size));
            }
            case "mcr" -> {
                var recorded = match.payload(McrReplay.class).hands().get(hand);
                var tiles = recorded.wall();
                var order = IntStream.range(0, tiles.size()).mapToObj(i -> McrWallLayout.drawSlot(recorded.opening(), i)).toList();
                var sides = sides(players, _ -> 18, (s, c, layer) ->
                    McrWallLayout.slot(McrWallLayout.stack(s, c), McrWallLayout.Layer.values()[layer]));
                yield new ReplayWall(tiles, sides, tiles.size(), List.of(), List.of(), order);
            }
            case "sichuan" -> {
                var deal = match.payload(SichuanReplay.class).hands().get(hand).opening();
                var sides = sides(players, side -> SichuanWallLayout.stacks(side, deal.eastWestLongWall()),
                    (s, c, layer) -> SichuanWallLayout.slot(s, c, layer, deal.eastWestLongWall()));
                yield new ReplayWall(deal.slots(), sides, deal.slots().size(), List.of(), List.of(),
                    SichuanWallLayout.traversal(deal.dealer(), deal.die1(), deal.die2(), deal.eastWestLongWall()));
            }
            case "taiwan" -> {
                var deal = match.payload(TaiwanReplay.class).hands().get(hand).recording();
                int size = deal.wall().size();
                var sides = sides(players, _ -> TaiwanWallLayout.stacks(size),
                    (s, c, layer) -> TaiwanWallLayout.slot(size, s, c, TaiwanWallLayout.Layer.values()[layer]));
                var opening = deal.opening().restore();
                var order = IntStream.range(0, size).mapToObj(i -> TaiwanWallLayout.drawSlot(size, opening, i)).toList();
                yield new ReplayWall(deal.wall(), sides, size, List.of(), List.of(), order);
            }
            case "hong_kong" -> {
                var deal = match.payload(HongKongReplay.class).hands().get(hand).deal();
                int size = deal.wall().size();
                yield rotated(deal.wall(), HongKongWallLayout.stacks(size), 0,
                    i -> HongKongWallLayout.drawSlot(size, deal.opening(), i),
                    (s, c, layer) -> HongKongWallLayout.slot(size, s, c, HongKongWallLayout.Layer.values()[layer]));
            }
            case "zung_jung" -> {
                var deal = match.payload(ZungJungReplay.class).hands().get(hand).deal();
                yield rotated(deal.wall(), ZungJungWallLayout.STACKS_PER_SIDE, ZungJungWallLayout.DEAD_WALL,
                    i -> ZungJungWallLayout.drawSlot(deal.opening(), i),
                    (s, c, layer) -> ZungJungWallLayout.slot(s, c, ZungJungWallLayout.Layer.values()[layer]));
            }
            default -> throw new IllegalArgumentException("Unknown replay variant " + match.variant());
        };
    }

    private static ReplayWall rotated(List<Integer> original, int stacks, int reserve, IntUnaryOperator slot, Slot position) {
        int[] offset = new int[original.size()];
        var tiles = new ArrayList<Integer>(original.size());
        for (int i = 0; i < original.size(); i++) {
            int index = slot.applyAsInt(i);
            offset[index] = i;
            tiles.add(original.get(index));
        }
        var sides = sides(4, _ -> stacks, (s, c, layer) -> offset[position.at(s, c, layer)]);
        return new ReplayWall(List.copyOf(tiles), sides, tiles.size() - reserve, List.of(), List.of(), order(tiles.size()));
    }

    Marks marks(ReplayFrame frame) {
        var used = new HashSet<Integer>();
        for (var seat : frame.players()) {
            used.addAll(seat.hand());
            used.addAll(seat.river());
            used.addAll(seat.extras());
            for (var meld : seat.melds()) used.addAll(meld.tiles());
        }
        int end = Math.max(0, deadStart - frame.replacements());
        int next = -1;
        if (frame.remaining() != 0) for (int index : drawOrder) {
            if (index < end && !used.contains(tiles.get(index))) {
                next = index;
                break;
            }
        }
        return new Marks(used, next, frame.riichi() == null ? 0 : Math.min(5, frame.riichi().dora().size()));
    }
}
