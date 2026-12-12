package top.skyeyefast.mchjong.legacy;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import top.skyeyefast.mchjong.engine.*;

/** Only the intended recipient's legal choices and visible tiles cross the network. */
record TableView(UUID incarnation, long roomDecision, String variant, int viewer, int host, boolean gathering,
                 List<Member> members, List<Option> controls, boolean invite, long vote, boolean finished, boolean settlement,
                 boolean standings, Game game, String profile, FreePlayView freePlay, boolean paused,
                 PaymentDrawers.View drawers, boolean allowHints, boolean hints, boolean freeCalculator, int preset) {
    record Member(String name, boolean bot, boolean ready, boolean seated, int wind, String difficulty) {}
    record Option(int index, String name, List<Integer> arguments) {}
    record Seat(long points, List<Integer> publicTiles, List<Integer> river) {}
    record Action(String name, List<Integer> tiles, int suit) {
        Action(Enum<?> type, List<Integer> tiles) { this(type.name().toLowerCase(Locale.ROOT), tiles, -1); }
    }
    record Game(long decision, int handNumber, int turn, int remaining, int focus, int seconds, ManualHandlingView handling,
                int dealer, List<Integer> winners, List<Long> deltas,
                List<Integer> indicators, List<Seat> seats, List<Integer> hand, List<Action> actions,
                List<LiveHand> calculations) {}

    static TableView of(TableSession session, UUID actor, PaymentDrawers.View drawers, boolean calculator) {
        var room = session.roomView(actor);
        var members = new ArrayList<Member>();
        var controls = new ArrayList<Option>();
        for (var seat : room.seats()) {
            var player = seat.participant();
            members.add(new Member(player.name(), player.bot() && !player.entityBot(), player.ready(),
                seat.presence() == PlayerPresence.SEATED, seat.wind(), player.difficulty().translationKey()));
        }
        for (int i = 0; i < room.actions().size(); i++) {
            var action = room.actions().get(i);
            switch (action.type()) {
                case FILL_BOTS, BEGIN_SEATING, DRAW_WIND, READY, SET_BOT, REMOVE_BOT, TRANSFER_HOST, KICK, RETURN_TO_LOBBY ->
                    controls.add(new Option(i, action.type().name().toLowerCase(Locale.ROOT), action.arguments()));
                default -> { }
            }
        }
        var free = session instanceof FreePlaySession f ? f : null;
        var table = free == null || room.lobby() ? null : free.view(actor).table();
        boolean canImport = calculator && room.viewerSeat() >= 0
            && !room.paused() && room.exitVote() == null && room.settlement() == null;
        boolean results = room.settlement() != null && !room.settlement().standings() && room.exitVote() == null;
        return new TableView(room.incarnation(), room.decision(), room.variant().key(), room.viewerSeat(),
            room.host(), room.lobby() && room.seating() == RoomSeating.Stage.GATHERING, members, controls,
            session.canAddCompanion(actor) && !session.full() && room.seating() == RoomSeating.Stage.GATHERING,
            room.exitVote() == null ? 0 : room.exitVote().id(), room.lifecycle() == TableSession.Lifecycle.FINISHED,
            room.settlement() != null, room.settlement() != null && room.settlement().standings(),
            room.lobby() || free != null ? null : project(session, actor, room.viewerSeat(),
                canImport && room.convenienceHints(), results),
            free == null ? null : free.profile().id(), table,
            room.paused(), drawers, room.allowConvenienceHints(), room.convenienceHints(),
            canImport && table != null && table.proposal() == null && table.dealWaitTicks() == 0,
            room.lobby() ? ScoredPreset.current(session) : -1);
    }

    static Seat seat(long points, List<Meld> melds, List<Integer> extras, List<Integer> river) {
        var visible = new ArrayList<Integer>();
        for (var meld : melds) visible.addAll(meld.tiles());
        visible.addAll(extras);
        return new Seat(points, visible, river);
    }

    static Seat seat(RiichiView.Seat p) {
        return seat(p.points(), p.melds(), p.norths(),
            p.river().stream().filter(d -> !d.called()).map(RiichiDiscard::tile).toList());
    }

    static Seat seat(McrView.Seat p) {
        return seat(p.points(), p.melds(), p.flowers(),
            p.river().stream().filter(d -> !d.called()).map(McrDiscard::tile).toList());
    }

    static Seat seat(HongKongView.Seat p) {
        return seat(p.points(), p.melds(), p.flowers().stream().map(FlowerTile::id).toList(),
            p.river().stream().filter(d -> !d.called()).map(HongKongDiscard::tile).toList());
    }

    static Seat seat(ZungJungView.Seat p) {
        return seat(p.points(), p.melds(), List.of(),
            p.river().stream().filter(d -> !d.called()).map(ZungJungDiscard::tile).toList());
    }

    static Seat seat(SichuanView.Seat p, int points) {
        return seat(points, p.melds(), List.of(),
            p.river().stream().filter(d -> !d.claimed()).map(SichuanPlayerState.Discard::tile).toList());
    }

    private static int seconds(TimeControl.Clock clock) {
        return clock != null && clock.active() ? clock.moveSeconds() + clock.reserveSeconds() : -1;
    }

    private static List<Long> deltas(List<Integer> changes) {
        return changes.stream().map(Integer::longValue).toList();
    }

    private static Game project(TableSession session, UUID actor, int viewer, boolean canImport, boolean results) {
        return switch (session) {
            case RiichiSession s -> {
                var v = s.view(actor);
                yield new Game(v.decision(), v.handNumber(), v.turn(), v.remaining(),
                    v.focus() == null ? -1 : v.focus().tile(), seconds(v.clocks().get(viewer)), v.handling(),
                    v.dealer(), v.wins().stream().map(RiichiView.Win::seat).toList(), deltas(v.deltas()),
                    v.wall().stream().filter(tile -> tile >= 0).toList(),
                    v.seats().stream().map(TableView::seat).toList(),
                    v.seats().get(viewer).hand(), v.actions().stream().map(a -> new Action(a.type(), a.tiles())).toList(),
                    results ? LiveHand.positions(CalculatorImports.fromLive(v))
                        : canImport ? LiveHand.current(CalculatorImports.fromHand(v)) : List.of());
            }
            case McrSession s -> {
                var match = s.view(actor);
                var v = match.game();
                yield new Game(v.decision(), v.handNumber(), v.turn(), v.remaining(),
                    v.focus() == null ? -1 : v.focus().tile(), seconds(match.clocks().get(viewer)), v.handling(), v.dealer(),
                    v.result() instanceof McrSettlement.Win win ? List.of(win.winner()) : List.of(),
                    v.result() == null ? List.of() : deltas(v.result().deltas()), List.of(),
                    v.seats().stream().map(TableView::seat).toList(),
                    v.seats().get(viewer).hand(), v.actions().stream().map(a -> new Action(a.type(), a.tiles())).toList(),
                    results ? LiveHand.positions(CalculatorImports.fromLive(v))
                        : canImport ? LiveHand.current(CalculatorImports.fromHand(v)) : List.of());
            }
            case HongKongSession s -> {
                var match = s.view(actor);
                var v = match.game();
                yield new Game(v.decision(), v.handNumber(), v.turn(), v.remaining(),
                    v.focus() == null ? -1 : v.focus().tile(), seconds(match.clocks().get(viewer)), v.handling(), v.dealer(),
                    v.result() == null || v.result().draw() ? List.of() : List.of(v.result().win().winner()),
                    v.result() == null ? List.of() : deltas(v.result().deltas()), List.of(),
                    v.seats().stream().map(TableView::seat).toList(),
                    v.seats().get(viewer).hand(), v.actions().stream().map(a -> new Action(a.type(), a.tiles())).toList(),
                    results ? LiveHand.positions(CalculatorImports.fromLive(v))
                        : canImport ? LiveHand.current(CalculatorImports.fromHand(v)) : List.of());
            }
            case ZungJungSession s -> {
                var match = s.view(actor);
                var v = match.game();
                yield new Game(v.decision(), v.handNumber(), v.turn(), v.remaining(),
                    v.focus() == null ? -1 : v.focus().tile(), seconds(match.clocks().get(viewer)), v.handling(), v.dealer(),
                    v.result() == null || v.result().draw() ? List.of() : List.of(v.result().win().winner()),
                    v.result() == null ? List.of() : deltas(v.result().deltas()), List.of(),
                    v.seats().stream().map(TableView::seat).toList(),
                    v.seats().get(viewer).hand(), v.actions().stream().map(a -> new Action(a.type(), a.tiles())).toList(),
                    results ? LiveHand.positions(CalculatorImports.fromLive(v))
                        : canImport ? LiveHand.current(CalculatorImports.fromHand(v)) : List.of());
            }
            case TaiwanSession s -> {
                var match = s.view(actor);
                var v = match.game();
                var seats = new ArrayList<Seat>();
                for (var p : v.seats()) seats.add(seat(match.scores().get(seats.size()), p.melds(),
                    p.flowers().stream().map(FlowerTile::id).toList(), p.river()));
                yield new Game(v.decision(), match.handNumber(), v.turn(), v.drawable(),
                    v.focus() == null ? -1 : v.focus().tile(), seconds(match.clock()), v.handling(), v.dealer(),
                    v.result() == null || v.result().winner() == null ? List.of() : List.of(v.result().winner()),
                    v.result() == null ? List.of() : v.result().deltas(), List.of(), seats,
                    v.seats().get(viewer).concealed(), v.actions().stream().map(a -> new Action(a.type(), a.tiles())).toList(),
                    results ? LiveHand.positions(CalculatorImports.fromLive(v))
                        : canImport ? LiveHand.current(CalculatorImports.fromHand(v)) : List.of());
            }
            case SichuanSession s -> {
                var match = s.view(actor);
                var v = match.game();
                var seats = new ArrayList<Seat>();
                for (var p : v.seats()) seats.add(seat(p, v.scores().get(seats.size())));
                yield new Game(v.decision(), v.handNumber(), v.turn(), v.wall().remaining(), v.focus(),
                    seconds(match.clocks().get(viewer)), v.handling(), v.dealer(),
                    v.winners().stream().map(SichuanView.Winner::seat).toList(),
                    v.result() == null ? List.of() : deltas(v.result().deltas()), List.of(), seats, v.seats().get(viewer).hand(),
                    v.actions().stream().map(a -> new Action(a.type().name().toLowerCase(Locale.ROOT), a.tiles(), a.suit())).toList(),
                    results ? LiveHand.positions(CalculatorImports.fromLive(v))
                        : canImport ? LiveHand.current(CalculatorImports.fromHand(v)) : List.of());
            }
            default -> throw new IllegalStateException("Unsupported table variant " + session.variant());
        };
    }
}
