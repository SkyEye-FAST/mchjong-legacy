package top.skyeyefast.mchjong.legacy;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.stream.IntStream;
import top.skyeyefast.mchjong.engine.*;

/** Only the intended recipient's legal choices and visible tiles cross the network. */
record TableView(UUID incarnation, long roomDecision, String variant, int viewer, int host, Lobby lobby,
                 List<Member> members, List<Option> controls, ExitVote exitVote, boolean finished, boolean settlement,
                 boolean standings, Game scored, RiichiView riichi, List<LiveHand> riichiCalculations,
                 String profile, FreePlayView freePlay, boolean paused,
                 PaymentDrawers.View drawers, boolean allowHints, boolean hints, boolean freeCalculator,
                 int dealTicks, int dealWaitTicks, MatchAutomation automation, BotServiceState botService,
                 LegacyWorldSettings.Policy worldPolicy, boolean canEditWorld, TaiwanBill taiwanBill,
                 List<Wait> waits, ScoreBill scoreBill,
                 SettlementTiming.View settlementTiming, List<ScoreBill> scoreBills, List<BillNote> billNotes,
                 List<PointTransfer> settlementTransfers, List<String> drawStatuses, List<List<Integer>> drawWaits,
                 RoomInfo roomInfo) {
    record RoomInfo(boolean manual, TimeControl clock, boolean manualTimeout,
                    PlayerHandVisibility visibility, boolean openHands, MatchRules rules,
                    List<ExternalBot> externalBots) {
        RoomInfo {
            externalBots = externalBots == null ? List.of() : List.copyOf(externalBots);
        }
    }
    record ClaimBanner(int tile, List<Integer> winners) {}
    record Wait(int kind, int remaining) {}
    record BillRow(String key, String suffix, String valueKey, int valueArg) {}
    record BillNote(String key, int seatA, int seatB, long amount, String variantUnit,
                    long extra1, int extra2, int extra3, String subKey) {
        BillNote(String key, int seatA, int seatB, int amount, String variantUnit) {
            this(key, seatA, seatB, amount, variantUnit, -1, -1, 0, null);
        }
    }
    record ScoreBill(int winner, int fromSeat, int winTile, String sourceKey, String totalKey, int totalArg,
                     int totalArg2, List<BillRow> rows) {
        ScoreBill(int winner, int fromSeat, int winTile, String sourceKey, String totalKey, int totalArg,
                  List<BillRow> rows) {
            this(winner, fromSeat, winTile, sourceKey, totalKey, totalArg, 0, rows);
        }
    }

    TableView(UUID incarnation, long roomDecision, String variant, int viewer, int host, Lobby lobby,
              List<Member> members, List<Option> controls, ExitVote exitVote, boolean finished, boolean settlement,
              boolean standings, Game scored, RiichiView riichi, List<LiveHand> riichiCalculations,
              String profile, FreePlayView freePlay, boolean paused,
              PaymentDrawers.View drawers, boolean allowHints, boolean hints, boolean freeCalculator,
              int dealTicks, int dealWaitTicks, MatchAutomation automation, BotServiceState botService,
              LegacyWorldSettings.Policy worldPolicy, boolean canEditWorld, TaiwanBill taiwanBill,
              List<Wait> waits, ScoreBill scoreBill,
              SettlementTiming.View settlementTiming, List<ScoreBill> scoreBills, List<BillNote> billNotes,
              List<PointTransfer> settlementTransfers, List<String> drawStatuses, List<List<Integer>> drawWaits) {
        this(incarnation, roomDecision, variant, viewer, host, lobby, members, controls, exitVote, finished, settlement,
            standings, scored, riichi, riichiCalculations, profile, freePlay, paused, drawers, allowHints, hints, freeCalculator,
            dealTicks, dealWaitTicks, automation, botService, worldPolicy, canEditWorld, taiwanBill, waits, scoreBill,
            settlementTiming, scoreBills, billNotes, settlementTransfers, drawStatuses, drawWaits,
            lobby == null ? null : new RoomInfo(lobby.manual(), lobby.clock(), lobby.manualTimeout(),
                lobby.visibility(), lobby.openHands(), lobby.rules(), lobby.externalBots()));
    }

    TableView(UUID incarnation, long roomDecision, String variant, int viewer, int host, Lobby lobby,
              List<Member> members, List<Option> controls, ExitVote exitVote, boolean finished, boolean settlement,
              boolean standings, Game scored, RiichiView riichi, List<LiveHand> riichiCalculations,
              String profile, FreePlayView freePlay, boolean paused,
              PaymentDrawers.View drawers, boolean allowHints, boolean hints, boolean freeCalculator,
              int dealTicks, int dealWaitTicks, MatchAutomation automation, BotServiceState botService,
              LegacyWorldSettings.Policy worldPolicy, boolean canEditWorld, TaiwanBill taiwanBill,
              List<Wait> waits, ScoreBill scoreBill) {
        this(incarnation, roomDecision, variant, viewer, host, lobby, members, controls, exitVote, finished, settlement,
            standings, scored, riichi, riichiCalculations, profile, freePlay, paused, drawers, allowHints, hints, freeCalculator,
            dealTicks, dealWaitTicks, automation, botService, worldPolicy, canEditWorld, taiwanBill, waits, scoreBill,
            null, scoreBill == null ? List.of() : List.of(scoreBill), List.of(), List.of(), List.of(), List.of(),
            lobby == null ? null : new RoomInfo(lobby.manual(), lobby.clock(), lobby.manualTimeout(),
                lobby.visibility(), lobby.openHands(), lobby.rules(), lobby.externalBots()));
    }

    TableView(UUID incarnation, long roomDecision, String variant, int viewer, int host, Lobby lobby,
              List<Member> members, List<Option> controls, ExitVote exitVote, boolean finished, boolean settlement,
              boolean standings, Game scored, RiichiView riichi, List<LiveHand> riichiCalculations,
              String profile, FreePlayView freePlay, boolean paused,
              PaymentDrawers.View drawers, boolean allowHints, boolean hints, boolean freeCalculator,
              int dealTicks, int dealWaitTicks, MatchAutomation automation, BotServiceState botService,
              LegacyWorldSettings.Policy worldPolicy, boolean canEditWorld, TaiwanBill taiwanBill) {
        this(incarnation, roomDecision, variant, viewer, host, lobby, members, controls, exitVote, finished, settlement,
            standings, scored, riichi, riichiCalculations, profile, freePlay, paused, drawers, allowHints, hints, freeCalculator,
            dealTicks, dealWaitTicks, automation, botService, worldPolicy, canEditWorld, taiwanBill, List.of(), null);
    }

    TableView {
        // Multi-ron positions share the immutable RiichiView rules. Keep the definitions once on the wire.
        if (riichi != null && !riichi.rules().yakuSelection().isDefault() && !riichiCalculations.isEmpty())
            riichiCalculations = riichiCalculations.stream().map(hand -> hand.withRules(null)).toList();
        if (worldPolicy == null) {
            worldPolicy = LegacyWorldSettings.Policy.DEFAULT;
            canEditWorld = false;
        }
        if (waits == null) waits = List.of();
        if (scoreBills == null) scoreBills = scoreBill == null ? List.of() : List.of(scoreBill);
        if (billNotes == null) billNotes = List.of();
        if (settlementTransfers == null) settlementTransfers = List.of();
        if (drawStatuses == null) drawStatuses = List.of();
        if (drawWaits == null) drawWaits = List.of();
    }

    record Lobby(RoomSeating.Stage stage, boolean manual, TimeControl clock, boolean manualTimeout,
                 PlayerHandVisibility visibility, boolean openHands, MatchRules rules, PreparationProblem equipmentProblem,
                 List<PreparationProblem> equipmentProblems, List<ExternalBot> externalBots, Integer redOptions) {
        static final int ALL_RED_OPTIONS = 0x3F;

        Lobby(RoomSeating.Stage stage, boolean manual, TimeControl clock, boolean manualTimeout,
              PlayerHandVisibility visibility, boolean openHands, MatchRules rules, PreparationProblem equipmentProblem,
              List<PreparationProblem> equipmentProblems, List<ExternalBot> externalBots) {
            this(stage, manual, clock, manualTimeout, visibility, openHands, rules, equipmentProblem,
                equipmentProblems, externalBots, ALL_RED_OPTIONS);
        }

        Lobby(RoomSeating.Stage stage, boolean manual, TimeControl clock, boolean manualTimeout,
              PlayerHandVisibility visibility, boolean openHands, MatchRules rules, PreparationProblem equipmentProblem,
              List<ExternalBot> externalBots) {
            this(stage, manual, clock, manualTimeout, visibility, openHands, rules, equipmentProblem,
                equipmentProblem == null ? List.of() : List.of(equipmentProblem), externalBots, ALL_RED_OPTIONS);
        }
        Lobby {
            equipmentProblems = equipmentProblems == null
                ? (equipmentProblem == null ? List.of() : List.of(equipmentProblem)) : List.copyOf(equipmentProblems);
            if (equipmentProblem == null && !equipmentProblems.isEmpty()) equipmentProblem = equipmentProblems.getFirst();
            externalBots = externalBots == null ? List.of() : List.copyOf(externalBots);
            if (redOptions == null) redOptions = ALL_RED_OPTIONS;
        }
    }
    record Member(String name, boolean bot, boolean ready, PlayerPresence presence, int wind, String difficulty,
                  String externalBotId, UUID id) {
        boolean seated() { return presence == PlayerPresence.SEATED; }
    }

    RoomInfo effectiveRoom() {
        if (roomInfo != null) return roomInfo;
        if (lobby != null) return new RoomInfo(lobby.manual(), lobby.clock(), lobby.manualTimeout(),
            lobby.visibility(), lobby.openHands(), lobby.rules(), lobby.externalBots());
        return null;
    }

    MatchRules matchRules() {
        if (lobby != null) return lobby.rules();
        return roomInfo != null ? roomInfo.rules() : null;
    }

    String botName(Member member) {
        List<ExternalBot> bots = lobby != null ? lobby.externalBots()
            : roomInfo != null ? roomInfo.externalBots()
            : riichi != null ? riichi.externalBots() : List.of();
        for (var bot : bots) if (bot.id().equals(member.externalBotId())) return bot.name();
        return member.externalBotId();
    }
    record Option(int index, String name, List<Integer> arguments) {}
    record TaiwanAward(String id, YakuSet.Text custom, int tai) {}
    record TaiwanBill(int winner, Integer supplier, int rawTai, int tai, List<TaiwanAward> awards) {
        static TaiwanBill of(TaiwanView view) {
            var result = view.result();
            if (result == null || result.winner() == null) return null;
            // Never copy the winner-only WinFacts or concealed tiles into a public receipt.
            var awards = new ArrayList<>(result.awards());
            if (result.flowerAward() != null) awards.add(result.flowerAward());
            return new TaiwanBill(result.winner(), result.supplier(), result.rawTai(), result.tai(),
                awards.stream().map(a -> {
                    var custom = view.rules().yakuSelection().find(a.id());
                    return new TaiwanAward(a.id(), custom == null ? null : custom.name(), a.tai());
                }).toList());
        }
    }
    record Seat(long points, List<Integer> hand, List<Meld> melds, List<Integer> extras,
                List<Integer> river, int sideways, int drawn, boolean exposed,
                int voidSuit, boolean ready, boolean winForbidden, long drawnDiscards) {
        Seat(long points, List<Integer> hand, List<Meld> melds, List<Integer> extras,
             List<Integer> river, int sideways, int drawn, boolean exposed,
             int voidSuit, boolean ready, boolean winForbidden) {
            this(points, hand, melds, extras, river, sideways, drawn, exposed, voidSuit, ready, winForbidden, 0);
        }
        /** Whether the player put down the tile just drawn. Everybody at the table saw where it came from. */
        boolean tsumogiri(int index) { return (drawnDiscards >>> index & 1) != 0; }
        Seat(long points, List<Integer> hand, List<Meld> melds, List<Integer> extras,
             List<Integer> river, int sideways, int drawn, boolean exposed) {
            this(points, hand, melds, extras, river, sideways, drawn, exposed, -1, false, false);
        }
        Seat(long points, List<Integer> hand, List<Meld> melds, List<Integer> extras, List<Integer> river, int sideways) {
            this(points, hand, melds, extras, river, sideways, Tile.ABSENT, false, -1, false, false);
        }
        Seat(long points, List<Integer> hand, List<Meld> melds, List<Integer> extras, List<Integer> river) {
            this(points, hand, melds, extras, river, Tile.ABSENT);
        }
    }
    record Action(String name, List<Integer> tiles, int suit) {
        Action(Enum<?> type, List<Integer> tiles) { this(type.name().toLowerCase(Locale.ROOT), tiles, -1); }
    }
    record Game(long decision, int handNumber, int turn, int remaining, int focus, TimeControl.Clock clock,
                ManualHandlingView handling, int dealer, List<Integer> winners, List<Long> deltas,
                List<Integer> wall, String phase, boolean eastWestLongWall, boolean openHands,
                List<Seat> seats, List<Action> actions, List<LiveHand> calculations,
                List<Integer> selfDraws, boolean exhaustiveDraw, List<Integer> handlingSources,
                int roundWind, int continuation, int matchHands, List<ClaimBanner> multiWinClaims,
                boolean responded) {
        Game(long decision, int handNumber, int turn, int remaining, int focus, TimeControl.Clock clock,
             ManualHandlingView handling, int dealer, List<Integer> winners, List<Long> deltas,
             List<Integer> wall, String phase, boolean eastWestLongWall, boolean openHands,
             List<Seat> seats, List<Action> actions, List<LiveHand> calculations,
             List<Integer> selfDraws, boolean exhaustiveDraw, List<Integer> handlingSources,
             int roundWind, int continuation, int matchHands, List<ClaimBanner> multiWinClaims) {
            this(decision, handNumber, turn, remaining, focus, clock, handling, dealer, winners, deltas,
                wall, phase, eastWestLongWall, openHands, seats, actions, calculations, selfDraws, exhaustiveDraw,
                handlingSources, roundWind, continuation, matchHands, multiWinClaims, false);
        }
        Game(long decision, int handNumber, int turn, int remaining, int focus, TimeControl.Clock clock,
             ManualHandlingView handling, int dealer, List<Integer> winners, List<Long> deltas,
             List<Integer> wall, String phase, boolean eastWestLongWall, boolean openHands,
             List<Seat> seats, List<Action> actions, List<LiveHand> calculations,
             List<Integer> selfDraws, boolean exhaustiveDraw, List<Integer> handlingSources) {
            this(decision, handNumber, turn, remaining, focus, clock, handling, dealer, winners, deltas,
                wall, phase, eastWestLongWall, openHands, seats, actions, calculations, selfDraws, exhaustiveDraw,
                handlingSources, -1, 0, 0, List.of(), false);
        }
        Game(long decision, int handNumber, int turn, int remaining, int focus, TimeControl.Clock clock,
             ManualHandlingView handling, int dealer, List<Integer> winners, List<Long> deltas,
             List<Integer> wall, String phase, boolean eastWestLongWall, boolean openHands,
             List<Seat> seats, List<Action> actions, List<LiveHand> calculations,
             List<Integer> selfDraws, boolean exhaustiveDraw) {
            this(decision, handNumber, turn, remaining, focus, clock, handling, dealer, winners, deltas,
                wall, phase, eastWestLongWall, openHands, seats, actions, calculations, selfDraws, exhaustiveDraw, List.of());
        }
        /** Whether the tile on offer is a declared kong, which lies in no river. */
        boolean robbableKong() { return focus >= 0 && seats.stream().noneMatch(seat -> seat.river().contains(focus)); }
        Game {
            // Older servers did not distinguish a discard win from a self-draw.
            if (selfDraws == null) selfDraws = List.of();
            if (handlingSources == null) handlingSources = List.of();
            if (multiWinClaims == null) multiWinClaims = List.of();
        }
        int seconds() {
            return clock != null && clock.active() ? (clock.moveTicks() + clock.reserveTicks() + 19) / 20 : -1;
        }
        List<Integer> indicators() { return wall.stream().filter(tile -> tile >= 0).toList(); }
    }

    static TableView of(TableSession session, UUID actor, PaymentDrawers.View drawers, boolean calculator) {
        return of(session, actor, drawers, calculator, null);
    }

    static TableView of(TableSession session, UUID actor, PaymentDrawers.View drawers, boolean calculator,
                        PreparationProblem equipmentProblem) {
        return of(session, actor, drawers, calculator, equipmentProblem, null);
    }

    static TableView of(TableSession session, UUID actor, PaymentDrawers.View drawers, boolean calculator,
                        PreparationProblem equipmentProblem, BotServiceState botService) {
        return of(session, actor, drawers, calculator, equipmentProblem, botService, LegacyWorldSettings.Policy.DEFAULT, false);
    }

    static TableView of(TableSession session, UUID actor, PaymentDrawers.View drawers, boolean calculator,
                        PreparationProblem equipmentProblem, BotServiceState botService,
                        LegacyWorldSettings.Policy worldPolicy, boolean canEditWorld) {
        return ofProblems(session, actor, drawers, calculator,
            equipmentProblem == null ? List.of() : List.of(equipmentProblem), botService, worldPolicy, canEditWorld);
    }

    static TableView ofProblems(TableSession session, UUID actor, PaymentDrawers.View drawers, boolean calculator,
                                List<PreparationProblem> equipmentProblems, BotServiceState botService,
                                LegacyWorldSettings.Policy worldPolicy, boolean canEditWorld) {
        return ofProblems(session, actor, drawers, calculator, equipmentProblems, botService, worldPolicy, canEditWorld,
            Lobby.ALL_RED_OPTIONS);
    }

    static TableView ofProblems(TableSession session, UUID actor, PaymentDrawers.View drawers, boolean calculator,
                                List<PreparationProblem> equipmentProblems, BotServiceState botService,
                                LegacyWorldSettings.Policy worldPolicy, boolean canEditWorld, int redOptions) {
        var room = session.roomView(actor);
        var members = members(room);
        var controls = new ArrayList<Option>();
        for (int i = 0; i < room.actions().size(); i++) {
            var action = room.actions().get(i);
            controls.add(new Option(i, action.type().name().toLowerCase(Locale.ROOT), action.arguments()));
        }
        var free = session instanceof FreePlaySession f ? f : null;
        var table = free == null || room.lobby() ? null : free.view(actor).table();
        boolean canImport = calculator && room.viewerSeat() >= 0
            && !room.paused() && room.exitVote() == null && room.settlement() == null;
        boolean results = room.settlement() != null;
        var riichi = session instanceof RiichiSession r ? r : null;
        var currentRules = MatchRules.current(session);
        var extBots = riichi == null ? List.<ExternalBot>of() : riichi.externalBots();
        var info = new RoomInfo(room.manual(), session.timeControl(), room.manualTimeout(),
            riichi == null ? null : riichi.playerHandVisibility(), riichi != null && riichi.openHands(),
            currentRules, extBots);
        var lobby = room.lobby() ? new Lobby(room.seating(), room.manual(), session.timeControl(), room.manualTimeout(),
            info.visibility(), info.openHands(), currentRules, equipmentProblems.isEmpty() ? null : equipmentProblems.getFirst(),
            equipmentProblems, extBots, redOptions) : null;
        // Projecting a table can score every ready hand again, so everything below shares one projection.
        Object projected = room.lobby() ? null : projection(session, actor);
        var live = projected instanceof RiichiView r ? r : null;
        boolean computeWaits = room.convenienceHints() && room.viewerSeat() >= 0 && !room.lobby()
            && !room.paused() && room.exitVote() == null && room.settlement() == null && free == null;
        List<Wait> waits = computeWaits ? computeWaits(projected) : List.of();
        SettlementExtras extras = results ? settlementExtras(projected) : SettlementExtras.EMPTY;
        return new TableView(room.incarnation(), room.decision(), room.variant().key(), room.viewerSeat(),
            room.host(), lobby, members, controls,
            room.exitVote(), room.lifecycle() == TableSession.Lifecycle.FINISHED,
            room.settlement() != null, room.settlement() != null && room.settlement().standings(),
            room.lobby() || free != null || live != null ? null : project(projected, room.viewerSeat(),
                canImport && room.convenienceHints(), results),
            live, live == null ? List.of() : results ? LiveHand.positions(CalculatorImports.fromLive(live))
                : canImport && room.convenienceHints() ? LiveHand.current(CalculatorImports.fromHand(live)) : List.of(),
            free == null ? null : free.profile().id(), table,
            room.paused(), drawers, room.allowConvenienceHints(), room.convenienceHints(),
            canImport && table != null && table.proposal() == null && table.dealWaitTicks() == 0,
            session.dealTicks(), session.dealWaitTicks(),
            free == null && room.lifecycle() == TableSession.Lifecycle.PLAYING ? room.automation() : null, botService,
            worldPolicy, canEditWorld,
            results && projected instanceof TaiwanSession.View taiwan ? TaiwanBill.of(taiwan.game()) : null,
            waits, extras.bills().isEmpty() ? null : extras.bills().getFirst(),
            room.settlement(), extras.bills(), extras.notes(), extras.transfers(), extras.drawStatuses(), extras.drawWaits(),
            info);
    }

    private static List<Member> members(TableRoomView room) {
        var members = new ArrayList<Member>();
        for (var seat : room.seats()) {
            var player = seat.participant();
            members.add(new Member(player.name(), player.bot(), player.ready(),
                seat.presence(), seat.wind(), player.difficulty().translationKey(), player.externalBotId(), player.id()));
        }
        return members;
    }

    /**
     * The table as it stands in the world, without what only an open table screen needs. A seated member sees their
     * own seat; without a member this is the spectators' view, which must never be built from a participant's.
     */
    static TableView world(TableSession session, UUID member, SpectatorHandVisibility visibility) {
        var room = session.roomView(member);
        var free = session instanceof FreePlaySession f ? f : null;
        RiichiView riichi = null;
        Game scored = null;
        if (!room.lobby()) {
            if (session instanceof RiichiSession r) riichi = member == null ? r.spectatorView(visibility) : r.view(member);
            else if (free == null) scored = project(projection(session, member), room.viewerSeat(), false, false);
        }
        var lobby = room.lobby() ? new Lobby(room.seating(), room.manual(), null, room.manualTimeout(), null, false, null,
            null, List.of(), List.of(), null) : null;
        return new TableView(room.incarnation(), room.decision(), room.variant().key(), room.viewerSeat(), room.host(), lobby,
            members(room), List.of(), member == null ? null : room.exitVote(),
            room.lifecycle() == TableSession.Lifecycle.FINISHED,
            room.settlement() != null, room.settlement() != null && room.settlement().standings(), scored, riichi, List.of(),
            free == null ? null : free.profile().id(), free == null || room.lobby() ? null : free.view(member).table(),
            room.paused(), null, false, false, false, session.dealTicks(), session.dealWaitTicks(), null, null, null, false,
            null, List.of(), null, null, List.of(), List.of(), List.of(), List.of(), List.of(), null);
    }

    private record SettlementExtras(List<ScoreBill> bills, List<BillNote> notes, List<PointTransfer> transfers,
                                    List<String> drawStatuses, List<List<Integer>> drawWaits) {
        static final SettlementExtras EMPTY = new SettlementExtras(List.of(), List.of(), List.of(), List.of(), List.of());
    }

    private static Object projection(TableSession session, UUID actor) {
        return switch (session) {
            case RiichiSession s -> s.view(actor);
            case McrSession s -> s.view(actor);
            case SichuanSession s -> s.view(actor);
            case TaiwanSession s -> s.view(actor);
            case HongKongSession s -> s.view(actor);
            case ZungJungSession s -> s.view(actor);
            case FreePlaySession _ -> null;
            default -> throw new IllegalStateException("Unsupported table variant " + session.variant());
        };
    }

    private static SettlementExtras settlementExtras(Object projected) {
        return switch (projected) {
            case SichuanSession.View match -> {
                var v = match.game();
                var result = v.result();
                if (result == null) yield SettlementExtras.EMPTY;
                var rules = v.rules();
                var bills = new ArrayList<ScoreBill>(result.wins().size());
                for (var w : result.wins()) {
                    var score = w.score();
                    var rows = new ArrayList<BillRow>();
                    if (score.patterns().isEmpty()) {
                        rows.add(new BillRow("sichuan.mchjong.fan.basic", "", null, 0));
                    } else {
                        for (var f : score.patterns().stream().distinct().toList()) {
                            long count = score.patterns().stream().filter(o -> o == f).count();
                            String key = f == SichuanSettlement.Fan.ROOT && !rules.separateKongFan()
                                ? "root_with_kong" : f.name().toLowerCase(Locale.ROOT);
                            rows.add(new BillRow("sichuan.mchjong.fan." + key, " ×" + count, null, 0));
                        }
                    }
                    String sourceKey = w.selfDraw() ? "sichuan.mchjong.self_draw"
                        : w.robbingKong() ? "sichuan.mchjong.robbing_kong" : "sichuan.mchjong.discard_win";
                    bills.add(new ScoreBill(w.seat(), w.supplier(), w.tile(), sourceKey,
                        "sichuan.mchjong.fan_value", score.fan(), score.value(), rows));
                }
                var notes = new ArrayList<BillNote>(result.ledger().size());
                for (var e : result.ledger()) {
                    notes.add(new BillNote("sichuan.mchjong.payment_row", e.payer(), e.recipient(), e.amount(), "sichuan",
                        e.id(), e.relatedEntry(), 0, e.type().name().toLowerCase(Locale.ROOT)));
                }
                var transfers = result.ledger().stream().filter(e -> e.recipient() >= 0)
                    .map(e -> new PointTransfer(e.payer(), e.recipient(), e.amount())).toList();
                var statuses = new ArrayList<String>();
                var waits = new ArrayList<List<Integer>>();
                if (result.exhaustive()) {
                    for (int seat = 0; seat < v.seats().size(); seat++) {
                        var status = result.drawStatus().get(seat);
                        statuses.add("sichuan.mchjong.draw." + status.name().toLowerCase(Locale.ROOT));
                        if (status == SichuanSettlement.DrawStatus.READY) {
                            var player = v.seats().get(seat);
                            waits.add(SichuanHandAnalyzer.waits(player.hand(), player.melds(), player.voidSuit(), rules)
                                .stream().map(kind -> kind * 4).toList());
                        } else {
                            waits.add(List.of());
                        }
                    }
                }
                yield new SettlementExtras(bills, notes, transfers, statuses, waits);
            }
            case McrSession.View match -> {
                var v = match.game();
                var bill = scoreBill(projected);
                var bills = bill == null ? List.<ScoreBill>of() : List.of(bill);
                var transfers = new ArrayList<PointTransfer>();
                var notes = new ArrayList<BillNote>();
                if (v.result() instanceof McrSettlement.Win w) {
                    for (int seat = 0; seat < w.deltas().size(); seat++) {
                        int d = w.deltas().get(seat);
                        if (d < 0) transfers.add(new PointTransfer(seat, w.winner(), -d));
                    }
                }
                for (var p : v.penalties()) {
                    if (p.handNumber() != v.handNumber()) continue;
                    notes.add(new BillNote("mcr.mchjong.penalty", p.offender(), -1, p.deltas().get(p.offender()), "mcr"));
                    for (int seat = 0; seat < p.deltas().size(); seat++) {
                        int d = p.deltas().get(seat);
                        if (d > 0) transfers.add(new PointTransfer(p.offender(), seat, d));
                    }
                }
                yield new SettlementExtras(bills, notes, transfers, List.of(), List.of());
            }
            case HongKongSession.View match -> {
                var v = match.game();
                var bill = scoreBill(projected);
                var bills = bill == null ? List.<ScoreBill>of() : List.of(bill);
                var transfers = new ArrayList<PointTransfer>();
                var notes = new ArrayList<BillNote>();
                var win = v.result() == null ? null : v.result().win();
                if (win != null) {
                    var deltas = v.result().deltas();
                    for (int seat = 0; seat < deltas.size(); seat++) {
                        int d = deltas.get(seat);
                        if (d >= 0) continue;
                        transfers.add(new PointTransfer(seat, win.winner(), -d));
                        String key = win.context().method() == HongKongWinContext.Method.SELF_DRAW
                            && seat == win.responsibleSeat()
                            ? "hong_kong.mchjong.liability_payment" : "hong_kong.mchjong.payment";
                        notes.add(new BillNote(key, seat, win.winner(), -d, "hong_kong"));
                    }
                }
                yield new SettlementExtras(bills, notes, transfers, List.of(), List.of());
            }
            case ZungJungSession.View match -> {
                var v = match.game();
                var bill = scoreBill(projected);
                var bills = bill == null ? List.<ScoreBill>of() : List.of(bill);
                var transfers = new ArrayList<PointTransfer>();
                var notes = new ArrayList<BillNote>();
                var win = v.result() == null ? null : v.result().win();
                if (win != null) {
                    var deltas = v.result().deltas();
                    for (int seat = 0; seat < deltas.size(); seat++) {
                        int d = deltas.get(seat);
                        if (d < 0) transfers.add(new PointTransfer(seat, win.winner(), -d));
                    }
                    if (win.fromSeat() >= 0 && win.score().points() > 25) {
                        int responsible = win.responsibleSeat();
                        if (responsible < 0) {
                            notes.add(new BillNote("zung_jung.mchjong.split_payment", -1, -1, win.score().points(), "zung_jung"));
                        } else {
                            notes.add(new BillNote("zung_jung.mchjong.responsible_payment", responsible, -1,
                                -deltas.get(responsible), "zung_jung"));
                        }
                    }
                }
                yield new SettlementExtras(bills, notes, transfers, List.of(), List.of());
            }
            case TaiwanSession.View match -> {
                var v = match.game();
                var result = v.result();
                var transfers = new ArrayList<PointTransfer>();
                var notes = new ArrayList<BillNote>();
                if (result != null) {
                    for (var t : result.transfers()) {
                        notes.add(new BillNote("taiwan.mchjong.payment", t.from(), t.to(), t.amount(), "taiwan",
                            t.base(), t.handTai(), t.dealerTai(), null));
                        if (t.amount() > 0) transfers.add(new PointTransfer(t.from(), t.to(), t.amount()));
                    }
                }
                yield new SettlementExtras(List.of(), notes, transfers, List.of(), List.of());
            }
            case null, default -> SettlementExtras.EMPTY;
        };
    }

    private static ScoreBill scoreBill(Object projected) {
        return switch (projected) {
            case McrSession.View match -> {
                var v = match.game();
                if (!(v.result() instanceof McrSettlement.Win w)) yield null;
                var rows = w.score().fans().stream().map(f -> new BillRow(
                    "mcr.mchjong.fan." + (f.mixedKongPair() ? "mixed_kong_pair" : f.id().toLowerCase(Locale.ROOT)),
                    " ×" + f.count(), null, f.points())).toList();
                yield new ScoreBill(w.winner(), w.fromSeat(), w.tile(),
                    w.fromSeat() < 0 ? "mcr.mchjong.action.self_drawn" : "mcr.mchjong.win_from",
                    "mcr.mchjong.total_fan", w.score().totalFan(), rows);
            }
            case HongKongSession.View match -> {
                var v = match.game();
                var win = v.result() == null ? null : v.result().win();
                if (win == null) yield null;
                var rows = win.score().awards().stream().map(a -> new BillRow(
                    "hong_kong.mchjong.pattern." + a.id(), "", "hong_kong.mchjong.faan", a.faan())).toList();
                String source = switch (win.context().method()) {
                    case SELF_DRAW -> win.score().shape() == null
                        ? "hong_kong.mchjong.action.flower_win" : "hong_kong.mchjong.action.self_drawn";
                    case DISCARD -> "hong_kong.mchjong.win_from_discard";
                    case ROB_ADDED_KONG, ROB_CONCEALED_KONG -> "hong_kong.mchjong.win_from_kong";
                };
                yield new ScoreBill(win.winner(), win.fromSeat(), win.tile(), source,
                    "hong_kong.mchjong.faan", win.score().faan(), rows);
            }
            case ZungJungSession.View match -> {
                var v = match.game();
                var win = v.result() == null ? null : v.result().win();
                if (win == null) yield null;
                var score = win.score();
                var rows = score.awards().isEmpty()
                    ? List.of(new BillRow("zung_jung.mchjong.chicken_hand", "",
                        score.points() == 1 ? "zung_jung.mchjong.points.one" : "zung_jung.mchjong.points.other", score.points()))
                    : score.awards().stream().map(a -> new BillRow(
                        "zung_jung.mchjong.pattern." + a.id(), "",
                        a.points() == 1 ? "zung_jung.mchjong.points.one" : "zung_jung.mchjong.points.other", a.points())).toList();
                String source = switch (win.context().method()) {
                    case SELF_DRAW -> "zung_jung.mchjong.action.self_drawn";
                    case DISCARD -> "zung_jung.mchjong.win_from_discard";
                    case ROBBING_KONG -> "zung_jung.mchjong.win_from_kong";
                };
                yield new ScoreBill(win.winner(), win.fromSeat(), win.tile(), source,
                    score.points() == 1 ? "zung_jung.mchjong.points.one" : "zung_jung.mchjong.points.other",
                    score.points(), rows);
            }
            default -> null;
        };
    }

    private static List<Wait> computeWaits(Object projected) {
        var hints = new TenpaiHints();
        List<TenpaiHints.Wait> raw = switch (projected) {
            case RiichiView match -> hints.waits(match);
            case McrSession.View match -> hints.waits(match.game());
            case SichuanSession.View match -> hints.waits(match.game());
            case TaiwanSession.View match -> hints.waits(match.game());
            case HongKongSession.View match -> hints.waits(match.game());
            case ZungJungSession.View match -> hints.waits(match.game());
            default -> List.of();
        };
        if (raw.isEmpty()) return List.of();
        var result = new ArrayList<Wait>(raw.size());
        for (var w : raw) result.add(new Wait(w.kind(), w.remaining()));
        return List.copyOf(result);
    }

    static Seat seat(RiichiView.Seat p) {
        var river = new ArrayList<Integer>();
        int sideways = Tile.ABSENT;
        for (var discard : p.river()) {
            if (discard.called()) continue;
            river.add(discard.tile());
            if (discard.riichi()) sideways = discard.tile();
        }
        return new Seat(p.points(), p.hand(), p.melds(), p.norths(), river, sideways, p.drawn(), p.exposed());
    }

    static Seat seat(McrView.Seat p) { return seat(p, false); }
    static Seat seat(McrView.Seat p, boolean settled) {
        return new Seat(p.points(), p.hand(), p.melds(), p.flowers(),
            p.river().stream().filter(d -> !d.called()).map(McrDiscard::tile).toList(),
            Tile.ABSENT, p.drawn(), settled && p.hand().stream().anyMatch(t -> t >= 0), -1, false, p.winForbidden(),
            drawnDiscards(p.river().stream().filter(d -> !d.called()).map(McrDiscard::tsumogiri).toList()));
    }

    private static long drawnDiscards(List<Boolean> river) {
        long bits = 0;
        for (int i = 0; i < river.size(); i++) if (river.get(i)) bits |= 1L << i;
        return bits;
    }

    static Seat seat(HongKongView.Seat p) { return seat(p, false); }
    static Seat seat(HongKongView.Seat p, boolean settled) {
        return new Seat(p.points(), p.hand(), p.melds(), p.flowers().stream().map(FlowerTile::id).toList(),
            p.river().stream().filter(d -> !d.called()).map(HongKongDiscard::tile).toList(), Tile.ABSENT, p.drawn(),
            settled && p.hand().stream().anyMatch(t -> t >= 0), -1, false, false,
            drawnDiscards(p.river().stream().filter(d -> !d.called()).map(HongKongDiscard::drawn).toList()));
    }

    static Seat seat(ZungJungView.Seat p) { return seat(p, false); }
    static Seat seat(ZungJungView.Seat p, boolean settled) {
        return new Seat(p.points(), p.hand(), p.melds(), List.of(),
            p.river().stream().filter(d -> !d.called()).map(ZungJungDiscard::tile).toList(), Tile.ABSENT, p.drawn(),
            settled && p.hand().stream().anyMatch(t -> t >= 0), -1, false, false,
            drawnDiscards(p.river().stream().filter(d -> !d.called()).map(ZungJungDiscard::drawn).toList()));
    }

    static Seat seat(SichuanView.Seat p, int points) { return seat(p, points, false); }
    static Seat seat(SichuanView.Seat p, int points, boolean settled) {
        return new Seat(points, p.hand(), p.melds(), List.of(),
            p.river().stream().filter(d -> !d.claimed()).map(SichuanPlayerState.Discard::tile).toList(),
            Tile.ABSENT, p.drawn(), p.won() || (settled && p.hand().stream().anyMatch(t -> t >= 0)), p.voidSuit(), false, false);
    }

    private static List<Long> deltas(List<Integer> changes) {
        return changes.stream().map(Integer::longValue).toList();
    }

    // Riichi plays use a hand token, but its automation and settlement use the room token.
    long matchDecision() { return scored == null ? roomDecision : scored.decision(); }

    Game game() {
        var v = riichi;
        if (v == null) return scored;
        var calculations = riichiCalculations;
        if (!calculations.isEmpty() && !v.rules().yakuSelection().isDefault()) {
            var rules = MatchRules.of(MahjongVariant.RIICHI, v.rules());
            calculations = calculations.stream().map(hand -> hand.withRules(rules)).toList();
        }
        return new Game(v.decision(), v.handNumber(), v.turn(), v.remaining(),
            v.focus() == null ? -1 : v.focus().tile(),
            viewer < 0 || viewer >= v.clocks().size() ? null : v.clocks().get(viewer), v.handling(),
            v.dealer(), v.wins().stream().map(RiichiView.Win::seat).toList(), deltas(v.deltas()),
            v.wall(), v.phase().name(), false, v.openHands() && !v.exhaustiveDraw(),
            v.seats().stream().map(TableView::seat).toList(),
            v.actions().stream().map(a -> new Action(a.type(), a.tiles())).toList(), calculations,
            "tsumo".equals(v.result()) ? v.wins().stream().map(RiichiView.Win::seat).toList() : List.of(),
            v.exhaustiveDraw());
    }

    /** The calculator indexes seats from East, not from the viewer or the table's first chair. */
    List<Long> calculatorPoints() {
        if (freePlay != null) {
            // The counters are public, so a player who has left the seat gets them too.
            var profile = VariantDefinitions.freePlayProfile(freePlay.profileId()).orElseThrow();
            int seats = freePlay.seatCount(), dealer = freePlay.markers().dealer();
            return IntStream.range(0, seats).mapToObj(wind -> profile.medium().displayScore(freePlay.holdings().isEmpty()
                ? profile.startingBalance() : freePlay.holdings().get((dealer + wind) % seats))).toList();
        }
        if (riichi != null) return CalculatorImports.points(riichi);
        if (scored == null || viewer < 0 || viewer >= scored.seats().size()) return null;
        int count = scored.seats().size();
        var points = new ArrayList<Long>(count);
        for (int wind = 0; wind < count; wind++) points.add(scored.seats().get((scored.dealer() + wind) % count).points());
        return points;
    }

    private static Game project(Object projected, int viewer, boolean canImport, boolean results) {
        return switch (projected) {
            case McrSession.View match -> {
                var v = match.game();
                List<Long> combinedDeltas = List.of();
                if (v.result() != null) {
                    combinedDeltas = new ArrayList<>(deltas(v.result().deltas()));
                    for (var penalty : v.penalties()) {
                        if (penalty.handNumber() != v.handNumber()) continue;
                        for (int seat = 0; seat < combinedDeltas.size(); seat++) {
                            combinedDeltas.set(seat, combinedDeltas.get(seat) + penalty.deltas().get(seat));
                        }
                    }
                }
                yield new Game(v.decision(), v.handNumber(), v.turn(), v.remaining(),
                    v.focus() == null ? -1 : v.focus().tile(), viewer < 0 ? null : match.clocks().get(viewer), v.handling(), v.dealer(),
                    v.result() instanceof McrSettlement.Win win ? List.of(win.winner()) : List.of(),
                    combinedDeltas, v.wall(), v.phase().name(), false, v.result() != null,
                    v.seats().stream().map(p -> seat(p, v.result() != null)).toList(),
                    v.actions().stream().map(a -> new Action(a.type(), a.tiles())).toList(),
                    results ? LiveHand.positions(CalculatorImports.fromLive(v))
                        : canImport ? LiveHand.current(CalculatorImports.fromHand(v)) : List.of(),
                    v.result() instanceof McrSettlement.Win win && win.fromSeat() < 0 ? List.of(win.winner()) : List.of(),
                    v.result() != null && !(v.result() instanceof McrSettlement.Win), HandlingSources.of(v),
                    v.roundWind() - Tile.EAST, 0, 0, List.of(), v.responded());
            }
            case HongKongSession.View match -> {
                var v = match.game();
                yield new Game(v.decision(), v.handNumber(), v.turn(), v.remaining(),
                    v.focus() == null ? -1 : v.focus().tile(), viewer < 0 ? null : match.clocks().get(viewer), v.handling(), v.dealer(),
                    v.result() == null || v.result().draw() ? List.of() : List.of(v.result().win().winner()),
                    v.result() == null ? List.of() : deltas(v.result().deltas()), v.wall(), v.phase().name(), false, v.result() != null,
                    v.seats().stream().map(p -> seat(p, v.result() != null)).toList(),
                    v.actions().stream().map(a -> new Action(a.type(), a.tiles())).toList(),
                    results ? LiveHand.positions(CalculatorImports.fromLive(v))
                        : canImport ? LiveHand.current(CalculatorImports.fromHand(v)) : List.of(),
                    v.result() != null && !v.result().draw() && v.result().win().fromSeat() < 0
                        ? List.of(v.result().win().winner()) : List.of(), v.result() != null && v.result().draw(), HandlingSources.of(v),
                    -1, 0, 0, List.of(), v.responded());
            }
            case ZungJungSession.View match -> {
                var v = match.game();
                yield new Game(v.decision(), v.handNumber(), v.turn(), v.remaining(),
                    v.focus() == null ? -1 : v.focus().tile(), viewer < 0 ? null : match.clocks().get(viewer), v.handling(), v.dealer(),
                    v.result() == null || v.result().draw() ? List.of() : List.of(v.result().win().winner()),
                    v.result() == null ? List.of() : deltas(v.result().deltas()), v.wall(), v.phase().name(), false, v.result() != null,
                    v.seats().stream().map(p -> seat(p, v.result() != null)).toList(),
                    v.actions().stream().map(a -> new Action(a.type(), a.tiles())).toList(),
                    results ? LiveHand.positions(CalculatorImports.fromLive(v))
                        : canImport ? LiveHand.current(CalculatorImports.fromHand(v)) : List.of(),
                    v.result() != null && !v.result().draw() && v.result().win().fromSeat() < 0
                        ? List.of(v.result().win().winner()) : List.of(), v.result() != null && v.result().draw(), HandlingSources.of(v),
                    -1, 0, 0, List.of(), v.responded());
            }
            case TaiwanSession.View match -> {
                var v = match.game();
                var seats = new ArrayList<Seat>();
                for (var p : v.seats()) {
                    var hand = p.concealed().isEmpty() ? java.util.Collections.nCopies(p.concealedCount(), Tile.HIDDEN) : p.concealed();
                    seats.add(new Seat(match.scores().get(seats.size()),
                        hand, p.melds(),
                        p.flowers().stream().map(FlowerTile::id).toList(), p.river(), Tile.ABSENT, p.drawn(),
                        v.result() != null && p.concealed().stream().anyMatch(t -> t >= 0),
                        -1, p.ready() != TaiwanWinContext.Ready.NONE, false));
                }
                yield new Game(v.decision(), match.handNumber(), v.turn(), v.drawable(),
                    v.focus() == null ? -1 : v.focus().tile(), match.clock(), v.handling(), v.dealer(),
                    v.result() == null || v.result().winner() == null ? List.of() : List.of(v.result().winner()),
                    v.result() == null ? List.of() : v.result().deltas(), v.wall(), v.phase().name(), false, false, seats,
                    v.actions().stream().map(a -> new Action(a.type(), a.tiles())).toList(),
                    results ? LiveHand.positions(CalculatorImports.fromLive(v))
                        : canImport ? LiveHand.current(CalculatorImports.fromHand(v)) : List.of(),
                    v.result() != null && v.result().winner() != null && v.result().supplier() == null
                        ? List.of(v.result().winner()) : List.of(), v.result() != null && v.result().winner() == null, HandlingSources.of(v),
                    v.roundWind() - Tile.EAST, v.continuation(), 0, List.of(), v.responded());
            }
            case SichuanSession.View match -> {
                var v = match.game();
                var seats = new ArrayList<Seat>();
                for (var p : v.seats()) seats.add(seat(p, v.scores().get(seats.size()), v.result() != null));
                var claims = new ArrayList<ClaimBanner>();
                for (var win : v.winners()) {
                    if (win.selfDraw()) continue;
                    if (claims.stream().anyMatch(c -> c.tile() == win.tile())) continue;
                    var grouped = v.winners().stream()
                        .filter(o -> !o.selfDraw() && o.tile() == win.tile() && o.supplier() == win.supplier())
                        .map(SichuanView.Winner::seat).toList();
                    if (grouped.size() > 1) claims.add(new ClaimBanner(win.tile(), grouped));
                }
                yield new Game(v.decision(), v.handNumber(), v.turn(), v.wall().remaining(), v.focus(),
                    viewer < 0 ? null : match.clocks().get(viewer), v.handling(), v.dealer(),
                    v.winners().stream().map(SichuanView.Winner::seat).toList(),
                    v.result() == null ? List.of() : deltas(v.result().deltas()), v.wall().slots(), v.phase().name(),
                    v.wall().eastWestLongWall(), v.result() != null, seats,
                    v.actions().stream().map(a -> new Action(a.type().name().toLowerCase(Locale.ROOT), a.tiles(), a.suit())).toList(),
                    results ? LiveHand.positions(CalculatorImports.fromLive(v))
                        : canImport ? LiveHand.current(CalculatorImports.fromHand(v)) : List.of(),
                    v.winners().stream().filter(SichuanView.Winner::selfDraw).map(SichuanView.Winner::seat).toList(),
                    v.result() != null && v.result().exhaustive(), HandlingSources.of(v),
                    -1, 0, v.rules().matchHands(), claims, v.submitted());
            }
            default -> throw new IllegalStateException("Unsupported table view " + projected);
        };
    }
}
