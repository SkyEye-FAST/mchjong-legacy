package top.skyeyefast.mchjong.legacy;

import java.util.ArrayList;
import java.util.List;
import top.skyeyefast.mchjong.engine.*;

/** The wall slots a player takes next by hand; the views themselves only name the first of them. */
final class HandlingSources {
    private HandlingSources() {}

    static List<Integer> of(SichuanView view) {
        var handling = view.handling();
        var wall = view.wall();
        if (handling == null || handling.packetSize() == 0 || wall.die1() == 0) return List.of();
        var traversal = SichuanWallLayout.traversal(wall.dealer(), wall.die1(), wall.die2(), wall.eastWestLongWall());
        // The dealer's jump takes the first and third tiles beyond the last full packet.
        if (handling.packetSize() == 2) return List.of(traversal.get(48), traversal.get(52));
        return traversal.stream().filter(slot -> wall.slots().get(slot) != Tile.ABSENT).limit(handling.packetSize()).toList();
    }

    static List<Integer> of(McrView view) {
        var handling = view.handling();
        if (handling == null || handling.packetSize() == 0) return List.of();
        int source = handling.sourceSlot();
        if (view.phase() != McrGame.Phase.DEAL) return List.of(source);
        var plan = McrWallLayout.initialDeal(view.opening());
        return plan.stream().dropWhile(take -> take.slot() != source).takeWhile(take -> take.seat() == view.turn())
            .map(McrWallLayout.Take::slot).toList();
    }

    static List<Integer> of(TaiwanView view) {
        var handling = view.handling();
        if (handling == null) return List.of();
        var sources = new ArrayList<Integer>();
        // Front packets run on through the dealer's opening, so a packet may wrap past the last slot.
        for (int i = 0; i < handling.packetSize(); i++) {
            int slot = (handling.sourceSlot() + i) % view.wall().size();
            sources.add(slot);
            // Replacements take a lower tile first; its stack is grabbed through the upper tile that covers it.
            if (TaiwanWallLayout.layer(slot) == TaiwanWallLayout.Layer.LOWER
                && view.wall().get(slot - 1) != Tile.ABSENT && !sources.contains(slot - 1)) sources.add(slot - 1);
        }
        return sources;
    }

    static List<Integer> of(HongKongView view) {
        var handling = view.handling();
        if (handling == null || handling.packetSize() == 0) return List.of();
        int source = handling.sourceSlot();
        if (view.phase() != HongKongGame.Phase.DEAL) return List.of(source);
        return HongKongWallLayout.initialDeal(view.wall().size(), view.opening()).stream().map(HongKongWallLayout.Take::slot)
            .dropWhile(slot -> slot != source).limit(handling.packetSize()).toList();
    }

    static List<Integer> of(ZungJungView view) {
        var handling = view.handling();
        if (handling == null || handling.packetSize() == 0) return List.of();
        int source = handling.sourceSlot();
        if (view.phase() != ZungJungGame.Phase.DEAL) return List.of(source);
        return ZungJungWallLayout.initialDeal(view.opening()).stream().map(ZungJungWallLayout.Take::slot)
            .dropWhile(slot -> slot != source).limit(handling.packetSize()).toList();
    }
}
