package top.skyeyefast.mchjong.legacy;

import java.util.Set;

/** How a player's own tiles stand out: the raised ones, and those outlined in brass or else in green. */
record HandMarks(Set<Integer> raised, Set<Integer> brass, Set<Integer> green) {
    static final HandMarks NONE = new HandMarks(Set.of(), Set.of(), Set.of());

    int color(int tile) {
        return brass.contains(tile) ? MahjongUi.GOLD : green.contains(tile) ? MahjongUi.POSITIVE : 0;
    }
}
