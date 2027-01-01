package top.skyeyefast.mchjong.legacy;

import com.google.gson.Gson;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import top.skyeyefast.mchjong.engine.*;
import top.skyeyefast.mchjong.engine.stats.MatchSummary;

/** Headless checks against the same embedded engine used by the mod. */
final class LobbyTest {
    private static final Gson JSON = new Gson();
    private static final UUID HOST = UUID.randomUUID();

    @Test void roomSettingsRoundTrip() {
        for (var variant : MahjongVariant.values()) checkRules(variant);
    }

    @Test void automaticSeating() { opening(false); }
    @Test void manualWindDraw() { opening(true); }

    @Test void worldPolicyRoundTripAndLiveRestrictions(@TempDir Path root) throws IOException {
        var path = root.resolve("config/mchjong-world.toml");
        var settings = new LegacyWorldSettings(path);
        require(settings.policy().gamePolicy().equals(WorldPolicy.DEFAULT), "default world rules");
        require(!settings.policy().invitationTeleport() && settings.policy().invitationsEnabled(), "travel opt-in");
        settings.set("invitationTeleport", true);
        settings.set("allowBots", false);
        settings.set("allowCustomRules", false);
        settings.set("allowExperienceRewards", true);
        settings.set("deductNegativeExperience", false);
        settings.setMaxExperienceChange(325);
        settings.setSpectatorHandVisibility(SpectatorHandVisibility.FOLLOW_PLAYERS);
        settings.setForcedPreset(RiichiPreset.TENHOU_3);
        var restored = new LegacyWorldSettings(path);
        require(restored.policy().equals(settings.policy()), "all settings survive a restart");
        var policy = restored.policy().gamePolicy();
        require(policy.limitExperienceChange(350) == 325 && policy.limitExperienceChange(-350) == 0, "bounded rewards");
        var room = room(MahjongVariant.RIICHI, false);
        act(room, "fill_bots");
        room.configureWorld(policy);
        require(room.capacity() == 3 && !room.occupied(1) && !room.occupied(2), "remove bots before resizing");
        require(snapshot(room).controls().stream().noneMatch(o -> o.name().equals("fill_bots")), "bot lock");
        require(!MatchRules.of(room.variant(), RiichiPreset.WRC.config()).apply(room, HOST, room.decision()), "preset lock");
        java.nio.file.Files.writeString(path, "allowBots = true");
        org.junit.jupiter.api.Assertions.assertThrows(IOException.class, restored::reload);
        require(restored.policy().equals(settings.policy()), "failed reload keeps the last valid policy");
    }

    @Test void privateAutomationUsesTheMatchDecision() {
        for (var variant : MahjongVariant.values()) {
            if (!VariantDefinitions.keepsRecords(variant)) continue;
            var s = room(variant, false);
            require(snapshot(s).automation() == null, "no lobby switches");
            act(s, "fill_bots");
            act(s, "begin_seating");
            s.synchronizeSeats(Map.of(HOST, s.seatOf(HOST)));
            act(s, "ready");
            for (int i = 0; i < 200 && s.lobby(); i++) s.tick();
            var view = snapshot(s);
            require(MatchAutomation.DEFAULT.equals(view.automation()), "default automation " + variant);
            var option = MatchAutomation.Option.WIN;
            require(!s.configureAutomation(HOST, s.tableId(), view.incarnation(), view.matchDecision() - 1, option, true),
                "stale decision " + variant);
            require(!s.configureAutomation(UUID.randomUUID(), s.tableId(), view.incarnation(), view.matchDecision(), option, true),
                "outsider " + variant);
            require(s.configureAutomation(HOST, s.tableId(), view.incarnation(), view.matchDecision(), option, true),
                "set automation " + variant);
            require(snapshot(s).automation().win() && s.roomView(UUID.randomUUID()).automation() == null, "private preference");
            var copy = TableSessionCodec.restore(TableSessionCodec.save(s));
            copy.synchronizeSeats(Map.of(HOST, copy.seatOf(HOST)));
            require(snapshot(copy).automation().win(), "restore automation " + variant);
        }
    }

    @Test void policyProjectionSeparatesHostAndOperator(@TempDir Path root) throws IOException {
        var settings = new LegacyWorldSettings(root.resolve("mchjong-world.toml"));
        settings.set("invitationsEnabled", false);
        settings.set("replaysEnabled", false);
        settings.set("allowCustomRules", false);
        settings.setForcedPreset(RiichiPreset.TENHOU_4);
        var policy = settings.policy();
        var room = room(MahjongVariant.RIICHI, false);
        room.configureWorld(policy.gamePolicy());
        for (boolean operator : new boolean[]{false, true}) {
            var view = TableView.of(room, HOST, null, false, null, null, policy, operator);
            var received = JSON.fromJson(JSON.toJson(view), TableView.class);
            require(received.host() == received.viewer() && received.canEditWorld() == operator, "operator is not the host role");
            require(received.worldPolicy().equals(policy) && !received.worldPolicy().invitationsEnabled()
                && !received.worldPolicy().replaysEnabled(), "published world policy");
        }
        var preset = RiichiPreset.TENHOU_4.config();
        require("forced_preset".equals(RulesEditor.policyError(policy, RiichiPreset.WRC.config())), "forced preset");
        require("custom_locked".equals(RulesEditor.policyError(policy, preset.with(RiichiRuleOption.STARTING_POINTS, 28700))),
            "fixed riichi settings locked");
        require(RulesEditor.policyError(policy, preset.with(RiichiRuleOption.KUITAN, 0)) == null,
            "preset-adjustable riichi settings stay available");
        require("custom_locked".equals(RulesEditor.policyError(policy, SichuanPreset.SBR_2025.config())), "Sichuan lock");
        require(RulesEditor.policyError(policy, TaiwanGameState.Rules.of(TaiwanPreset.values()[0].rules())) == null,
            "Taiwan presets stay available");
        require(RulesEditor.policyError(policy, new HongKongRules(false)) == null, "Hong Kong flower switch is a preset");
    }

    @Test void liveSceneUsesOnlyRecipientTiles() {
        for (var variant : MahjongVariant.values()) {
            if (!VariantDefinitions.keepsRecords(variant)) continue;
            var s = room(variant, false);
            act(s, "fill_bots");
            act(s, "begin_seating");
            s.synchronizeSeats(Map.of(HOST, s.seatOf(HOST)));
            act(s, "ready");
            for (int i = 0; i < 200; i++) {
                s.tick();
                if (!s.lobby() && !TableView.of(s, HOST, null, false).game().seats().get(s.seatOf(HOST)).hand().isEmpty()) break;
            }
            var view = snapshot(s);
            var board = new TableBoard(view, List.of(), true);
            long wall = board.pieces.stream().filter(p -> p.area() == ChineseTableScene.Area.WALL).count();
            require(wall > 0 && wall == view.game().wall().stream().filter(t -> t != Tile.ABSENT).count(), "wall " + variant);
            var hand = new TableHand(board.state, 740, TableAppearance.EMPTY);
            var own = board.state.seats().get(view.viewer()).hand();
            require(!own.isEmpty(), "deal " + variant);
            for (int id : own) {
                var point = hand.point(id);
                require(hand.pick(point.x(), point.y(), Tile.ABSENT) == id, "immersive pick " + variant);
            }
            for (var piece : board.pieces) {
                if (piece.area() == ChineseTableScene.Area.HAND && piece.seat() != view.viewer())
                    require(piece.tile() == Tile.HIDDEN, "hidden opponent " + variant);
            }
        }
    }

    @Test void debugMatchRetainsSeatsAndCannotEarnAdvancements() {
        var previous = room(MahjongVariant.RIICHI, false);
        var guest = UUID.randomUUID();
        require(previous.join(guest, "Guest", 2), "guest ready for debugging");
        require(previous.queueDebugRig("YAKUMAN"), "rig queued");
        var debug = new TableDebugSettings();
        debug.autoplay = debug.unattended = true;
        debug.seed = 42L;
        debug.paceMillis = 50;
        var game = VariantDefinitions.createDebugSession(previous.tableId(), 42, MahjongVariant.RIICHI, "MAHJONG_SOUL_4");
        game.configureDebug(debug);
        game.configureEquipment(false, game.requiredTiles());
        game.inheritDebugRig(previous);
        var events = new java.util.ArrayList<AdvancementFacts.Event>();
        AdvancementFacts.observe(game, events::add, failure -> { throw failure; });
        require(game.startSeatedMatch(previous), "debug start");
        require(game.host() == 0 && game.seatOf(guest) == 2 && game.trainingSeat(1), "debug seating");
        for (int tick = 0; tick < 200 && game.pendingReplays().isEmpty(); tick++) game.tick();
        var view = snapshot(game);
        require(view.settlement() && view.riichi().wins().getFirst().score().yakuman() > 0, "deterministic settlement");
        require(view.riichi().wins().getFirst().seat() == game.host(), "rig targets host");
        require(events.isEmpty() && LegacyDebug.tainted(game), "debug record suppression");
        var restored = TableSessionCodec.restore(TableSessionCodec.save(game));
        require(LegacyDebug.tainted(restored), "debug flag survives chunk unload");
        restored.closeMatch();
        require(!LegacyDebug.tainted(restored), "debug flag clears for the next lobby");
    }

    @Test void lastPlayerPromptIsBoundToItsTableIncarnation() {
        var s = room(MahjongVariant.RIICHI, false);
        act(s, "fill_bots");
        act(s, "begin_seating");
        s.synchronizeSeats(Map.of(HOST, s.seatOf(HOST)));
        act(s, "ready");
        for (int i = 0; i < 200 && s.lobby(); i++) s.tick();
        s.unseat(HOST, true);
        var token = UUID.randomUUID();
        var prompt = new TableLeave.Pending(HOST, s.incarnation(), s.decision(), token, 100);
        require(s.paused() && prompt.accepts(s, HOST, token, 101), "last player may answer");
        require(!prompt.accepts(s, HOST, UUID.randomUUID(), 101), "unknown token");
        require(!prompt.accepts(s, UUID.randomUUID(), token, 101), "other player");
        require(!prompt.accepts(s, HOST, token, 100 + TableLeave.LIFETIME), "expired token");
        var restored = TableSessionCodec.restore(TableSessionCodec.save(s));
        require(!prompt.accepts(restored, HOST, token, 101), "unloaded table");
        require(s.resolveLeave(HOST, true) && s.paused() && !prompt.accepts(s, HOST, token, 102), "retain once");
        require(s.join(HOST, "Host", s.seatOf(HOST)) && !s.paused(), "resume");
        s.unseat(HOST, true);
        require(s.resolveLeave(HOST, false) && s.lobby() && s.host() < 0, "end when requested");
    }

    @Test void leaveNetworkRejectsTrailingDataAndNonBooleanAnswers() {
        var packet = new TableLeave.Answer();
        packet.pos = new net.minecraft.util.math.BlockPos(18, 65, -4);
        packet.token = UUID.randomUUID();
        packet.retain = true;
        var wire = io.netty.buffer.Unpooled.buffer();
        try {
            packet.toBytes(wire);
            var received = new TableLeave.Answer();
            received.fromBytes(wire.duplicate());
            require(received.retain && packet.pos.equals(received.pos) && packet.token.equals(received.token), "leave answer");
            wire.setByte(24, 2);
            org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class, () -> received.fromBytes(wire.duplicate()));
            wire.setByte(24, 1).writeByte(0);
            org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class, () -> received.fromBytes(wire.duplicate()));
        } finally { wire.release(); }
    }

    @Test void debugPresetsCoverEveryScoredVariant() {
        for (var variant : MahjongVariant.values()) {
            if (!VariantDefinitions.keepsRecords(variant)) continue;
            var presets = new java.util.ArrayList<>(VariantDefinitions.debugPresets(variant, false));
            if (presets.isEmpty()) presets.add(null);
            for (var preset : presets) {
                var game = VariantDefinitions.createDebugSession(UUID.randomUUID(), 42, variant, preset);
                game.configureEquipment(false, game.requiredTiles());
                require(game.startBotMatch() && game.botOnlyMatch() && LegacyDebug.tainted(game), "bot match " + variant + "/" + preset);
                var restored = TableSessionCodec.restore(TableSessionCodec.save(game));
                require(restored.botOnlyMatch() && LegacyDebug.tainted(restored), "restored bots " + variant + "/" + preset);
            }
        }
    }

    @Test void washizuSeriesRulesReplayAndRecordExclusion() {
        var s = room(MahjongVariant.RIICHI, false);
        var rules = MatchRules.of(MahjongVariant.RIICHI, RiichiPreset.WASHIZU.config()
            .with(RiichiRuleOption.WASHIZU_HANCHAN, 2)
            .with(RiichiRuleOption.WASHIZU_CHALLENGER_STAKE, 30_000)
            .with(RiichiRuleOption.WASHIZU_DEFENDER_STAKE, 200_000));
        require(rules.apply(s, HOST, s.decision()), "apply washizu rules");
        var restored = TableSessionCodec.restore(TableSessionCodec.save(s));
        require(MatchRules.current(restored).equals(rules), "washizu rules persist");
        require(s.diceCount() == 0, "washizu uses zero dice");
        require(s.requiresGlassSet(), "washizu requires glass set");
        require(((RiichiRules) rules.restore()).holeWall(), "washizu uses hole wall");

        var events = new java.util.ArrayList<AdvancementFacts.Event>();
        AdvancementFacts.observe(s, events::add, failure -> { throw failure; });
        act(s, "fill_bots");
        act(s, "begin_seating");
        s.synchronizeSeats(Map.of(HOST, s.seatOf(HOST)));
        act(s, "ready");
        for (int i = 0; i < 24_000 && s.pendingReplays().isEmpty(); i++) s.tick();
        require(!s.pendingReplays().isEmpty(), "washizu produces replay");
        var match = s.pendingReplays().getFirst();
        var replay = match.payload(RiichiReplay.class);
        require(replay.hands().getFirst().washizu() != null, "washizu replay hand stores washizu state");
        require(events.isEmpty(), "washizu does not emit advancements");
        require(MatchSummary.of(match, HOST) == null, "washizu excluded from player profiles");
    }

    @Test void scoreBillAndWaitHintsRoundTripThroughGson() {
        var bill = new TableView.ScoreBill(0, 1, 4, "mcr.mchjong.win_from", "mcr.mchjong.total_fan", 16,
            List.of(new TableView.BillRow("mcr.mchjong.fan.pure_straight", "", null, 16)));
        var decoded = JSON.fromJson(JSON.toJson(bill), TableView.ScoreBill.class);
        require(bill.equals(decoded), "score bill round trip");
        var wait = new TableView.Wait(4, 3);
        require(wait.equals(JSON.fromJson(JSON.toJson(wait), TableView.Wait.class)), "wait hint round trip");
    }

    private static TableSession room(MahjongVariant variant, boolean manual) {
        var s = VariantDefinitions.createDefaultSession(UUID.randomUUID(), 42);
        s.configureWorld(WorldPolicy.DEFAULT);
        require(s.join(HOST, "Host", 0), "join");
        if (s.variant() != variant) s = s.selectVariant(HOST, s.incarnation(), s.decision(), variant);
        s.synchronizeSeats(Map.of(HOST, 0));
        require(s.configureEquipment(manual, s.requiredTiles()), "equipment");
        return s;
    }

    private static TableView snapshot(TableSession s) {
        var view = TableView.of(s, HOST, null, true);
        var received = JSON.fromJson(JSON.toJson(view), TableView.class);
        require(view.equals(received), "snapshot round trip");
        return received;
    }

    private static void checkRules(MahjongVariant variant) {
        var s = room(variant, false);
        var original = snapshot(s).lobby().rules();
        require(!new MatchRules(variant, -1, List.of()).apply(s, HOST, s.decision()), "malformed rules");
        if (original.values().isEmpty()) return;
        var proposal = switch (original.restore()) {
            case RiichiRules r -> MatchRules.of(variant, r.with(RiichiRuleOption.STARTING_POINTS, 28700));
            case SichuanRules r -> MatchRules.of(variant, SichuanRuleOption.MATCH_HANDS.with(r, 12));
            case HongKongRules r -> MatchRules.of(variant, new HongKongRules(!r.flowers()));
            case TaiwanGameState.Rules _ -> new MatchRules(variant, original.preset(), List.of(1, 13, 7, 2, 3));
            default -> throw new AssertionError(variant);
        };
        require(!proposal.apply(s, HOST, s.decision() - 1), "outdated decision");
        require(!proposal.apply(s, UUID.randomUUID(), s.decision()), "outsider");
        require(proposal.apply(s, HOST, s.decision()), "apply " + variant);
        require(snapshot(s).lobby().rules().equals(proposal), "read back " + variant);
        require(MatchRules.current(TableSessionCodec.restore(TableSessionCodec.save(s))).equals(proposal), "persist " + variant);
        require(MatchRules.of(variant, proposal.calculatorRules()).equals(proposal), "calculator rules " + variant);
    }

    private static void opening(boolean manual) {
        var s = room(MahjongVariant.RIICHI, manual);
        var three = MatchRules.of(s.variant(), RiichiPreset.TENHOU_3.config().with(RiichiRuleOption.IPPATSU, 0));
        var guest = UUID.randomUUID();
        require(s.join(guest, "Guest", 3), "fourth seat");
        require(!three.apply(s, HOST, s.decision()), "occupied fourth seat");
        require(!three.apply(s, guest, s.decision()), "guest edit");
        act(s, "kick");
        require(three.apply(s, HOST, s.decision()), "switch to three players");
        act(s, "fill_bots");
        act(s, "begin_seating");
        if (manual) {
            require(snapshot(s).lobby().stage() == RoomSeating.Stage.DRAWING, "wind lottery");
            act(s, "draw_wind");
            for (int i = 0; i < 200 && s.seatingStage() == RoomSeating.Stage.DRAWING; i++) s.tick();
        }
        s.synchronizeSeats(Map.of(HOST, s.seatOf(HOST)));
        require(snapshot(s).lobby().stage() == RoomSeating.Stage.POSITIONING, "seating");
        var four = MatchRules.of(s.variant(), RiichiPreset.TENHOU_4.config());
        require(!four.apply(s, HOST, s.decision()), "changing seats after assignment");
        act(s, "ready");
        for (int i = 0; i < 200 && s.lobby(); i++) s.tick();
        require(!s.lobby() && snapshot(s).game().seats().size() == 3, "open three-player game");
        if (manual) require(snapshot(s).automation() == null, "manual tables do not automate plays");
    }

    private static void act(TableSession s, String name) {
        var view = snapshot(s);
        var action = view.controls().stream().filter(o -> o.name().equals(name)).findFirst().orElseThrow();
        require(s.actRoom(HOST, s.tableId(), view.incarnation(), view.roomDecision(), action.index()), name);
    }

    private static void require(boolean condition, String operation) {
        if (!condition) throw new AssertionError(operation);
    }

    @Test void variantHudFieldsRoundTripViaGson() {
        var seat = new TableView.Seat(100, List.of(0), List.of(), List.of(), List.of(), Tile.ABSENT, 4, true, 2, true, true);
        var claim = new TableView.ClaimBanner(12, List.of(1, 3));
        var clock = new TimeControl.Clock(100, 300, true);
        var game = new TableView.Game(5, 2, 1, 40, -1, clock, null, 0, List.of(1, 3), List.of(10L, -10L),
            List.of(), "REACTION", true, false, List.of(seat), List.of(), List.of(), List.of(), false, List.of(),
            1, 2, 8, true, List.of(claim), true);
        var decoded = JSON.fromJson(JSON.toJson(game), TableView.Game.class);
        require(decoded.roundWind() == 1 && decoded.continuation() == 2 && decoded.matchHands() == 8, "round fields");
        require(decoded.robKongFocus() && decoded.responded(), "robKongFocus and responded");
        require(decoded.clock().equals(clock) && decoded.seconds() == 20, "clock and seconds()");
        require(decoded.multiWinClaims().size() == 1 && decoded.multiWinClaims().getFirst().tile() == 12
            && decoded.multiWinClaims().getFirst().winners().equals(List.of(1, 3)), "multiWinClaims");
        var ds = decoded.seats().getFirst();
        require(ds.voidSuit() == 2 && ds.ready() && ds.winForbidden(), "seat badge fields");
    }

    @Test void firstDiscardPickedWithTheVoidSuitIsTheClickedTile() {
        var actions = List.of(new TableView.Action("void_suit", List.of(4), 0), new TableView.Action("void_suit", List.of(20), 0),
            new TableView.Action("void_suit", List.of(), 1));
        var game = new TableView.Game(5, 1, 0, 40, -1, null, null, 0, List.of(), List.of(), List.of(), "VOIDING", false, false,
            List.of(), actions, List.of(), List.of(), false, List.of(), 0, 0, 0, false, List.of(), false);
        require(ActionStrip.voidAction(game, 4) == 0 && ActionStrip.voidAction(game, 20) == 1, "the clicked tile is chosen");
        require(ActionStrip.voidAction(game, 40) == -1, "a suit without a first discard has its own button");
    }

    @Test void settlementExtrasRoundTripViaGson() {
        var bill = new TableView.ScoreBill(0, 1, 12, "sichuan.mchjong.discard_win", "sichuan.mchjong.fan_value", 3, 8,
            List.of(new TableView.BillRow("sichuan.mchjong.fan.basic", "", null, 0)));
        var note = new TableView.BillNote("hong_kong.mchjong.liability_payment", 1, 0, 16, "hong_kong");
        var transfer = new PointTransfer(1, 0, 16);
        var timing = new SettlementTiming.View(SettlementTiming.Stage.POINTS, 120, 1);
        var vote = new ExitVote(77L, 0, 400, 3, List.of(0, 2));
        var view = new TableView(UUID.randomUUID(), 1, "sichuan", 0, 0, null, List.of(), List.of(), vote, false,
            true, false, null, null, List.of(), null, null, false, null, false, false, false, 0, 0, null, null,
            LegacyWorldSettings.Policy.DEFAULT, false, null, List.of(), bill,
            timing, List.of(bill), List.of(note), List.of(transfer),
            List.of("sichuan.mchjong.draw.ready"), List.of(List.of(0, 4)));
        var decoded = JSON.fromJson(JSON.toJson(view), TableView.class);
        require(decoded.exitVote().equals(vote) && decoded.exitVote().secondsLeft() == 20, "exitVote round trip");
        require(decoded.settlementTiming().stage() == SettlementTiming.Stage.POINTS
            && decoded.settlementTiming().ticks() == 120 && decoded.settlementTiming().skipped() == 1, "timing");
        require(decoded.scoreBills().size() == 1 && decoded.scoreBills().getFirst().totalArg2() == 8, "scoreBills");
        require(decoded.billNotes().size() == 1 && decoded.billNotes().getFirst().amount() == 16, "billNotes");
        require(decoded.settlementTransfers().size() == 1 && decoded.settlementTransfers().getFirst().points() == 16, "transfers");
        require(decoded.drawStatuses().equals(List.of("sichuan.mchjong.draw.ready")), "drawStatuses");
        require(decoded.drawWaits().equals(List.of(List.of(0, 4))), "drawWaits");
    }

    @Test void actionDecisionKeepsPendingAcrossHeartbeats() {
        var id = UUID.randomUUID();
        var actions = List.of(new TableView.Action("pass", List.of(), -1));
        var first = new TableView(id, 1, "riichi", 0, 0, null, List.of(), List.of(), null, false,
            false, false, new TableView.Game(10, 1, 0, 50, -1, null, null, 0, List.of(), List.of(),
                List.of(), "REACTION", false, false, List.of(), actions, List.of(), List.of(), false),
            null, List.of(), null, null, false, null, false, false, false, 0, 0, null, null,
            LegacyWorldSettings.Policy.DEFAULT, false, null, List.of(), null);
        var heartbeat = new TableView(id, 1, "riichi", 0, 0, null, List.of(), List.of(), null, false,
            false, false, new TableView.Game(10, 1, 0, 50, -1, new TimeControl.Clock(80, 300, true), null, 0, List.of(), List.of(),
                List.of(), "REACTION", false, false, List.of(), actions, List.of(), List.of(), false),
            null, List.of(), null, null, false, null, false, false, false, 0, 0, null, null,
            LegacyWorldSettings.Policy.DEFAULT, false, null, List.of(), null);
        var next = new TableView(id, 1, "riichi", 0, 0, null, List.of(), List.of(), null, false,
            false, false, new TableView.Game(11, 1, 1, 49, -1, null, null, 0, List.of(), List.of(),
                List.of(), "TURN", false, false, List.of(), List.of(), List.of(), List.of(), false),
            null, List.of(), null, null, false, null, false, false, false, 0, 0, null, null,
            LegacyWorldSettings.Policy.DEFAULT, false, null, List.of(), null);

        var guard = new ActionDecision();
        require(guard.receive(first) && !guard.pending(), "initial decision");
        require(guard.submit(first, 0) && guard.pending(), "submit marks pending");
        require(!guard.submit(first, 0), "double submit blocked");
        require(!guard.receive(heartbeat) && guard.pending(), "heartbeat does not clear pending");
        require(guard.receive(next) && !guard.pending(), "new decision clears pending");
    }

    @Test void emptyLobbyRetainsVariantRulesAndClock() {
        var s = room(MahjongVariant.SICHUAN, false);
        var rules = MatchRules.of(MahjongVariant.SICHUAN, SichuanRuleOption.MATCH_HANDS.with(SichuanPreset.SBR_2025.config(), 12));
        require(rules.apply(s, HOST, s.decision()), "apply sichuan rules");
        var clock = new TimeControl(45, 12);
        require(s.configureClock(HOST, clock), "apply clock");
        s.unseat(HOST, true);
        require(s.host() < 0 && s.lobby(), "empty lobby");
        var restored = TableSessionCodec.restore(TableSessionCodec.save(s));
        require(restored.variant() == MahjongVariant.SICHUAN, "retained variant");
        require(MatchRules.current(restored).equals(rules), "retained rules");
        require(restored.timeControl().equals(clock), "retained clock");
    }

    @Test void redFiveRuleValidationAndLobbyRedOptionsRoundTrip() {
        var s = room(MahjongVariant.RIICHI, false);
        var fourReds = MatchRules.of(MahjongVariant.RIICHI, RiichiPreset.TENHOU_4.config().with(RiichiRuleOption.RED_FIVES, RedFives.FOUR.ordinal()));
        var washizu = MatchRules.of(MahjongVariant.RIICHI, RiichiPreset.WASHIZU.config());
        java.util.function.Predicate<TableRules> onlyThree = rules ->
            !(rules instanceof RiichiRules r) || r.preset() == RiichiPreset.WASHIZU || r.redFives() == RedFives.THREE;
        require(!fourReds.apply(s, HOST, s.decision(), onlyThree), "unsuppliable red fives rejected");
        require(washizu.apply(s, HOST, s.decision(), onlyThree), "washizu exempted from single-box red check");

        var lobbyZero = new TableView.Lobby(RoomSeating.Stage.GATHERING, false, new TimeControl(20, 5), false,
            PlayerHandVisibility.SELF, false, washizu, null, List.of(), List.of(), 0);
        var decodedZero = JSON.fromJson(JSON.toJson(lobbyZero), TableView.Lobby.class);
        require(decodedZero.redOptions() == 0, "explicit zero redOptions preserved");

        var legacyJson = JSON.toJsonTree(lobbyZero).getAsJsonObject();
        legacyJson.remove("redOptions");
        var decodedLegacy = JSON.fromJson(legacyJson, TableView.Lobby.class);
        require(decodedLegacy.redOptions() == TableView.Lobby.ALL_RED_OPTIONS, "missing redOptions defaults to all");
    }

    @Test void roomInfoRoundTripsAndHandlesLegacyNull() {
        var rules = MatchRules.of(MahjongVariant.SICHUAN, SichuanPreset.SBR_2025.config());
        var info = new TableView.RoomInfo(true, new TimeControl(30, 10), true,
            PlayerHandVisibility.SELF, false, rules, List.of());
        var view = new TableView(UUID.randomUUID(), 1, "sichuan", 0, 0, null, List.of(), List.of(), null,
            false, false, false, null, null, List.of(), null, null, false, null, false, false, false, 0, 0,
            null, null, LegacyWorldSettings.Policy.DEFAULT, false, null, List.of(), null,
            null, List.of(), List.of(), List.of(), List.of(), List.of(), info);
        var decoded = JSON.fromJson(JSON.toJson(view), TableView.class);
        require(decoded.effectiveRoom() != null && decoded.effectiveRoom().manual()
            && decoded.effectiveRoom().manualTimeout()
            && decoded.effectiveRoom().clock().equals(new TimeControl(30, 10))
            && rules.equals(decoded.matchRules()), "roomInfo round trip");

        var legacyJson = JSON.toJsonTree(view).getAsJsonObject();
        legacyJson.remove("roomInfo");
        var decodedLegacy = JSON.fromJson(legacyJson, TableView.class);
        require(decodedLegacy.effectiveRoom() == null && decodedLegacy.matchRules() == null, "legacy null roomInfo");
    }

    @Test void resultReadoutAndSettlementPresentationAdvanceOnce() {
        var readout = new ResultReadout(List.of(List.of("riichi", "pinfu")), List.of("mangan"), 0);
        require(readout.tick(100, false) == null, "waits before first row");
        var e1 = readout.tick(400, false);
        require(e1 != null && e1.stage() == ResultReadout.Stage.YAKU && "riichi".equals(e1.voice()), "first row");
        require(readout.visibleRows(0) == 1 && readout.scoredAt(0) < 0, "first row visible before points");
        require(readout.tick(1200, true) == null, "speaking pauses progression");
        var e2 = readout.tick(1200, false);
        require(e2 != null && e2.stage() == ResultReadout.Stage.YAKU && "pinfu".equals(e2.voice()), "second row");
        require(readout.tick(2000, false) == null, "quiet pause before points");
        var e3 = readout.tick(2350, false);
        require(e3 != null && e3.stage() == ResultReadout.Stage.POINTS && readout.scoredAt(0) == 2350, "points revealed");
        var e4 = readout.tick(3150, false);
        require(e4 != null && e4.stage() == ResultReadout.Stage.LIMIT && readout.limitVisible(0), "limit seal revealed");
        require(readout.tick(4050, false) == null, "quiet pause after limit");
        var e5 = readout.tick(4350, false);
        require(e5 != null && e5.stage() == ResultReadout.Stage.COMPLETE && readout.complete(), "readout complete");

        var presentation = new SettlementPresentation(readout, false, 0);
        var timing = new SettlementTiming.View(SettlementTiming.Stage.PRESENTATION, 100, 0);
        int[] acks = {0};
        require(!presentation.tick(timing, true, 4350 + SettlementTiming.DETAILS_HOLD_TICKS * 50L, () -> acks[0]++),
            "reveal gates auto-ack");
        require(acks[0] == 0, "no ack during draw reveal");
        require(!presentation.tick(timing, false, 4350 + SettlementTiming.DETAILS_HOLD_TICKS * 50L - 1, () -> acks[0]++),
            "waits full hold delay");
        require(presentation.tick(timing, false, 4350 + SettlementTiming.DETAILS_HOLD_TICKS * 50L, () -> acks[0]++),
            "switches to points after hold");
        require(acks[0] == 1, "sends ack once");
        presentation.tick(timing, false, 10000, () -> acks[0]++);
        require(acks[0] == 1, "does not resend ack");
    }

    @Test void skippingASettlementReadsShowsAndThenVotes() {
        var readout = new ResultReadout(List.of(List.of("riichi", "pinfu")), java.util.Collections.singletonList(null), 0);
        var presentation = new SettlementPresentation(readout, false, 0);
        int[] acks = {0}, votes = {0};
        Runnable skip = () -> presentation.skip(1000, () -> readout.finish(1000), () -> acks[0]++, () -> votes[0]++);
        skip.run();
        require(readout.complete() && readout.visibleRows(0) == 2 && acks[0] == 0 && votes[0] == 0, "first press shows the whole hand");
        skip.run();
        require(presentation.page() == TableResults.Page.POINTS && acks[0] == 1 && votes[0] == 0, "second press shows the points");
        skip.run();
        require(acks[0] == 1 && votes[0] == 1, "third press asks for the next hand");

        var standings = new SettlementTiming.View(SettlementTiming.Stage.STANDINGS, 100, 0);
        presentation.tick(standings, false, 2000, () -> acks[0]++);
        require(presentation.page() == TableResults.Page.MATCH && acks[0] == 1, "standings open their own page");

        // A page the player chose stays open.
        var chosen = new SettlementPresentation(readout, false, 0);
        chosen.select(TableResults.Page.PAYMENTS, 1500, () -> {}, () -> acks[0]++);
        chosen.tick(standings, false, 2000, () -> acks[0]++);
        require(chosen.page() == TableResults.Page.PAYMENTS && acks[0] == 1, "chosen page stays");
    }

    @Test void settlementFrameKeepsItsButtonsApart() {
        for (int width : new int[] {320, 427, 480, 640, 960}) for (int calculator : new int[] {0, 90, 140}) for (int drawer : new int[] {0, 72, 110}) {
            var frame = new ResultFrame(width, 240, width - 120, false);
            var footer = frame.buttons(calculator, drawer);
            var row = new java.util.ArrayList<ResultFrame.Rect>();
            row.add(footer.table());
            require((footer.calculator() == null) == (calculator == 0) && (footer.drawer() == null) == (drawer == 0), "all buttons present");
            if (footer.calculator() != null) row.add(footer.calculator());
            if (footer.drawer() != null) row.add(footer.drawer());
            row.add(footer.primary());
            int from = frame.left();
            for (var button : row) {
                require(button.left() >= from && button.width() >= 40 && button.right() <= frame.right(),
                    width + "/" + calculator + "/" + drawer + ": " + row);
                from = button.right() + 1;
            }
            require(frame.body().bottom() <= footer.table().top() && frame.body().top() >= frame.tabTop() + frame.tabHeight(), "body between rows");
        }
    }

    @Test void taiwanSettlementHidesOtherHandsFromEachViewer() {
        var concealed = new top.skyeyefast.mchjong.engine.Meld(top.skyeyefast.mchjong.engine.Meld.Type.CONCEALED_QUAD, List.of(8, 9, 10, 11), 0, -1);
        var seats = new java.util.ArrayList<TableResultState.Seat>();
        for (int i = 0; i < 4; i++) seats.add(new TableResultState.Seat(0, List.of(0, 4), List.of(concealed), i == 2, "P" + i,
            null, false, "", MahjongVariant.TAIWAN));
        var state = new TableResultState("", 0, seats, List.of(), List.of(), List.of(0L, 0L, 0L, 0L), List.of(), List.of(),
            List.of(), List.of(), 0, 0, false, null, false, _ -> false);
        var seen = state.withViewer(0);
        require(seen.seats().get(0).hand().equals(List.of(0, 4)), "own hand stays");
        require(seen.seats().get(1).hand().stream().allMatch(tile -> tile < 0)
            && seen.seats().get(1).melds().getFirst().tiles().stream().allMatch(tile -> tile < 0), "closed hand is hidden");
        require(seen.seats().get(2).hand().stream().allMatch(tile -> tile < 0), "the winning hand has its own page");
        require(state.withViewer(1).seats().get(1).hand().equals(List.of(0, 4)), "each viewer sees their own");
    }

    @Test void tieBreakRanksFollowFirstDealer() {
        var seats = List.of(
            new TableResultState.Seat(25000, List.of(), List.of(), false, "A", null, false, "", MahjongVariant.RIICHI),
            new TableResultState.Seat(25000, List.of(), List.of(), false, "B", null, false, "", MahjongVariant.RIICHI),
            new TableResultState.Seat(25000, List.of(), List.of(), false, "C", null, false, "", MahjongVariant.RIICHI),
            new TableResultState.Seat(25000, List.of(), List.of(), false, "D", null, false, "", MahjongVariant.RIICHI));
        require(TableResultState.computeRank(seats, List.of(), 2, false, 2, false) == 1, "firstDealer ranks 1st");
        require(TableResultState.computeRank(seats, List.of(), 2, false, 3, false) == 2, "next seat ranks 2nd");
        require(TableResultState.computeRank(seats, List.of(), 2, false, 0, false) == 3, "seat 0 ranks 3rd");
        require(TableResultState.computeRank(seats, List.of(), 2, false, 1, false) == 4, "seat 1 ranks 4th");
        require(TableResultState.computeRank(seats, List.of(), 2, true, 0, false) == 1, "sharedRanks ties all 1st");
    }

    @Test void billNoteExtendedFieldsRoundTripAndLegacyDefaults() {
        var sichuan = new TableView.BillNote("sichuan.mchjong.payment_row", 1, -1, 4, "sichuan", 2, 0, 0, "kong");
        var decoded = JSON.fromJson(JSON.toJson(sichuan), TableView.BillNote.class);
        require(decoded.extra1() == 2 && decoded.extra2() == 0 && "kong".equals(decoded.subKey()) && decoded.seatB() == -1,
            "sichuan bill note round trip");

        var taiwan = new TableView.BillNote("taiwan.mchjong.payment", 0, 2, 180, "taiwan", 50, 3, 2, null);
        var decodedTw = JSON.fromJson(JSON.toJson(taiwan), TableView.BillNote.class);
        require(decodedTw.amount() == 180 && decodedTw.extra1() == 50 && decodedTw.extra2() == 3 && decodedTw.extra3() == 2,
            "taiwan bill note round trip");

        var oldJson = "{\"key\":\"mcr.mchjong.penalty\",\"seatA\":0,\"seatB\":-1,\"amount\":-24,\"variantUnit\":\"mcr\"}";
        var decodedOld = JSON.fromJson(oldJson, TableView.BillNote.class);
        require("mcr.mchjong.penalty".equals(decodedOld.key()) && decodedOld.amount() == -24 && decodedOld.subKey() == null,
            "legacy 5-field bill note decodes");
    }

    @Test void chineseHandOrderPersistsPerTablePosition() {
        var pos = new net.minecraft.util.math.BlockPos(10, 64, 20);
        var inc = UUID.randomUUID();
        var order = ChineseHandOrder.of(pos);
        var hand = List.of(0, 4, 8, 12);
        if (order.autoSort()) order.toggleAutoSort(hand, 12, inc, 1);
        require(order.reorder(0, 8, true), "reorder moves tile after target");
        var reopened = ChineseHandOrder.of(new net.minecraft.util.math.BlockPos(10, 64, 20));
        require(!reopened.autoSort(), "autoSort persisted per table");
        require(reopened.apply(hand, 12, inc, 1).equals(List.of(4, 8, 0, 12)), "manual order persisted");
    }

    @Test void freePlayHandOrderPersistsAndReconciles() {
        var pos = new net.minecraft.util.math.BlockPos(30, 64, 40);
        var inc = UUID.randomUUID();
        var order = FreePlayHandOrder.of(pos);
        var profile = VariantDefinitions.freePlayProfiles().getFirst();
        var tiles = List.of(
            new FreePlayView.HandTile(10, 8, -1),
            new FreePlayView.HandTile(11, 0, -1),
            new FreePlayView.HandTile(12, 4, -1));
        var seat = new FreePlayView.Seat(3, tiles, false, List.of(), List.of(), List.of());
        var other = new FreePlayView.Seat(0, List.of(), false, List.of(), List.of(), List.of());
        var seats = new java.util.ArrayList<FreePlayView.Seat>();
        seats.add(seat);
        for (int i = 1; i < profile.seats(); i++) seats.add(other);
        int wallCount = profile.tileSets().getFirst().tiles().size();
        var wall = new java.util.ArrayList<Integer>(java.util.Collections.nCopies(wallCount, Tile.ABSENT));
        for (int i = 3; i < wallCount; i++) wall.set(i, Tile.HIDDEN);
        var fp = new FreePlayView(profile.id(), 0, profile.seats(), false, profile.dice(), profile.handSize(),
            0, 0, wall, 3, wallCount - 1, seats, -1, java.util.Collections.nCopies(profile.dice(), 1), false,
            (1 << profile.seats()) - 1, true, true, new FreePlayView.Markers(0, 0, 0),
            null, false, List.of(), 0, 0, 1L);
        var sorted = order.ordered(fp, inc);
        require(sorted.stream().map(FreePlayView.HandTile::tile).toList().equals(List.of(0, 4, 8)), "auto-sorted");
        order.toggleAutoSort(fp, inc);
        require(order.move(11, 10, true), "manual move after target");
        var reopened = FreePlayHandOrder.of(new net.minecraft.util.math.BlockPos(30, 64, 40));
        require(!reopened.autoSort(), "free play autoSort persisted");
        require(reopened.ordered(fp, inc).stream().map(FreePlayView.HandTile::index).toList()
            .equals(List.of(12, 10, 11)), "manual free play order persisted");
    }

    @Test void calculatorDraftSeparatesWinningTileFitsVariantAndSnapshots() {
        var riichi = HandCalculators.get(MahjongVariant.RIICHI).orElseThrow();
        var draft = new CalculatorDraft(riichi, RiichiPreset.TENHOU_4.config());
        // Add a sequence meld (1m2m3m), 10 concealed tiles, and a winning tile.
        draft.target = CalculatorDraft.Target.SEQUENCE;
        draft.add(draft.selection(Tile.id(0, 0, false)));
        require(draft.target == CalculatorDraft.Target.HAND && draft.melds.size() == 1, "sequence meld placed");
        int[] concealedKinds = {1, 1, 1, 2, 2, 3, 3, 4, 27, 28};
        for (int i = 0; i < concealedKinds.length; i++) {
            boolean red = i == 7;
            draft.add(draft.selection(Tile.id(concealedKinds[i], 0, red)));
        }
        require(draft.needed() == 0 && draft.hand.size() == 10 && draft.winning == null, "13 slots filled");
        int winTile = draft.selection(Tile.id(5, 0, false)).getFirst();
        draft.add(List.of(winTile));
        require(draft.hand.size() == 10 && Integer.valueOf(winTile).equals(draft.winning), "winning tile stored separately");

        // Removing a hand tile must never demote winning into hand.
        int removed = draft.hand.getFirst();
        draft.remove(removed);
        require(draft.hand.size() == 9 && Integer.valueOf(winTile).equals(draft.winning), "winning tile not demoted");

        // Restore full 13 slots, then verify adding when needed() == 0 replaces winning.
        draft.add(draft.selection(Tile.id(Tile.kind(removed), 0, false)));
        int replacement = draft.selection(Tile.id(6, 0, false)).getFirst();
        draft.add(List.of(replacement));
        require(draft.hand.size() == 10 && Integer.valueOf(replacement).equals(draft.winning), "winning tile replaced");

        // Snapshot/restore round-trip.
        var snap = draft.snapshot(null, List.of(25000L, 25000L, 25000L, 25000L));
        var restored = CalculatorDraft.fromSnapshot(snap);
        require(restored.calculator.variant() == MahjongVariant.RIICHI, "snapshot variant");
        require(restored.hand.equals(draft.hand) && java.util.Objects.equals(restored.winning, draft.winning), "snapshot tiles");

        // Discard moves discarded tile into seen and promotes winning into hand.
        int toDiscard = restored.hand.getFirst();
        require(restored.discard(toDiscard), "discard succeeds");
        require(restored.seen.contains(toDiscard) && restored.winning == null && restored.hand.contains(replacement),
            "discard moves tile to seen and winning to hand");

        // setWinningKind selects an unused copy.
        require(restored.setWinningKind(7) && restored.winning != null && Tile.kind(restored.winning) == 7,
            "setWinningKind picks unused copy");

        // Switching Riichi -> Sichuan drops sequence meld, honors, and red five while keeping fitting suited tiles.
        var sichuan = HandCalculators.get(MahjongVariant.SICHUAN).orElseThrow();
        draft.switchTo(sichuan, sichuan.presets().getFirst().rules(), true);
        require(draft.melds.isEmpty(), "Sichuan drops sequence meld");
        require(draft.hand.stream().noneMatch(t -> Tile.kind(t) >= 27 || Tile.red(t)), "Sichuan drops honors and red fives");
        require(!draft.hand.isEmpty(), "Sichuan preserves fitting suited tiles");
    }
}
