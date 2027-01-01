package top.skyeyefast.mchjong.legacy;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.IntFunction;
import java.util.function.IntPredicate;
import java.util.stream.IntStream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.I18n;
import net.minecraft.util.text.TextFormatting;
import top.skyeyefast.mchjong.engine.*;

/** Unified settlement model shared by live tables and replay screens across all six variants. */
record TableResultState(String heading, int viewerSeat, List<Seat> seats, List<Win> wins,
                        List<List<Integer>> drawWaits, List<Long> deltas, List<Integer> finalRanks,
                        List<Double> finalScores, List<String> payments, List<PointTransfer> transfers,
                        int dealer, int firstDealer, boolean sharedRanks, RiichiView.Washizu washizu,
                        boolean holeWall, IntPredicate glassTile) {
    record Seat(long points, List<Integer> hand, List<Meld> melds, boolean exposed,
                String name, UUID id, boolean bot, boolean maid, String status, MahjongVariant variant) {
        boolean occupied() { return id != null || bot || maid; }
        MeldLayout layout(Meld meld, int owner) { return MeldLayout.of(meld, owner, variant, exposed); }
    }

    record Row(String label, String awardKey, String badge, String voice) {}

    record Win(int seat, int tile, String source, String score, List<Row> rows, String grade,
               String limitVoice, List<Integer> indicators, List<Integer> ura,
               Long points, List<String> notes) {}

    TableResultState {
        seats = List.copyOf(seats);
        wins = List.copyOf(wins);
        drawWaits = drawWaits.stream().map(List::copyOf).toList();
        deltas = List.copyOf(deltas);
        finalRanks = List.copyOf(finalRanks);
        finalScores = List.copyOf(finalScores);
        payments = List.copyOf(payments);
        transfers = List.copyOf(transfers);
        if (glassTile == null) glassTile = _ -> false;
    }

    /** The same settlement from another seat. Taiwanese Mahjong never shows the other players' concealed tiles. */
    TableResultState withViewer(int viewer) {
        var visible = seats;
        var waits = drawWaits;
        if (seats.getFirst().variant() == MahjongVariant.TAIWAN) {
            visible = new ArrayList<>(seats.size());
            for (int i = 0; i < seats.size(); i++) {
                var p = seats.get(i);
                visible.add(new Seat(p.points(), i == viewer ? p.hand() : Collections.nCopies(p.hand().size(), Tile.HIDDEN),
                    ReplayFrame.hiddenClosedMelds(p.melds(), i, viewer), i == viewer, p.name(), p.id(), p.bot(),
                    p.maid(), p.status(), p.variant()));
            }
            if (!waits.isEmpty()) waits = IntStream.range(0, seats.size())
                .mapToObj(i -> i == viewer ? drawWaits.get(i) : List.<Integer>of()).toList();
        }
        return new TableResultState(heading, viewer, visible, wins, waits, deltas, finalRanks, finalScores, payments,
            transfers, dealer, firstDealer, sharedRanks, washizu, holeWall, glassTile);
    }

    long delta(int seat) { return seat >= 0 && seat < deltas.size() ? deltas.get(seat) : 0; }
    long points(int seat, boolean before) { return seats.get(seat).points() - (before ? delta(seat) : 0); }

    /** Breaks ties starting from {@code firstDealer} rather than raw seat index. */
    int rank(int seat, boolean before) {
        if (!before && finalRanks.size() == seats.size()) return finalRanks.get(seat);
        return computeRank(seats, deltas, firstDealer, sharedRanks, seat, before);
    }

    static int computeRank(List<Seat> seats, List<Long> deltas, int firstDealer, boolean sharedRanks,
                           int seat, boolean before) {
        int count = seats.size();
        long targetDelta = before && seat >= 0 && seat < deltas.size() ? deltas.get(seat) : 0;
        long pts = seats.get(seat).points() - targetDelta;
        int rank = 1;
        for (int other = 0; other < count; other++) {
            long otherDelta = before && other < deltas.size() ? deltas.get(other) : 0;
            long compared = seats.get(other).points() - otherDelta;
            if (compared > pts || compared == pts && !sharedRanks
                && Math.floorMod(other - firstDealer, count) < Math.floorMod(seat - firstDealer, count)) {
                rank++;
            }
        }
        return rank;
    }

    static List<Integer> ranks(List<Seat> seats, int firstDealer, boolean sharedRanks) {
        var result = new ArrayList<Integer>(seats.size());
        for (int i = 0; i < seats.size(); i++) {
            result.add(computeRank(seats, List.of(), firstDealer, sharedRanks, i, false));
        }
        return List.copyOf(result);
    }

    static List<PointTransfer> singleWinnerTransfers(int winner, List<? extends Number> deltas) {
        var transfers = new ArrayList<PointTransfer>();
        for (int seat = 0; seat < deltas.size(); seat++) {
            long d = deltas.get(seat).longValue();
            if (d < 0) transfers.add(new PointTransfer(seat, winner, -d));
        }
        return List.copyOf(transfers);
    }

    private static List<List<Integer>> riichiDrawWaits(List<Seat> seats, boolean exhaustive) {
        if (!exhaustive) return List.of();
        boolean sanma = seats.size() == 3;
        var waits = new ArrayList<List<Integer>>(seats.size());
        for (var seat : seats) {
            waits.add(RiichiDrawReveal.waits(seat.exposed(), seat.hand(), seat.melds(), sanma));
        }
        return List.copyOf(waits);
    }

    /** Names inside a sentence are set apart in gold. */
    private static String accent(String name) { return TextFormatting.GOLD + name + TextFormatting.RESET; }

    static List<String> riichiNotes(long honbaPoints, long depositPoints) {
        if (honbaPoints == 0 && depositPoints == 0) return List.of();
        var notes = new ArrayList<String>(2);
        if (honbaPoints != 0) notes.add(I18n.format("ui.mchjong.result_honba", honbaPoints));
        if (depositPoints != 0) notes.add(I18n.format("ui.mchjong.result_deposits", depositPoints));
        return List.copyOf(notes);
    }

    /** The name of a limit or yakuman, or an empty text below the limits. */
    static String riichiGrade(HandScore score, boolean dealer) {
        int units = score.yakuman();
        if (units > 0) return units > 6 ? I18n.format("ui.mchjong.yakuman", units)
            : I18n.format(units > 1 ? "score.mchjong.yakuman_" + units : "score.mchjong.yakuman");
        String limit = ScoreAnnouncements.limit(score, dealer);
        return limit == null ? "" : I18n.format(ScoreAnnouncements.SUBTITLES.get(limit));
    }

    static List<Row> riichiRows(YakuSelection selection, List<ScoreAnnouncements.Row> rawRows) {
        var language = Minecraft.getMinecraft().gameSettings.language;
        var result = new ArrayList<Row>(rawRows.size());
        for (var row : rawRows) {
            String key = row.translationKey();
            String label = I18n.format(key);
            String awardKey = key;
            if (row.awardId() != null && row.awardId().contains(":")) {
                var award = selection.find(row.awardId());
                label = award == null ? row.awardId() : award.name().get(language);
                awardKey = null;
            }
            String badge = row.han() > 0 ? I18n.format("ui.mchjong.han", row.han()) : "";
            result.add(new Row(label, awardKey, badge, row.voice()));
        }
        return List.copyOf(result);
    }

    static List<Row> mcrRows(McrHandScore score) {
        return score.fans().stream().map(fan -> {
            String key = "mcr.mchjong.fan." + (fan.mixedKongPair() ? "mixed_kong_pair" : fan.id().toLowerCase(Locale.ROOT));
            return new Row(I18n.format(key) + " ×" + fan.count(), key, Integer.toString(fan.points()), null);
        }).toList();
    }

    static List<Row> sichuanRows(SichuanRules rules, SichuanSettlement.Score score) {
        if (score.patterns().isEmpty())
            return List.of(new Row(I18n.format("sichuan.mchjong.fan.basic"), "sichuan.mchjong.fan.basic", "", null));
        return score.patterns().stream().distinct().map(fan -> {
            String key = "sichuan.mchjong.fan." + (fan == SichuanSettlement.Fan.ROOT && !rules.separateKongFan()
                ? "root_with_kong" : fan.name().toLowerCase(Locale.ROOT));
            return new Row(I18n.format(key), key, "×" + Collections.frequency(score.patterns(), fan), null);
        }).toList();
    }

    static List<Row> taiwanRows(List<TaiwanHandAnalyzer.Award> awards, YakuSelection selection) {
        return awards.stream().map(award -> {
            String key = award.nativePattern() == null ? null
                : "taiwan.mchjong.pattern." + award.nativePattern().name().toLowerCase(Locale.ROOT);
            var custom = key == null ? selection.find(award.id()) : null;
            String label = key != null ? I18n.format(key) : custom == null ? award.id()
                : custom.name().get(Minecraft.getMinecraft().gameSettings.language);
            return new Row(label, key, I18n.format("taiwan.mchjong.tai", award.tai()), null);
        }).toList();
    }

    static List<Row> hongKongRows(HongKongHandScore score) {
        return score.awards().stream().map(award -> new Row(I18n.format("hong_kong.mchjong.pattern." + award.id()), null,
            I18n.format("hong_kong.mchjong.faan", award.faan()), null)).toList();
    }

    static List<Row> zungJungRows(ZungJungHandScore score) {
        if (score.awards().isEmpty())
            return List.of(new Row(I18n.format("zung_jung.mchjong.chicken_hand"), null, zungJungPoints(score.points()), null));
        return score.awards().stream().map(award -> {
            String key = "zung_jung.mchjong.pattern." + award.id();
            return new Row(I18n.format(key), key, zungJungPoints(award.points()), null);
        }).toList();
    }

    static String formatNote(TableView.BillNote note, IntFunction<String> nameFn) {
        return switch (note.key()) {
            case "mcr.mchjong.penalty" -> I18n.format(note.key(), nameFn.apply(note.seatA()), note.amount());
            case "hong_kong.mchjong.liability_payment", "hong_kong.mchjong.payment" -> {
                String pts = I18n.format(note.amount() == 1 ? "hong_kong.mchjong.points.one" : "hong_kong.mchjong.points.other", note.amount());
                yield I18n.format(note.key(), nameFn.apply(note.seatA()), nameFn.apply(note.seatB()), pts);
            }
            case "zung_jung.mchjong.split_payment" ->
                I18n.format(note.key(), zungJungPoints(note.amount()));
            case "zung_jung.mchjong.responsible_payment" ->
                I18n.format(note.key(), nameFn.apply(note.seatA()), zungJungPoints(note.amount()));
            case "sichuan.mchjong.payment_row" -> {
                String type = note.subKey() == null ? "" : I18n.format("sichuan.mchjong.payment." + note.subKey());
                String payer = nameFn.apply(note.seatA());
                String recipient = note.seatB() < 0 ? I18n.format("sichuan.mchjong.competition") : nameFn.apply(note.seatB());
                String rowKey = note.amount() == 1 ? "sichuan.mchjong.payment_row.one" : "sichuan.mchjong.payment_row.other";
                String text = I18n.format(rowKey, note.extra1() + 1, type, payer, recipient, note.amount());
                if (note.extra2() >= 0) {
                    text = I18n.format("ui.mchjong.annotation", text, I18n.format("sichuan.mchjong.related", note.extra2() + 1));
                }
                yield text;
            }
            case "taiwan.mchjong.payment" -> I18n.format(note.key(),
                nameFn.apply(note.seatA()), nameFn.apply(note.seatB()), note.amount(), note.extra1(), note.extra2(), note.extra3());
            default -> I18n.format(note.key());
        };
    }

    static String zungJungPoints(long points) {
        return I18n.format(points == 1 ? "zung_jung.mchjong.points.one" : "zung_jung.mchjong.points.other", points);
    }

    static String variantHeading(String variant, boolean draw) {
        return switch (variant) {
            case "mcr" -> I18n.format(draw ? "mcr.mchjong.draw_result" : "mcr.mchjong.results");
            case "taiwan" -> I18n.format(draw ? "taiwan.mchjong.draw_result" : "taiwan.mchjong.results");
            case "hong_kong" -> I18n.format(draw ? "result.mchjong.exhaustive" : "hong_kong.mchjong.results");
            case "zung_jung" -> I18n.format(draw ? "result.mchjong.exhaustive" : "zung_jung.mchjong.results");
            case "sichuan" -> I18n.format(draw ? "sichuan.mchjong.exhaustive" : "sichuan.mchjong.three_winners");
            default -> I18n.format("settings.mchjong.info.results");
        };
    }

    static TableResultState fromLive(TableView view, TableView.Game game, IntFunction<String> nameFn) {
        var riichi = view.riichi();
        if (riichi != null) {
            var seats = new ArrayList<Seat>(game.seats().size());
            for (int i = 0; i < game.seats().size(); i++) {
                var s = game.seats().get(i);
                var m = view.members().get(i);
                String status = riichi.exhaustiveDraw()
                    ? I18n.format(s.exposed() ? "ui.mchjong.tenpai" : "ui.mchjong.noten")
                    : I18n.format("ui.mchjong.no_winner");
                seats.add(new Seat(s.points(), s.hand(), s.melds(), s.exposed(),
                    nameFn.apply(i), m.id(), m.bot(), m.maid(), status, MahjongVariant.RIICHI));
            }
            var wins = new ArrayList<Win>(riichi.wins().size());
            boolean nagashi = "nagashi".equals(riichi.result());
            var dora = TableHud.indicators(riichi, false);
            var ura = TableHud.indicators(riichi, true);
            for (int i = 0; i < riichi.wins().size(); i++) {
                var w = riichi.wins().get(i);
                var score = w.score();
                long handPoints = score.handPoints(w.seat(), riichi.dealer(), riichi.rules().players(), w.from() < 0);
                long honbaPoints = !nagashi && i == 0 ? (long) riichi.honba() * 100 * (riichi.rules().players() - 1) : 0;
                long delta = w.seat() < riichi.deltas().size() ? riichi.deltas().get(w.seat()) : 0;
                long depositPoints = !nagashi && i == 0 ? Math.max(0, delta - handPoints - honbaPoints) : 0;
                String source = w.from() < 0 ? I18n.format("result.mchjong." + riichi.result())
                    : I18n.format("ui.mchjong.ron_from", accent(nameFn.apply(w.from())));
                String subtotal = score.yakuman() > 0 ? "" : I18n.format("ui.mchjong.han_fu", score.han(), score.fu());
                String limit = ScoreAnnouncements.limit(score, w.seat() == riichi.dealer());
                wins.add(new Win(w.seat(), w.tile(), source, subtotal, riichiRows(riichi.rules().yakuSelection(), ScoreAnnouncements.rows(riichi, w)),
                    riichiGrade(score, w.seat() == riichi.dealer()), limit, dora,
                    riichi.seats().get(w.seat()).riichi() ? ura : List.of(), handPoints, riichiNotes(honbaPoints, depositPoints)));
            }
            int firstDealer = Math.floorMod(riichi.dealer() - riichi.round(), riichi.rules().players());
            boolean holeWall = riichi.rules().holeWall();
            IntPredicate glass = holeWall ? tile -> tile >= 0 && riichi.rules().glassTile(tile) : _ -> false;
            return new TableResultState(I18n.format("result.mchjong." + riichi.result()), view.viewer(),
                seats, wins, riichiDrawWaits(seats, riichi.exhaustiveDraw()),
                game.deltas(), riichi.finalRanks(), riichi.finalScores(), List.of(),
                riichi.transfers(), riichi.dealer(), firstDealer, riichi.rules().sharedRanks(),
                riichi.washizu(), holeWall, glass);
        }

        var variant = MahjongVariant.valueOf(view.variant().toUpperCase(Locale.ROOT));
        var seats = new ArrayList<Seat>(game.seats().size());
        for (int i = 0; i < game.seats().size(); i++) {
            var s = game.seats().get(i);
            var m = view.members().get(i);
            String status = "";
            if (i < view.drawStatuses().size()) {
                status = I18n.format(view.drawStatuses().get(i));
            } else if ("mcr".equals(view.variant())) {
                status = I18n.format("mcr.mchjong.flowers", s.extras().size());
            } else if ("taiwan".equals(view.variant())) {
                status = I18n.format("taiwan.mchjong.flowers", s.extras().size());
            } else if ("hong_kong".equals(view.variant()) && !s.extras().isEmpty()) {
                status = I18n.format("hong_kong.mchjong.flowers", s.extras().size());
            } else if ("sichuan".equals(view.variant())) {
                status = sichuanStatus(game.winners().contains(i), s.voidSuit());
            }
            boolean exposed = s.exposed() || s.hand().stream().anyMatch(t -> t >= 0);
            seats.add(new Seat(s.points(), s.hand(), s.melds(), exposed,
                nameFn.apply(i), m.id(), m.bot(), m.maid(), status, variant));
        }

        var wins = new ArrayList<Win>();
        if (view.taiwanBill() != null) {
            var bill = view.taiwanBill();
            String language = Minecraft.getMinecraft().gameSettings.language;
            var rows = new ArrayList<Row>(bill.awards().size());
            for (var a : bill.awards()) {
                String awardKey = a.custom() == null ? AwardPanel.nativeKey(a.id()) : null;
                String label = a.custom() == null ? I18n.format(awardKey) : a.custom().get(language);
                rows.add(new Row(label, awardKey, I18n.format("taiwan.mchjong.tai", a.tai()), null));
            }
            String source = bill.supplier() == null
                ? I18n.format("taiwan.mchjong.action.self_drawn")
                : I18n.format("taiwan.mchjong.win_from", accent(nameFn.apply(bill.supplier())));
            String total = bill.rawTai() == bill.tai() ? I18n.format("taiwan.mchjong.tai", bill.tai())
                : bill.rawTai() + " → " + I18n.format("taiwan.mchjong.tai", bill.tai());
            long gain = bill.winner() < game.deltas().size() ? game.deltas().get(bill.winner()) : 0;
            wins.add(new Win(bill.winner(), Tile.ABSENT, source, total, rows, "", null, List.of(), List.of(), gain, List.of()));
        } else {
            for (var bill : view.scoreBills()) {
                var rows = new ArrayList<Row>(bill.rows().size());
                for (var r : bill.rows()) {
                    // A Sichuan fan has no value of its own: its count stands in the value column.
                    boolean valued = r.valueKey() != null || r.valueArg() != 0;
                    String badge = r.valueKey() != null ? I18n.format(r.valueKey(), r.valueArg())
                        : valued ? Integer.toString(r.valueArg()) : r.suffix().trim();
                    rows.add(new Row(I18n.format(r.key()) + (valued ? r.suffix() : ""), r.key(), badge, null));
                }
                String source;
                if ("sichuan".equals(view.variant())) {
                    source = I18n.format(bill.sourceKey()) + (bill.fromSeat() >= 0 ? "  " + accent(nameFn.apply(bill.fromSeat())) : "");
                } else if (bill.fromSeat() >= 0) {
                    source = I18n.format(bill.sourceKey(), accent(nameFn.apply(bill.fromSeat())));
                } else {
                    source = I18n.format(bill.sourceKey());
                }
                String total = "sichuan.mchjong.fan_value".equals(bill.totalKey())
                    ? I18n.format(bill.totalKey(), bill.totalArg(), bill.totalArg2())
                    : I18n.format(bill.totalKey(), bill.totalArg());
                long gain = bill.winner() < game.deltas().size() ? game.deltas().get(bill.winner()) : 0;
                wins.add(new Win(bill.winner(), bill.winTile(), source, total, rows, "", null, List.of(), List.of(), gain, List.of()));
            }
        }
        var payments = new ArrayList<String>(view.billNotes().size());
        for (var note : view.billNotes()) payments.add(formatNote(note, nameFn));
        // An exhausted wall in Sichuan mahjong can follow one or two wins.
        var heading = variantHeading(view.variant(), wins.isEmpty() || !view.drawStatuses().isEmpty());
        return new TableResultState(heading, view.viewer(), seats, wins, view.drawWaits(),
            game.deltas(), ranks(seats, 0, true), List.of(), payments,
            view.settlementTransfers(), game.dealer(), 0, true, null, false, _ -> false).withViewer(view.viewer());
    }

    private static String sichuanStatus(boolean won, int voidSuit) {
        return won ? I18n.format("sichuan.mchjong.won") : voidSuit >= 0 ? I18n.format("sichuan.mchjong.suit." + voidSuit) : "";
    }

    static TableResultState fromReplay(ReplayMatch match, int index, int viewer, IntFunction<String> nameFn) {
        var variant = match.variant();
        var participants = match.participants();
        return switch (variant.key()) {
            case "riichi" -> {
                var replay = match.payload(RiichiReplay.class);
                var h = replay.hands().get(index);
                boolean exhaustive = "exhaustive".equals(h.result()) && h.wins().isEmpty();
                int players = h.finalSeats().size();
                var seats = new ArrayList<Seat>(players);
                for (int i = 0; i < players; i++) {
                    var s = h.finalSeats().get(i);
                    var p = participants.get(i);
                    String status = exhaustive
                        ? I18n.format(s.exposed() ? "ui.mchjong.tenpai" : "ui.mchjong.noten")
                        : I18n.format("ui.mchjong.no_winner");
                    seats.add(new Seat(s.points(), s.hand(), s.melds(), s.exposed(),
                        nameFn.apply(i), p.id(), p.bot(), s.entityBot(), status, MahjongVariant.RIICHI));
                }
                var wins = new ArrayList<Win>(h.wins().size());
                for (var w : h.wins()) {
                    var score = w.score();
                    var rawRows = ScoreAnnouncements.rows(score, w.dora(), w.redDora(), w.nukiDora(), w.ura(),
                        Math.floorMod(w.seat() - h.dealer(), players), h.round() / players);
                    long handPoints = score.handPoints(w.seat(), h.dealer(), players, w.from() < 0);
                    long honbaPoints = (long) w.honba() * 100 * (players - 1);
                    long depositPoints = w.sticks() * 1000L;
                    String source = w.from() < 0 ? I18n.format("result.mchjong." + h.result())
                        : I18n.format("ui.mchjong.ron_from", accent(nameFn.apply(w.from())));
                    String subtotal = score.yakuman() > 0 ? "" : I18n.format("ui.mchjong.han_fu", score.han(), score.fu());
                    wins.add(new Win(w.seat(), w.tile(), source, subtotal,
                        riichiRows(replay.rules().yakuSelection(), rawRows),
                        riichiGrade(score, w.seat() == h.dealer()), null,
                        h.dora(), h.finalSeats().get(w.seat()).riichi() ? h.ura() : List.of(),
                        handPoints, riichiNotes(honbaPoints, depositPoints)));
                }
                boolean holeWall = replay.rules().holeWall();
                IntPredicate glass = holeWall ? tile -> tile >= 0 && replay.rules().glassTile(tile) : _ -> false;
                yield new TableResultState(I18n.format("result.mchjong." + h.result()), viewer, seats, wins,
                    riichiDrawWaits(seats, exhaustive), h.deltas().stream().map(Integer::longValue).toList(),
                    h.finalRanks(), h.finalScores(), List.of(),
                    h.transfers() == null ? List.of() : h.transfers(),
                    h.dealer(), replay.initialDealer(), replay.rules().sharedRanks(), h.washizu(), holeWall, glass);
            }
            case "mcr" -> {
                var timeline = McrReplayPlayback.timeline(match, index);
                var v = timeline.frames().getLast().view();
                var seats = new ArrayList<Seat>(4);
                for (int i = 0; i < 4; i++) {
                    var s = v.seats().get(i);
                    var p = participants.get(i);
                    seats.add(new Seat(s.points(), s.hand(), s.melds(), true,
                        nameFn.apply(i), p.id(), p.bot(), false,
                        I18n.format("mcr.mchjong.flowers", s.flowers().size()), MahjongVariant.MCR));
                }
                var deltas = new ArrayList<Long>();
                for (int d : v.result().deltas()) deltas.add((long) d);
                var transfers = new ArrayList<PointTransfer>();
                var wins = new ArrayList<Win>();
                if (v.result() instanceof McrSettlement.Win w) {
                    transfers.addAll(singleWinnerTransfers(w.winner(), w.deltas()));
                    String source = w.fromSeat() < 0 ? I18n.format("mcr.mchjong.action.self_drawn")
                        : I18n.format("mcr.mchjong.win_from", accent(nameFn.apply(w.fromSeat())));
                    wins.add(new Win(w.winner(), w.tile(), source, I18n.format("mcr.mchjong.total_fan", w.score().totalFan()),
                        mcrRows(w.score()), "", null, List.of(), List.of(), (long) w.deltas().get(w.winner()), List.of()));
                }
                var payments = new ArrayList<String>();
                for (var penalty : v.penalties()) {
                    if (penalty.handNumber() != v.handNumber()) continue;
                    for (int seat = 0; seat < deltas.size(); seat++) {
                        int d = penalty.deltas().get(seat);
                        deltas.set(seat, deltas.get(seat) + d);
                        if (d > 0) transfers.add(new PointTransfer(penalty.offender(), seat, d));
                    }
                    payments.add(I18n.format("mcr.mchjong.penalty", nameFn.apply(penalty.offender()), penalty.deltas().get(penalty.offender())));
                }
                yield new TableResultState(variantHeading("mcr", wins.isEmpty()), viewer, seats, wins,
                    List.of(), deltas, ranks(seats, 0, true), List.of(), payments, transfers,
                    v.dealer(), 0, true, null, false, _ -> false);
            }
            case "sichuan" -> {
                var replay = match.payload(SichuanReplay.class);
                var last = SichuanReplayPlayback.timeline(match, index).frames().getLast();
                var result = last.state().result();
                var rules = replay.rules();
                var seats = new ArrayList<Seat>(4);
                for (int i = 0; i < 4; i++) {
                    var s = last.seats().get(i);
                    var p = participants.get(i);
                    String status = result.exhaustive()
                        ? I18n.format("sichuan.mchjong.draw." + result.drawStatus().get(i).name().toLowerCase(Locale.ROOT))
                        : sichuanStatus(s.won(), s.voidSuit());
                    seats.add(new Seat(last.scores().get(i), s.hand(), s.melds(), true,
                        nameFn.apply(i), p.id(), p.bot(), false, status, MahjongVariant.SICHUAN));
                }
                var wins = new ArrayList<Win>(result.wins().size());
                for (var w : result.wins()) {
                    var score = w.score();
                    String sourceKey = w.selfDraw() ? "sichuan.mchjong.self_draw"
                        : w.robbingKong() ? "sichuan.mchjong.robbing_kong" : "sichuan.mchjong.discard_win";
                    String source = I18n.format(sourceKey) + (w.supplier() >= 0 ? "  " + accent(nameFn.apply(w.supplier())) : "");
                    wins.add(new Win(w.seat(), w.tile(), source, I18n.format("sichuan.mchjong.fan_value", score.fan(), score.value()),
                        sichuanRows(rules, score), "", null, List.of(), List.of(), (long) result.deltas().get(w.seat()), List.of()));
                }
                var payments = new ArrayList<String>(result.ledger().size());
                var transfers = new ArrayList<PointTransfer>();
                for (var entry : result.ledger()) {
                    String type = I18n.format("sichuan.mchjong.payment." + entry.type().name().toLowerCase(Locale.ROOT));
                    String recipient = entry.recipient() < 0 ? I18n.format("sichuan.mchjong.competition") : nameFn.apply(entry.recipient());
                    String rowKey = entry.amount() == 1 ? "sichuan.mchjong.payment_row.one" : "sichuan.mchjong.payment_row.other";
                    String text = I18n.format(rowKey, entry.id() + 1, type, nameFn.apply(entry.payer()), recipient, entry.amount());
                    if (entry.relatedEntry() >= 0) {
                        text = I18n.format("ui.mchjong.annotation", text, I18n.format("sichuan.mchjong.related", entry.relatedEntry() + 1));
                    }
                    payments.add(text);
                    if (entry.recipient() >= 0) transfers.add(new PointTransfer(entry.payer(), entry.recipient(), entry.amount()));
                }
                var drawWaits = new ArrayList<List<Integer>>();
                if (result.exhaustive()) {
                    for (int seat = 0; seat < 4; seat++) {
                        if (result.drawStatus().get(seat) == SichuanSettlement.DrawStatus.READY) {
                            var player = last.seats().get(seat);
                            drawWaits.add(SichuanHandAnalyzer.waits(player.hand(), player.melds(), player.voidSuit(), rules)
                                .stream().map(kind -> kind * 4).toList());
                        } else {
                            drawWaits.add(List.of());
                        }
                    }
                }
                var deltas = result.deltas().stream().map(Integer::longValue).toList();
                yield new TableResultState(variantHeading("sichuan", result.exhaustive()), viewer,
                    seats, wins, drawWaits, deltas, ranks(seats, 0, true), List.of(), payments, transfers,
                    last.state().wall().dealer(), 0, true, null, false, _ -> false);
            }
            case "taiwan" -> {
                var replay = match.payload(TaiwanReplay.class);
                var h = replay.hands().get(index);
                var last = TaiwanReplayPlayback.timeline(match, index).frames().getLast();
                var result = h.settlement();
                var seats = new ArrayList<Seat>(4);
                for (int i = 0; i < 4; i++) {
                    var p = last.state().players().get(i);
                    var member = participants.get(i);
                    var flowers = p.flowers().stream().map(FlowerTile::id).toList();
                    seats.add(new Seat(last.scores().get(i), p.hand(), p.melds(), true,
                        nameFn.apply(i), member.id(), member.bot(), false,
                        I18n.format("taiwan.mchjong.flowers", flowers.size()), MahjongVariant.TAIWAN));
                }
                var wins = new ArrayList<Win>();
                if (result.winner() != null && (result.flowerScore() != null || result.score() != null)) {
                    var awards = new ArrayList<TaiwanHandAnalyzer.Award>();
                    if (result.score() != null) awards.addAll(result.score().awards());
                    if (result.flowerScore() != null) awards.add(result.flowerScore().award());
                    int totalTai = result.flowerScore() != null ? result.flowerScore().tai() : result.score().tai();
                    String source = result.supplier() == null ? I18n.format("taiwan.mchjong.action.self_drawn")
                        : I18n.format("taiwan.mchjong.win_from", accent(nameFn.apply(result.supplier())));
                    wins.add(new Win(result.winner(), Tile.ABSENT, source, I18n.format("taiwan.mchjong.tai", totalTai),
                        taiwanRows(awards, replay.rules().yakuSelection()), "", null, List.of(), List.of(), result.deltas().get(result.winner()), List.of()));
                }
                var payments = new ArrayList<String>();
                var transfers = new ArrayList<PointTransfer>();
                for (var t : result.transfers()) {
                    payments.add(I18n.format("taiwan.mchjong.payment",
                        nameFn.apply(t.from()), nameFn.apply(t.to()), t.amount(), t.base(), t.handTai(), t.dealerTai()));
                    if (t.amount() > 0) transfers.add(new PointTransfer(t.from(), t.to(), t.amount()));
                }
                yield new TableResultState(variantHeading("taiwan", wins.isEmpty()), viewer,
                    seats, wins, List.of(), result.deltas(), ranks(seats, 0, true), List.of(), payments, transfers,
                    last.state().opening().dealer(), 0, true, null, false, _ -> false).withViewer(viewer);
            }
            case "hong_kong" -> {
                var timeline = HongKongReplayPlayback.timeline(match, index);
                var v = timeline.getLast().view();
                var seats = new ArrayList<Seat>(4);
                for (int i = 0; i < 4; i++) {
                    var s = v.seats().get(i);
                    var p = participants.get(i);
                    var flowers = s.flowers().stream().map(FlowerTile::id).toList();
                    String status = v.rules().flowers() ? I18n.format("hong_kong.mchjong.flowers", flowers.size()) : "";
                    seats.add(new Seat(s.points(), s.hand(), s.melds(), s.hand().stream().anyMatch(t -> t >= 0),
                        nameFn.apply(i), p.id(), p.bot(), false, status, MahjongVariant.valueOf("HONG_KONG")));
                }
                var win = v.result().win();
                var deltas = v.result().deltas().stream().map(Integer::longValue).toList();
                var wins = new ArrayList<Win>();
                var payments = new ArrayList<String>();
                if (win != null) {
                    var score = win.score();
                    String source = switch (win.context().method()) {
                        case SELF_DRAW -> I18n.format(score.shape() == null
                            ? "hong_kong.mchjong.action.flower_win" : "hong_kong.mchjong.action.self_drawn");
                        case DISCARD -> I18n.format("hong_kong.mchjong.win_from_discard", accent(nameFn.apply(win.fromSeat())));
                        case ROB_ADDED_KONG, ROB_CONCEALED_KONG ->
                            I18n.format("hong_kong.mchjong.win_from_kong", accent(nameFn.apply(win.fromSeat())));
                    };
                    wins.add(new Win(win.winner(), win.tile(), source, I18n.format("hong_kong.mchjong.faan", score.faan()),
                        hongKongRows(score), "", null, List.of(), List.of(), (long) v.result().deltas().get(win.winner()), List.of()));
                    for (int seat = 0; seat < deltas.size(); seat++) {
                        long d = deltas.get(seat);
                        if (d >= 0) continue;
                        String key = win.context().method() == HongKongWinContext.Method.SELF_DRAW && seat == win.responsibleSeat()
                            ? "hong_kong.mchjong.liability_payment" : "hong_kong.mchjong.payment";
                        long amt = -d;
                        String pts = I18n.format(amt == 1 ? "hong_kong.mchjong.points.one" : "hong_kong.mchjong.points.other", amt);
                        payments.add(I18n.format(key, nameFn.apply(seat), nameFn.apply(win.winner()), pts));
                    }
                }
                yield new TableResultState(variantHeading("hong_kong", wins.isEmpty()), viewer,
                    seats, wins, List.of(), deltas, ranks(seats, 0, true), List.of(), payments,
                    win == null ? List.of() : singleWinnerTransfers(win.winner(), v.result().deltas()),
                    v.dealer(), 0, true, null, false, _ -> false);
            }
            case "zung_jung" -> {
                var timeline = ZungJungReplayPlayback.timeline(match, index);
                var v = timeline.getLast().view();
                var seats = new ArrayList<Seat>(4);
                for (int i = 0; i < 4; i++) {
                    var s = v.seats().get(i);
                    var p = participants.get(i);
                    seats.add(new Seat(s.points(), s.hand(), s.melds(), s.hand().stream().anyMatch(t -> t >= 0),
                        nameFn.apply(i), p.id(), p.bot(), false, "", MahjongVariant.valueOf("ZUNG_JUNG")));
                }
                var win = v.result().win();
                var deltas = v.result().deltas().stream().map(Integer::longValue).toList();
                var wins = new ArrayList<Win>();
                var payments = new ArrayList<String>();
                if (win != null) {
                    var score = win.score();
                    String source = switch (win.context().method()) {
                        case SELF_DRAW -> I18n.format("zung_jung.mchjong.action.self_drawn");
                        case DISCARD -> I18n.format("zung_jung.mchjong.win_from_discard", accent(nameFn.apply(win.fromSeat())));
                        case ROBBING_KONG -> I18n.format("zung_jung.mchjong.win_from_kong", accent(nameFn.apply(win.fromSeat())));
                    };
                    wins.add(new Win(win.winner(), win.tile(), source, zungJungPoints(score.points()),
                        zungJungRows(score), "", null, List.of(), List.of(), (long) v.result().deltas().get(win.winner()), List.of()));
                    if (win.fromSeat() >= 0 && score.points() > 25) {
                        int responsible = win.responsibleSeat();
                        payments.add(responsible < 0
                            ? I18n.format("zung_jung.mchjong.split_payment", zungJungPoints(score.points()))
                            : I18n.format("zung_jung.mchjong.responsible_payment", nameFn.apply(responsible),
                                zungJungPoints(-v.result().deltas().get(responsible))));
                    }
                }
                yield new TableResultState(variantHeading("zung_jung", wins.isEmpty()), viewer,
                    seats, wins, List.of(), deltas, ranks(seats, 0, true), List.of(), payments,
                    win == null ? List.of() : singleWinnerTransfers(win.winner(), v.result().deltas()),
                    v.dealer(), 0, true, null, false, _ -> false);
            }
            default -> throw new IllegalArgumentException("Unknown replay variant " + variant);
        };
    }
}
