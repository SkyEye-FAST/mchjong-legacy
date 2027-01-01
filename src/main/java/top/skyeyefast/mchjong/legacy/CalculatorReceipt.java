package top.skyeyefast.mchjong.legacy;

import static net.minecraft.client.resources.I18n.format;
import static top.skyeyefast.mchjong.legacy.MahjongUi.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.stream.IntStream;
import top.skyeyefast.mchjong.engine.*;

/** The receipt of the calculated win, on the settlement's hand page, and its fu when a Riichi hand has them. */
final class CalculatorReceipt {
    private final CalculatorScreen screen;
    private final TableResultState hand, fu;
    private final TableResults results;
    private final TileGui tiles;
    private boolean showFu;

    CalculatorReceipt(CalculatorScreen screen, CalculatorInput input, CalculatorScore score, FuBreakdown breakdown) {
        this.screen = screen;
        hand = details(input, score);
        fu = breakdown == null ? null : fuDetails(hand, breakdown);
        results = new TableResults(screen::openHelp, () -> {});
        tiles = CalculatorScreen.tiles(input.variant());
    }

    private static TableResultState details(CalculatorInput input, CalculatorScore score) {
        var variant = input.variant();
        var setup = HandCalculators.get(variant).orElseThrow().setup(input.rules());
        var facts = setup.constrain(input.situation(), input.melds()).values();
        int winner = Math.max(0, CalculatorDraft.WINDS.indexOf(facts.get("seat_wind")));
        int supplier = CalculatorDraft.WINDS.indexOf(facts.get("discarder"));
        int players = input.rules() instanceof RiichiRules riichi ? riichi.players() : 4;
        var tiles = new ArrayList<>(input.concealed().stream().sorted(Tile.ORDER).toList());
        int tile = input.winningTile() == null ? Tile.ABSENT : input.winningTile();
        if (tile >= 0 && !Tile.isFlower(tile)) tiles.add(tile);
        var seats = IntStream.range(0, players).mapToObj(seat -> {
            boolean own = seat == winner;
            return new TableResultState.Seat(0, own ? tiles : List.of(), own ? input.melds() : List.of(), own,
                CalculatorScreen.seatName(seat), null, false, "", variant);
        }).toList();
        String source = score.nativeScore() instanceof HongKongHandScore faan && faan.shape() == null
            ? format("hong_kong.mchjong.action.flower_win") : source(variant, facts.getOrDefault("method", "self_draw"),
            supplier >= 0 ? CalculatorScreen.seatName(supplier) : "");
        List<TableResultState.Row> rows;
        String grade = "";
        List<Integer> dora = List.of(), ura = List.of();
        List<String> notes = List.of();
        switch (score.nativeScore()) {
            case HandScore riichi -> {
                var rules = (RiichiRules) input.rules();
                dora = input.doraIndicators();
                if (!"none".equals(facts.get("riichi")) && input.melds().stream().allMatch(Meld::closed))
                    ura = input.uraIndicators();
                // The bonus tiles are counted as the settlement counts them, so both receipts split the same dora rows.
                int red = 0, north = 0, hidden = 0;
                if (riichi.yakuman() == 0 && riichi.dora() > 0) {
                    var owned = new ArrayList<>(tiles);
                    input.melds().forEach(meld -> owned.addAll(meld.tiles()));
                    owned.addAll(input.norths());
                    red = (int) owned.stream().filter(Tile::red).count();
                    north = input.norths().size();
                    for (int indicator : ura) {
                        int kind = Tile.doraAfter(Tile.kind(indicator), rules.sanma());
                        hidden += (int) owned.stream().filter(id -> Tile.kind(id) == kind).count();
                    }
                }
                rows = TableResultState.riichiRows(rules.yakuSelection(), ScoreAnnouncements.rows(riichi,
                    riichi.dora() - red - north - hidden, red, north, hidden, winner,
                    Math.max(0, CalculatorDraft.WINDS.indexOf(facts.get("round_wind")))));
                grade = TableResultState.riichiGrade(riichi, winner == 0);
                notes = TableResultState.riichiNotes(Long.parseLong(facts.get("honba")) * 100 * (players - 1),
                    Long.parseLong(facts.get("deposits")) * 1000);
            }
            case McrHandScore mcr -> rows = TableResultState.mcrRows(mcr);
            case SichuanSettlement.Score sichuan -> rows = TableResultState.sichuanRows((SichuanRules) input.rules(), sichuan);
            case TaiwanHandAnalyzer.Score taiwan ->
                rows = TableResultState.taiwanRows(taiwan.getAwards(), ((TaiwanRules) input.rules()).getYakuSelection());
            case TaiwanHandAnalyzer.FlowerScore flower -> {
                var awards = new ArrayList<TaiwanHandAnalyzer.Award>();
                if (flower.getHandScore() != null) awards.addAll(flower.getHandScore().getAwards());
                awards.add(flower.getAward());
                rows = TableResultState.taiwanRows(awards, ((TaiwanRules) input.rules()).getYakuSelection());
            }
            case HongKongHandScore hongKong -> rows = TableResultState.hongKongRows(hongKong);
            case ZungJungHandScore zungJung -> rows = TableResultState.zungJungRows(zungJung);
            default -> rows = List.of();
        }
        var win = new TableResultState.Win(winner, tile, source, Objects.requireNonNullElse(headline(score.nativeScore()), ""),
            rows, grade, null, dora, ura, score.winnerGain(), notes);
        return new TableResultState(format("calculator.mchjong.details"), winner, seats, List.of(win), List.of(),
            score.deltas(), List.of(), List.of(), List.of(), List.of(), 0, 0, false, null, false, null);
    }

    /** The fu items as rows and the raw and scored fu as the total, with the seal of the original receipt. */
    private static TableResultState fuDetails(TableResultState hand, FuBreakdown breakdown) {
        var rows = breakdown.items().stream().map(item -> new TableResultState.Row(
            format("calculator.mchjong.fu." + item.kind().name().toLowerCase(Locale.ROOT)), null,
            format("calculator.mchjong.fu", item.fu()), null)).toList();
        String total = breakdown.fu() > breakdown.raw()
            ? format("calculator.mchjong.fu.rounded", breakdown.raw(), breakdown.fu()) : format("calculator.mchjong.fu", breakdown.fu());
        var win = hand.wins().getFirst();
        var counted = new TableResultState.Win(win.seat(), win.tile(), win.source(), total, rows, win.grade(), null,
            win.indicators(), win.ura(), win.points(), win.notes());
        return new TableResultState(hand.heading(), hand.viewerSeat(), hand.seats(), List.of(counted), List.of(),
            hand.deltas(), List.of(), List.of(), List.of(), List.of(), 0, 0, false, null, false, null);
    }

    /** The hand's value in the variant's own unit, or null when the scorer kept no score. */
    static String headline(Object score) {
        return switch (score) {
            case HandScore riichi when riichi.yakuman() == 0 -> format("ui.mchjong.han_fu", riichi.han(), riichi.fu());
            case McrHandScore mcr -> format("mcr.mchjong.total_fan", mcr.totalFan());
            case SichuanSettlement.Score sichuan -> format("sichuan.mchjong.fan_value", sichuan.fan(), sichuan.value());
            case TaiwanHandAnalyzer.Score taiwan -> format("taiwan.mchjong.tai", taiwan.getTai());
            case TaiwanHandAnalyzer.FlowerScore flower -> format("taiwan.mchjong.tai", flower.getTai());
            case HongKongHandScore hongKong -> format("hong_kong.mchjong.faan", hongKong.faan());
            case ZungJungHandScore zungJung -> TableResultState.zungJungPoints(zungJung.points());
            case null, default -> null;
        };
    }

    /** How the hand was won, in the words the variant's settlement uses. */
    private static String source(MahjongVariant variant, String method, String supplier) {
        String key = variant.key();
        if ("self_draw".equals(method)) return format(switch (key) {
            case "riichi" -> "result.mchjong.tsumo";
            case "sichuan" -> "sichuan.mchjong.self_draw";
            default -> key + ".mchjong.action.self_drawn";
        });
        boolean discard = "discard".equals(method);
        return switch (key) {
            case "hong_kong", "zung_jung" -> format(key + (discard ? ".mchjong.win_from_discard" : ".mchjong.win_from_kong"), supplier);
            case "sichuan" -> discard ? format("calculator.mchjong.sichuan.discard_win", supplier)
                : format("sichuan.mchjong.robbing_kong") + "  " + supplier;
            case "mcr", "taiwan" -> format(key + ".mchjong.win_from", supplier);
            default -> format("ui.mchjong.ron_from", supplier);
        };
    }

    void tab() { if (fu != null) showFu = !showFu; }

    void draw(ResultFrame.Rect panel) {
        int left = panel.left() + CalculatorScreen.INSET, span = panel.width() - 2 * CalculatorScreen.INSET;
        int top = panel.top() + CalculatorScreen.INSET, footer = panel.bottom() - CalculatorScreen.INSET - 20;
        big(true, hand.heading(), left, top - 2, IVORY, 2, -1);
        if (fu != null) {
            String yaku = format("calculator.mchjong.details.yaku"), count = format("calculator.mchjong.details.fu");
            int width = Math.max(screen.width(yaku), screen.width(count)) + 20, x = left + span - 2 * width - 4;
            screen.button(x, top - 3, width, 18, yaku, showFu ? Style.DOWN : Style.SELECTED, () -> showFu = false);
            screen.button(x + width + 4, top - 3, width, 18, count, showFu ? Style.SELECTED : Style.DOWN, () -> showFu = true);
        }
        results.draw(showFu ? fu : hand, TableResults.Page.HAND, 0, null, tiles,
            new ResultFrame.Rect(left, top + 24, span, footer - 8 - top - 24));
        screen.back(left, span, footer);
    }

    boolean click(int x, int y) { return results.click(x, y); }
    String tooltip(int x, int y) { return results.tooltip(x, y); }
}
