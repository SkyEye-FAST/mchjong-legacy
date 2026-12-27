package top.skyeyefast.mchjong.legacy;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;
import top.skyeyefast.mchjong.engine.*;

/** The recorded settlement is authoritative, including draws, deposits, penalties and multiple winners. */
record ReplaySettlement(String heading, List<? extends Number> points, List<? extends Number> deltas, List<Win> wins,
                       RiichiView.Washizu washizu) {
    ReplaySettlement(String heading, List<? extends Number> points, List<? extends Number> deltas, List<Win> wins) {
        this(heading, points, deltas, wins, null);
    }

    record Win(int seat, int source, int tile, boolean robbing, String scoreKey, List<Integer> values) {
        Win(int seat, int source, int tile, String key, int value) { this(seat, source, tile, false, key, List.of(value)); }
    }

    static ReplaySettlement of(ReplayMatch match, int index) {
        return switch (match.variant().key()) {
            case "riichi" -> {
                var h = match.payload(RiichiReplay.class).hands().get(index);
                var wins = h.wins().stream().map(w -> w.score().yakuman() > 0
                    ? new Win(w.seat(), w.from(), w.tile(), "ui.mchjong.yakuman", w.score().yakuman())
                    : new Win(w.seat(), w.from(), w.tile(), false, "ui.mchjong.han_fu", List.of(w.score().han(), w.score().fu()))).toList();
                yield new ReplaySettlement("result.mchjong." + h.result(), h.finalSeats().stream().map(RiichiView.Seat::points).toList(),
                    h.deltas(), wins, h.washizu());
            }
            case "mcr" -> {
                var h = match.payload(McrReplay.class).hands().get(index);
                var w = h.win();
                var deltas = IntStream.range(0, 4).mapToObj(i -> (long) h.finalPoints().get(i) - h.initialPoints().get(i)).toList();
                yield new ReplaySettlement(h.draw() ? "mcr.mchjong.draw_result" : "mcr.mchjong.results", h.finalPoints(), deltas,
                    w == null ? List.of() : List.of(new Win(w.winner(), w.fromSeat(), w.tile(), "mcr.mchjong.total_fan", w.score().totalFan())));
            }
            case "sichuan" -> {
                var h = match.payload(SichuanReplay.class).hands().get(index);
                var wins = h.result().wins().stream().map(w -> new Win(w.seat(), w.selfDraw() ? -1 : w.supplier(), w.tile(),
                    w.robbingKong(), "sichuan.mchjong.fan_value", List.of(w.score().fan(), w.score().value()))).toList();
                yield new ReplaySettlement("sichuan.mchjong.results", h.finalPoints(), h.result().deltas(), wins);
            }
            case "taiwan" -> {
                var h = match.payload(TaiwanReplay.class).hands().get(index);
                var result = h.settlement();
                var wins = new ArrayList<Win>();
                if (result.winner() != null && (result.flowerScore() != null || result.score() != null)) {
                    int tai = result.flowerScore() == null ? result.score().tai() : result.flowerScore().tai();
                    wins.add(new Win(result.winner(), result.supplier() == null ? -1 : result.supplier(), Tile.ABSENT,
                        "taiwan.mchjong.tai", tai));
                }
                yield new ReplaySettlement(result.winner() == null ? "taiwan.mchjong.draw_result" : "taiwan.mchjong.results",
                    h.finalScores(), result.deltas(), List.copyOf(wins));
            }
            case "hong_kong" -> {
                var h = match.payload(HongKongReplay.class).hands().get(index);
                var w = h.result().win();
                yield new ReplaySettlement("hong_kong.mchjong.results", h.finalPoints(), h.result().deltas(), w == null ? List.of()
                    : List.of(new Win(w.winner(), w.fromSeat(), w.tile(), switch (w.context().method()) {
                        case ROB_ADDED_KONG, ROB_CONCEALED_KONG -> true;
                        default -> false;
                    }, "hong_kong.mchjong.faan", List.of(w.score().faan()))));
            }
            case "zung_jung" -> {
                var h = match.payload(ZungJungReplay.class).hands().get(index);
                var w = h.result().win();
                yield new ReplaySettlement("zung_jung.mchjong.results", h.finalPoints(), h.result().deltas(), w == null ? List.of()
                    : List.of(new Win(w.winner(), w.fromSeat(), w.tile(),
                        w.context().method() == ZungJungWinContext.Method.ROBBING_KONG,
                        "zung_jung.mchjong.points." + (w.score().points() == 1 ? "one" : "other"), List.of(w.score().points()))));
            }
            default -> throw new IllegalArgumentException("Unknown replay variant " + match.variant());
        };
    }
}
