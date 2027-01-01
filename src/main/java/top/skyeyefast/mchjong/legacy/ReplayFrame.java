package top.skyeyefast.mchjong.legacy;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import top.skyeyefast.mchjong.engine.*;

/** Only sealed replay hands can supply the concealed tiles of every seat. */
/** {@code focus} is the tile that the other players may claim, {@code won} lists who has won in Sichuan mahjong. */
record ReplayFrame(List<TableView.Seat> players, int dealer, int turn, int focus, int remaining, int rawCursor,
                   int replacements, int sticks, ReplayPlayback.Frame riichi, ReplayCue cue, List<Integer> won) {
    ReplayFrame(List<TableView.Seat> players, int dealer, int turn, int focus, int remaining, int rawCursor,
                int replacements, int sticks, ReplayPlayback.Frame riichi, ReplayCue cue) {
        this(players, dealer, turn, focus, remaining, rawCursor, replacements, sticks, riichi, cue, List.of());
    }
    record Decision(int step, int seat) {}
    record Timeline(List<ReplayFrame> frames, List<Decision> decisions) {
        int jump(int viewer, int from, boolean forward) {
            int target = -1;
            for (var choice : decisions) {
                if (choice.seat() != viewer) continue;
                int step = choice.step();
                if (forward ? step > from && (target < 0 || step < target) : step < from && step > target) target = step;
            }
            return target;
        }
    }

    /** A decision belongs to the last semantic frame before its recorder action. */
    private static int before(List<ReplayFrame> frames, int action) {
        int lo = 0, hi = frames.size();
        while (hi - lo > 1) {
            int mid = (lo + hi) / 2;
            if (frames.get(mid).rawCursor() < action) lo = mid;
            else hi = mid;
        }
        return lo;
    }

    static Timeline playback(ReplayMatch match, int hand) {
        var frames = new ArrayList<ReplayFrame>();
        var decisions = new ArrayList<Decision>();
        switch (match.variant().key()) {
            case "riichi" -> {
                var h = match.payload(RiichiReplay.class).hands().get(hand);
                int cursor = 0, replacements = 0, sticks = h.sticks();
                for (var f : ReplayPlayback.timeline(match, hand).frames()) {
                    while (cursor < f.rawCursor()) {
                        var event = h.events().get(cursor++);
                        if (event.kind() == ReplayHand.Kind.RIICHI) sticks++;
                        if (event.committed() && (event.kind() == ReplayHand.Kind.NUKI || event.kind() == ReplayHand.Kind.MELD
                                && event.meld() != null && event.meld().quad())) replacements++;
                    }
                    var seatViews = f.seats().stream().map(TableView::seat).toList();
                    int used = 0;
                    for (var s : seatViews) {
                        used += s.hand().size() + s.river().size() + s.extras().size();
                        for (var m : s.melds()) used += m.tiles().size();
                    }
                    int remaining = Math.max(0, h.wall().tiles().size() - 14 - used);
                    frames.add(new ReplayFrame(seatViews, h.dealer(),
                        f.event() == null ? -1 : f.event().seat(), Tile.ABSENT, remaining, f.rawCursor(), replacements, sticks, f,
                        ReplayCue.riichi(f, h.result())));
                }
                for (var choice : h.decisions()) {
                    var type = choice.options().get(choice.selected()).type();
                    if (choice.options().size() > 1 || type != RiichiAction.Type.DISCARD && type != RiichiAction.Type.PASS)
                        decisions.add(new Decision(before(frames, choice.eventCursor() + 1), choice.seat()));
                }
            }
            case "mcr" -> {
                for (var f : McrReplayPlayback.timeline(match, hand).frames()) {
                    var v = f.view();
                    frames.add(new ReplayFrame(v.seats().stream().map(TableView::seat).toList(), v.dealer(), v.turn(),
                        v.focus() == null ? Tile.ABSENT : v.focus().tile(), v.remaining(), f.event() == null ? 0 : f.event().actionCursor(), 0, 0, null, ReplayCue.mcr(f.event())));
                }
                int index = 0;
                for (var choice : match.payload(McrReplay.class).hands().get(hand).decisions()) {
                    index++;
                    if (choice.options().size() > 1 || switch (choice.options().get(choice.selected()).type()) {
                        case DRAW, DISCARD, REPLACE_FLOWER, PASS -> false;
                        default -> true;
                    }) decisions.add(new Decision(before(frames, index), choice.seat()));
                }
            }
            case "hong_kong" -> {
                HongKongView before = null;
                for (var f : HongKongReplayPlayback.timeline(match, hand)) {
                    var v = f.view();
                    if (f.move() != null) switch (f.move().action().type()) {
                        case CHOW, PUNG, OPEN_KONG, CONCEALED_KONG, ADDED_KONG, WIN, FLOWER_WIN, PASS ->
                            decisions.add(new Decision(frames.size() - 1, f.move().seat()));
                        default -> {}
                    }
                    frames.add(new ReplayFrame(v.seats().stream().map(TableView::seat).toList(), v.dealer(), v.turn(),
                        v.focus() == null ? Tile.ABSENT : v.focus().tile(), v.remaining(), frames.size(), v.replacementsTaken(), 0, null, ReplayCue.hongKong(f.move(), before)));
                    before = v;
                }
            }
            case "zung_jung" -> {
                ZungJungView before = null;
                for (var f : ZungJungReplayPlayback.timeline(match, hand)) {
                    var v = f.view();
                    if (f.move() != null) switch (f.move().action().type()) {
                        case CHOW, PUNG, OPEN_KONG, CONCEALED_KONG, ADDED_KONG, WIN, PASS ->
                            decisions.add(new Decision(frames.size() - 1, f.move().seat()));
                        default -> {}
                    }
                    frames.add(new ReplayFrame(v.seats().stream().map(TableView::seat).toList(), v.dealer(), v.turn(),
                        v.focus() == null ? Tile.ABSENT : v.focus().tile(), v.remaining(), frames.size(), v.replacementsTaken(), 0, null, ReplayCue.zungJung(f.move(), before)));
                    before = v;
                }
            }
            case "sichuan" -> {
                for (var f : SichuanReplayPlayback.timeline(match, hand).frames()) {
                    var seats = new ArrayList<TableView.Seat>();
                    for (var p : f.seats()) seats.add(TableView.seat(p, f.scores().get(seats.size())));
                    var state = f.state();
                    frames.add(new ReplayFrame(List.copyOf(seats), state.wall().dealer(), state.turn(), state.focus(),
                        (int) state.wall().slots().stream().filter(id -> id != Tile.ABSENT).count(),
                        f.event() == null ? 0 : f.event().actionCursor(), 0, 0, null, ReplayCue.sichuan(f),
                        java.util.stream.IntStream.range(0, 4).filter(seat -> f.seats().get(seat).won()).boxed().toList()));
                }
                int index = 0;
                for (var choice : match.payload(SichuanReplay.class).hands().get(hand).decisions()) {
                    index++;
                    if (choice.options().size() > 1 || switch (choice.options().get(choice.selected()).type()) {
                        case DRAW, DISCARD, PASS -> false;
                        default -> true;
                    }) decisions.add(new Decision(before(frames, index), choice.seat()));
                }
            }
            case "taiwan" -> {
                for (var f : TaiwanReplayPlayback.timeline(match, hand).frames()) {
                    var seats = new ArrayList<TableView.Seat>();
                    var state = f.state();
                    for (var p : state.players()) {
                        int drawn = seats.size() == state.turn() && p.hand().contains(state.drawn()) ? state.drawn() : Tile.ABSENT;
                        // The recording keeps tiles in the order they came. Sort them and leave the drawn tile at the end.
                        var tiles = p.hand().stream().sorted(Comparator.comparing((Integer tile) -> tile == drawn).thenComparing(tile -> tile)).toList();
                        seats.add(new TableView.Seat(f.scores().get(seats.size()), tiles, p.melds(),
                            p.flowers().stream().map(FlowerTile::id).toList(), p.river(), Tile.ABSENT, drawn, false));
                    }
                    frames.add(new ReplayFrame(List.copyOf(seats), state.opening().dealer(), state.turn(),
                        state.offer() == null ? Tile.ABSENT : state.offer().tile(),
                        f.drawable(), f.event().actionCursor(), 0, 0, null, ReplayCue.taiwan(f.event())));
                }
                int index = 0;
                for (var choice : match.payload(TaiwanReplay.class).hands().get(hand).decisions())
                    decisions.add(new Decision(before(frames, ++index), choice.seat()));
            }
            default -> throw new IllegalArgumentException("Unknown replay variant " + match.variant());
        }
        return new Timeline(List.copyOf(frames), List.copyOf(decisions));
    }

    /** Taiwanese Mahjong never shows the other players' concealed tiles, in replays either. */
    List<TableView.Seat> players(MahjongVariant variant, int viewer) {
        if (variant != MahjongVariant.TAIWAN) return players;
        var visible = new ArrayList<TableView.Seat>(players.size());
        for (int i = 0; i < players.size(); i++) {
            var p = players.get(i);
            visible.add(i == viewer ? p : new TableView.Seat(p.points(), Collections.nCopies(p.hand().size(), Tile.HIDDEN),
                hiddenClosedMelds(p.melds(), i, viewer), p.extras(), p.river(), p.sideways(), Tile.ABSENT, false));
        }
        return visible;
    }

    static List<Meld> hiddenClosedMelds(List<Meld> melds, int owner, int viewer) {
        return owner == viewer ? melds : melds.stream().map(meld -> meld.closed()
            ? new Meld(meld.type(), Collections.nCopies(4, Tile.HIDDEN), owner, Tile.ABSENT) : meld).toList();
    }

    TableBoardState board(ReplayMatch match, int hand, int viewer) {
        if (riichi != null) {
            var h = match.payload(RiichiReplay.class).hands().get(hand);
            var event = riichi.event();
            return new TableBoardState(viewer, players.size(), dealer, h.round(), h.honba(), sticks, turn, remaining,
                riichi.seats().stream().map(TableBoardState::seat).toList(),
                event != null && event.tile() >= 0 ? new TableBoardState.Focus(event.tile()) : null, true, true, true,
                TableBoardState.currentDepositSeats(riichi.seats(), sticks, riichi.settled()), 0);
        }
        var variant = match.variant();
        // Sichuan and Taiwanese mahjong do not record which discards were just drawn.
        boolean marked = variant != MahjongVariant.SICHUAN && variant != MahjongVariant.TAIWAN;
        var seats = players(variant, viewer).stream().map(p -> new TableBoardState.Seat(p.points(), p.hand(), p.drawn(), p.melds(),
            java.util.stream.IntStream.range(0, p.river().size())
                .mapToObj(i -> new TableBoardState.Discard(p.river().get(i), false, false, p.tsumogiri(i))).toList(),
            p.extras(), p.exposed(), variant)).toList();
        return new TableBoardState(viewer, players.size(), dealer, hand, -1, 0, turn, remaining,
            seats, focus < 0 ? null : new TableBoardState.Focus(focus), marked, true, variant != MahjongVariant.TAIWAN);
    }
}
