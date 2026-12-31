package top.skyeyefast.mchjong.legacy;

import net.minecraft.util.math.BlockPos;

/** Client-side held table state and formatting for viewer-relative point differences. */
final class TablePointDisplay {
    private static BlockPos heldTable;

    private TablePointDisplay() {}

    static void hold(BlockPos table) {
        heldTable = table == null ? null : table.toImmutable();
    }

    static void release(BlockPos table) {
        if (table != null && table.equals(heldTable)) heldTable = null;
    }

    static boolean active(BlockPos table) {
        return table != null && table.equals(heldTable);
    }

    static boolean showDifference(TableBoardState view, int seat, boolean differences) {
        return differences && view.viewerSeat() >= 0 && view.viewerSeat() < view.seats().size() && seat != view.viewerSeat();
    }

    static long displayedValue(TableBoardState view, int seat, boolean differences) {
        long points = view.seats().get(seat).points();
        return showDifference(view, seat, differences) ? points - view.seats().get(view.viewerSeat()).points() : points;
    }

    static String formatted(long value, boolean difference) {
        return difference && value > 0 ? "+" + value : Long.toString(value);
    }

    static int color(long value, boolean difference, int normalColor) {
        if (!difference || value == 0) return normalColor;
        return value > 0 ? MahjongUi.LEAD : MahjongUi.NEGATIVE;
    }
}
