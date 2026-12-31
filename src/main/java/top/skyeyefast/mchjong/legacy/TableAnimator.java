package top.skyeyefast.mchjong.legacy;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.util.math.Vec3d;
import top.skyeyefast.mchjong.engine.Meld;
import top.skyeyefast.mchjong.engine.RiichiAction;
import top.skyeyefast.mchjong.engine.RiichiView;
import top.skyeyefast.mchjong.engine.Tile;

/**
 * Recipient-safe, interruptible table animations covering seated 3D tiles, immersive
 * draw/discard flights, Washizu bag filling, Riichi stick slides, and callout cues.
 */
final class TableAnimator implements TableDeal {
    private static final int BAG_STAGGER = 3;
    private static final int BAG_FLIGHT = 320;
    private static final int BAG_DURATION = 136 * BAG_STAGGER + BAG_FLIGHT;
    static final long CUE_DURATION = 1100;
    static final long RIICHI_SLIDE_DURATION = 450;
    static final long DRAW_FLIGHT_DURATION = 340;
    static final long REORDER_DURATION = 160;

    record Sample(int tile, int seat, ChineseTableScene.Area area, int index,
                  Vec3d position, float yaw, float pitch, boolean flat, boolean back, TileDimensions dimensions,
                  int opaqueId) {
        Sample(int tile, int seat, ChineseTableScene.Area area, int index,
               Vec3d position, float yaw, float pitch, boolean flat, boolean back, TileDimensions dimensions) {
            this(tile, seat, area, index, position, yaw, pitch, flat, back, dimensions, 0);
        }
    }

    record Cue(int seat, String key, long started) {}

    record ImmersiveDiscard(int tile, int seat, boolean tsumogiri, boolean riichi,
                            long started, long duration, TableBoardState before) {}

    record ImmersiveDraw(int tile, long started, long duration) {}

    private record Key(ChineseTableScene.Area area, int seat, int identity) {}

    private record Motion(Sample from, Sample to, long start, long duration, double arc, long staged) {
        Sample at(long now) {
            if (duration <= 0 || now >= start + duration) return to;
            if (now <= start) {
                if (staged < 0) {
                    return moved(to, from.position(), from.yaw(), from.pitch(), from.tile(), from.back());
                }
                return moved(to, from.position().add(0, WallLift.offset(staged, now), 0),
                    from.yaw(), from.pitch(), Tile.HIDDEN, true);
            }
            double fraction = Math.clamp((now - start) / (double) duration, 0, 1);
            double progress = ImmersiveMotion.smooth(fraction);
            Vec3d position = from.position().add(to.position().subtract(from.position()).scale(progress))
                .add(0, Math.sin(Math.PI * fraction) * arc, 0);
            float yaw = from.yaw() + (float) (shortestAngle(to.yaw() - from.yaw()) * progress);
            float pitch = from.pitch() + (float) ((to.pitch() - from.pitch()) * progress);
            boolean sourceFace = fraction < 0.45 && from.tile() < 0;
            return moved(to, position, yaw, pitch,
                sourceFace ? Tile.HIDDEN : to.tile(),
                sourceFace || (fraction < 0.5 ? from.back() : to.back()));
        }
    }

    private UUID incarnation;
    private int viewer = -1;
    private String variant = "";
    private int handNumber = -1;
    private long decision = -1;
    private int previousDealWaitTicks;
    private int previousWallBreak = -1;
    private boolean washizuBag;
    private TableBoardState previousBoard;
    private String previousPhase = "";
    private int previousDepositSeats;
    private List<Sample> settled = List.of();
    private Map<Key, Motion> motions = Map.of();
    private List<Motion> bagged = List.of();
    private List<Cue> cues = List.of();
    private final long[] riichiStarted = new long[]{-10000, -10000, -10000, -10000};
    private long ending = -10000;
    private long openingUntil = -10000;
    private long liftUntil = -10000;
    private long bagFilling = -10000;
    private long dealStarted = -10000;
    private WallLift.DealSchedule dealSchedule = WallLift.dealSchedule(0);
    private ImmersiveDiscard immersiveDiscard;
    private ImmersiveDraw immersiveDraw;

    void reset() {
        incarnation = null;
        viewer = -1;
        variant = "";
        handNumber = -1;
        decision = -1;
        previousDealWaitTicks = 0;
        previousWallBreak = -1;
        previousBoard = null;
        previousPhase = "";
        previousDepositSeats = 0;
        settled = List.of();
        motions = Map.of();
        bagged = List.of();
        cues = List.of();
        Arrays.fill(riichiStarted, -10000);
        ending = openingUntil = liftUntil = bagFilling = dealStarted = -10000;
        dealSchedule = WallLift.dealSchedule(0);
        immersiveDiscard = null;
        immersiveDraw = null;
    }

    private static Sample toSample(ChineseTableScene.Piece p) {
        return new Sample(p.tile(), p.seat(), p.area(), p.index(),
            p.position(), p.yaw(), p.pitch(), p.flat(), p.back(), p.dimensions());
    }

    private static Sample moved(Sample target, Vec3d pos, float yaw, float pitch, int tile, boolean back) {
        return new Sample(tile, target.seat(), target.area(), target.index(),
            pos, yaw, pitch, target.flat(), back, target.dimensions(), target.opaqueId());
    }

    private static Key key(Sample s) {
        if (s.area() == ChineseTableScene.Area.WALL || s.area() == ChineseTableScene.Area.LOOSE) {
            return new Key(ChineseTableScene.Area.WALL, -1, s.index());
        }
        if (s.opaqueId() > 0) return new Key(null, -2, s.opaqueId());
        if (s.tile() >= 0) return new Key(null, -1, s.tile());
        return new Key(s.area(), s.seat(), s.index());
    }

    private static double shortestAngle(double degrees) {
        return degrees - Math.floor((degrees + 180) / 360) * 360;
    }

    private static String phaseOf(TableView view) {
        if (view.riichi() != null) return view.riichi().phase().name();
        if (view.scored() != null) return view.scored().phase();
        if (view.freePlay() != null) return view.freePlay().diceHeld() ? "SHUFFLE" : "PLAY";
        return "";
    }

    private static int handNumberOf(TableView view) {
        if (view.riichi() != null) return view.riichi().handNumber();
        if (view.scored() != null) return view.scored().handNumber();
        if (view.freePlay() != null) return 0;
        return -1;
    }

    private static long decisionOf(TableView view) {
        if (view.riichi() != null) return view.riichi().decision();
        if (view.scored() != null) return view.scored().decision();
        if (view.freePlay() != null) return view.freePlay().sequence();
        return -1;
    }

    void acceptPublic(PublicBoard board, boolean automatic, long now) {
        if (board == null) {
            reset();
            return;
        }
        var dimensions = TileDimensions.of(board.variant());
        var targets = new ArrayList<Sample>(board.tiles().size());
        var areas = ChineseTableScene.Area.values();
        for (var p : board.tiles()) {
            var area = areas[Math.clamp(p.area(), 0, areas.length - 1)];
            targets.add(new Sample(p.tile(), p.seat(), area, p.index(),
                p.position(), p.yawDegrees(), p.tilt() * 90f, p.tilt() != 0,
                p.tilt() > 0 || p.tile() < 0, dimensions, p.id()));
        }
        boolean same = viewer == board.viewerSeat() && variant.equals(board.variant().key()) && previousBoard != null;
        boolean opening = board.dealWaitTicks() > 0 && (!same || board.round() != handNumber || dealStarted < 0 || previousDealWaitTicks == 0);
        boolean newHand = same && board.round() != handNumber && board.honba() >= 0;
        var seats = board.scores().stream().map(pts -> new TableBoardState.Seat(pts, List.of(), Tile.ABSENT,
            List.of(), List.of(), List.of(), false, board.variant())).toList();
        var nextState = new TableBoardState(board.viewerSeat(), seats.size(), board.dealer(), board.round(),
            board.honba(), board.deposits(), board.turn(), board.remaining(), seats, null, false, false, false,
            board.depositSeats(), board.depositSeats() == 0 ? board.deposits() : 0);

        if (!same) {
            settled = targets;
            motions = Map.of();
            bagged = List.of();
            cues = List.of();
            Arrays.fill(riichiStarted, now - 10000);
            ending = openingUntil = liftUntil = bagFilling = dealStarted = now;
            dealSchedule = WallLift.dealSchedule(0);
        } else if (opening || newHand) {
            dealStarted = board.dealWaitTicks() > 0
                ? now - Math.max(0, board.dealTicks() - board.dealWaitTicks()) * 50L : now;
            dealSchedule = WallLift.dealSchedule(board.dealTicks());
            var updates = new HashMap<Key, Motion>();
            for (var target : targets) {
                Motion motion;
                if (automatic && board.center() == PublicBoard.Center.NORMAL && target.area() == ChineseTableScene.Area.WALL) {
                    Sample source = moved(target, target.position().add(0, -WallLift.DEPTH, 0),
                        target.yaw(), target.pitch(), target.tile(), target.back());
                    motion = new Motion(source, target, dealStarted + WallLift.delay(target.index()), WallLift.DURATION, 0, -1);
                } else {
                    motion = new Motion(target, target, now, 0, 0, -1);
                }
                updates.put(key(target), motion);
            }
            settled = targets;
            motions = updates;
            bagged = List.of();
            openingUntil = dealStarted + dealSchedule.durationMillis();
            liftUntil = automatic && board.center() == PublicBoard.Center.NORMAL ? WallLift.finish(dealStarted) : now;
            ending = Math.max(openingUntil, liftUntil);
        } else {
            var before = sampleInternal(now);
            var sources = new HashMap<Key, Sample>();
            for (int i = 0; i < settled.size(); i++) sources.put(key(settled.get(i)), before.get(i));
            var targetKeys = new HashSet<Key>();
            for (var t : targets) targetKeys.add(key(t));
            var drawnWalls = new ArrayList<Sample>();
            var concealedHands = new ArrayList<Sample>();
            for (var entry : sources.entrySet()) {
                if (targetKeys.contains(entry.getKey())) continue;
                Sample src = entry.getValue();
                if (src.area() == ChineseTableScene.Area.WALL) drawnWalls.add(src);
                else if (src.area() == ChineseTableScene.Area.HAND && src.tile() < 0) concealedHands.add(src);
            }
            drawnWalls.sort(Comparator.comparingInt(Sample::index));
            var updates = new HashMap<Key, Motion>();
            long finish = now;
            for (var target : targets) {
                Key k = key(target);
                Motion prior = motions.get(k);
                if (prior != null && prior.to().equals(target) && prior.start() + prior.duration() > now) {
                    updates.put(k, prior);
                    finish = Math.max(finish, prior.start() + prior.duration());
                    continue;
                }
                Sample source = sources.get(k);
                if (source == null && target.area() == ChineseTableScene.Area.HAND && !drawnWalls.isEmpty()) {
                    source = drawnWalls.removeFirst();
                }
                if (source == null && target.area() != ChineseTableScene.Area.WALL) {
                    int owner = target.seat();
                    for (int i = concealedHands.size() - 1; i >= 0; i--) {
                        if (concealedHands.get(i).seat() == owner) {
                            source = concealedHands.remove(i);
                            break;
                        }
                    }
                }
                if (source == null) source = target;
                boolean moving = source.position().squareDistanceTo(target.position()) > 0.0025;
                long duration = source.equals(target) ? 0
                    : target.area() == ChineseTableScene.Area.RIVER ? 340
                    : target.area() == ChineseTableScene.Area.MELD ? 440 : 300;
                updates.put(k, new Motion(source, target, now, duration, moving ? 0.10 : 0, -1));
                finish = Math.max(finish, now + duration);
            }
            for (int seat = 0; seat < nextState.players(); seat++) {
                int bit = 1 << seat;
                if ((nextState.depositSeats() & bit) != 0 && (previousDepositSeats & bit) == 0)
                    riichiStarted[seat] = now;
            }
            settled = targets;
            motions = updates;
            ending = Math.max(finish, openingUntil);
        }
        viewer = board.viewerSeat();
        variant = board.variant().key();
        handNumber = board.round();
        previousDealWaitTicks = board.dealWaitTicks();
        washizuBag = board.center() == PublicBoard.Center.BAG;
        previousBoard = nextState;
        previousDepositSeats = nextState.depositSeats();
    }

    void accept(TableView view, TableBoard board, boolean automatic, boolean holeWall, boolean tileBag, long now) {
        if (view == null || board == null || view.viewer() < 0) {
            reset();
            return;
        }
        var nextState = board.state;
        int nextHand = handNumberOf(view);
        long nextDecision = decisionOf(view);
        String nextPhase = phaseOf(view);
        List<Sample> targets = board.pieces.stream().map(TableAnimator::toSample).toList();
        boolean same = incarnation != null && incarnation.equals(view.incarnation())
            && viewer == view.viewer() && variant.equals(view.variant()) && previousBoard != null;
        if (same && nextHand == handNumber && nextDecision == decision && targets.size() == settled.size()) {
            // Avoid restarting motions when only UI metadata or appearance changed.
            boolean identical = true;
            for (int i = 0; i < targets.size(); i++) {
                if (!targets.get(i).equals(settled.get(i))) {
                    identical = false;
                    break;
                }
            }
            if (identical) return;
        }
        boolean opening = view.dealWaitTicks() > 0 && (!same || nextHand != handNumber || dealStarted < 0 || previousDealWaitTicks == 0);
        boolean newHand = same && nextHand != handNumber && view.freePlay() == null
            && nextState.seats().stream().allMatch(s -> s.river().isEmpty());
        if (!same || (same && nextHand != handNumber && !newHand && !opening)) {
            settled = targets;
            motions = Map.of();
            bagged = List.of();
            cues = List.of();
            Arrays.fill(riichiStarted, now - 10000);
            ending = openingUntil = liftUntil = bagFilling = dealStarted = now;
            dealSchedule = WallLift.dealSchedule(0);
            immersiveDiscard = null;
            immersiveDraw = null;
            if (opening) deal(view, nextState, targets, automatic, holeWall, now);
        } else if (newHand || opening) {
            deal(view, nextState, targets, automatic, holeWall, now);
        } else {
            transition(view, nextState, targets, holeWall, tileBag, now);
            announce(nextState, view.riichi() != null, now);
        }
        incarnation = view.incarnation();
        viewer = view.viewer();
        variant = view.variant();
        handNumber = nextHand;
        decision = nextDecision;
        previousDealWaitTicks = view.dealWaitTicks();
        previousWallBreak = view.riichi() != null ? view.riichi().wallBreak() : -1;
        washizuBag = tileBag;
        previousBoard = nextState;
        previousPhase = nextPhase;
        previousDepositSeats = nextState.depositSeats();
    }

    private void deal(TableView view, TableBoardState nextState, List<Sample> targets,
                      boolean automatic, boolean holeWall, long now) {
        int dealTicks = view.dealWaitTicks() > 0 ? view.dealTicks() : Math.max(0, view.dealTicks());
        if (view.dealWaitTicks() > 0) {
            dealStarted = now - Math.max(0, view.dealTicks() - view.dealWaitTicks()) * 50L;
        } else {
            dealStarted = now;
        }
        dealSchedule = WallLift.dealSchedule(dealTicks);
        var updates = new HashMap<Key, Motion>();
        int players = nextState.players();
        RiichiView riichi = view.riichi();
        for (var target : targets) {
            Motion motion;
            if (target.area() == ChineseTableScene.Area.HAND) {
                int offset = Math.floorMod(target.seat() - nextState.dealer(), players);
                int packets = nextState.seats().get(target.seat()).concealedHandSize() / 4;
                long start = WallLift.dealFlightStart(dealSchedule, dealStarted, packets, players, offset, target.index());
                Sample source;
                long staged;
                if (riichi != null && holeWall) {
                    var hp = RiichiTableScene.holePiece(riichi, target.seat(), -1);
                    source = moved(target, hp.position(), hp.yaw(), 90, Tile.HIDDEN, true);
                    staged = -1;
                } else if (riichi != null) {
                    int idx = target.index();
                    int slot = idx < 12 ? idx / 4 * players * 4 + offset * 4 + idx % 4
                        : idx == 12 ? 12 * players + offset : 13 * players;
                    var wp = RiichiTableScene.wallPiece(riichi, slot, true);
                    source = moved(target, wp.position(), wp.yaw(), 90, Tile.HIDDEN, true);
                    staged = dealStarted;
                } else {
                    var origin = TableGeometry.orient(0.2, TableGeometry.FELT_Y, 0.76, target.seat());
                    source = moved(target, origin, target.yaw(), 90, Tile.HIDDEN, true);
                    staged = -1;
                }
                motion = new Motion(source, target, start, WallLift.FLIGHT_DURATION, 0.16, staged);
            } else if (riichi != null && holeWall) {
                var hp = RiichiTableScene.holePiece(riichi, target.seat(), target.index());
                Sample source = moved(target, hp.position(), hp.yaw(), 90, target.tile(), target.back());
                long duration = Math.min(WallLift.FLIGHT_DURATION, dealSchedule.durationMillis());
                long start = dealStarted + Math.max(0, dealSchedule.durationMillis() - duration);
                motion = new Motion(source, target, start, duration, 0.12, -1);
            } else if (automatic && target.area() == ChineseTableScene.Area.WALL) {
                Sample source = moved(target, target.position().add(0, -WallLift.DEPTH, 0),
                    target.yaw(), target.pitch(), target.tile(), target.back());
                motion = new Motion(source, target, dealStarted + WallLift.delay(target.index()), WallLift.DURATION, 0, -1);
            } else {
                motion = new Motion(target, target, now, 0, 0, -1);
            }
            updates.put(key(target), motion);
        }
        settled = targets;
        motions = updates;
        bagged = List.of();
        cues = List.of();
        Arrays.fill(riichiStarted, now - 10000);
        openingUntil = dealStarted + dealSchedule.durationMillis();
        liftUntil = automatic && !holeWall ? WallLift.finish(dealStarted) : now;
        ending = Math.max(openingUntil, liftUntil);
        immersiveDiscard = null;
        immersiveDraw = null;
    }

    private void transition(TableView view, TableBoardState nextState, List<Sample> targets,
                            boolean holeWall, boolean tileBag, long now) {
        List<Sample> before = sampleInternal(now);
        boolean filling = tileBag && "SHUFFLE".equals(previousPhase) && !"SHUFFLE".equals(phaseOf(view));
        var toBag = new ArrayList<>(bagged.stream().filter(m -> now < m.start() + m.duration()).toList());
        if (filling) bagFilling = now;
        var sources = new HashMap<Key, Sample>();
        var wallSlots = new HashMap<Vec3d, Sample>();
        RiichiView riichi = view.riichi();
        boolean wallBreakChanged = riichi != null && previousWallBreak != -1 && previousWallBreak != riichi.wallBreak();
        for (int i = 0; i < settled.size(); i++) {
            if (filling) {
                Sample loose = before.get(i);
                toBag.add(new Motion(loose,
                    moved(loose, new Vec3d(0, TableGeometry.FELT_Y + 0.04, 0), loose.yaw(), loose.pitch(), loose.tile(), loose.back()),
                    now + (loose.index() * 53 % 136) * BAG_STAGGER, BAG_FLIGHT, 0.22, -1));
                continue;
            }
            sources.put(key(settled.get(i)), before.get(i));
            if (wallBreakChanged && settled.get(i).area() == ChineseTableScene.Area.WALL) {
                wallSlots.put(settled.get(i).position(), before.get(i));
            }
        }

        // Washizu hole-wall kan/north moves meld tiles and draws the replacement in one view.
        boolean[] replacementDraw = new boolean[nextState.players()];
        if (riichi != null && holeWall && riichi.phase() == RiichiView.Phase.TURN) {
            for (int seat = 0; seat < nextState.players(); seat++) {
                var oldSeat = previousBoard.seats().get(seat);
                var newSeat = nextState.seats().get(seat);
                if (newSeat.drawn() == Tile.ABSENT) continue;
                boolean gained = newSeat.norths().size() > oldSeat.norths().size();
                for (int i = 0; i < newSeat.melds().size() && !gained; i++) {
                    var type = newSeat.melds().get(i).type();
                    gained = (type == Meld.Type.OPEN_QUAD || type == Meld.Type.CONCEALED_QUAD || type == Meld.Type.ADDED_QUAD)
                        && (i >= oldSeat.melds().size() || type != oldSeat.melds().get(i).type());
                }
                replacementDraw[seat] = gained;
            }
        }
        java.util.function.Predicate<Sample> isReplacement = sample -> sample.area() == ChineseTableScene.Area.HAND
            && replacementDraw[sample.seat()] && sample.index() == nextState.seats().get(sample.seat()).hand().size() - 1;

        var targetKeys = new HashSet<Key>();
        for (var t : targets) if (!isReplacement.test(t)) targetKeys.add(key(t));
        var drawnWalls = new ArrayList<Sample>();
        var concealedHands = new ArrayList<Sample>();
        for (var entry : sources.entrySet()) {
            if (targetKeys.contains(entry.getKey())) continue;
            Sample src = entry.getValue();
            if (src.area() == ChineseTableScene.Area.WALL) drawnWalls.add(src);
            else if (src.area() == ChineseTableScene.Area.HAND && src.tile() < 0) concealedHands.add(src);
        }
        drawnWalls.sort(Comparator.comparingInt(Sample::index));

        var updates = new HashMap<Key, Motion>();
        long finish = now;
        int handled = 0;
        for (var target : targets) {
            Key k = key(target);
            boolean repl = isReplacement.test(target);
            Motion prior = motions.get(k);
            if (!repl && prior != null && prior.to().equals(target) && prior.start() + prior.duration() > now) {
                updates.put(k, prior);
                finish = Math.max(finish, prior.start() + prior.duration());
                continue;
            }
            Sample source = repl && riichi != null
                ? toSample(new ChineseTableScene.Piece(Tile.HIDDEN, target.seat(), ChineseTableScene.Area.WALL, target.index(),
                    RiichiTableScene.holePiece(riichi, target.seat(), target.index()).position(),
                    RiichiTableScene.holePiece(riichi, target.seat(), target.index()).yaw(), true, true, target.dimensions()))
                : sources.get(k);
            if (target.area() == ChineseTableScene.Area.WALL && !wallSlots.isEmpty()) {
                Sample physical = wallSlots.get(target.position());
                if (physical != null) {
                    source = moved(target, physical.position(), physical.yaw(), physical.pitch(), target.tile(), target.back());
                }
            }
            TableBoardState.Discard discard = null;
            if (target.area() == ChineseTableScene.Area.RIVER) {
                int seat = target.seat();
                var oldRiver = previousBoard.seats().get(seat).river();
                var newRiver = nextState.seats().get(seat).river();
                if (target.index() >= oldRiver.size() && target.index() < newRiver.size()) {
                    discard = newRiver.get(target.index());
                    if (source == null) {
                        var oldSeat = previousBoard.seats().get(seat);
                        int slot = RiichiTableScene.hiddenDiscardSlot(oldSeat.hand(), oldSeat.drawn(), discard.tsumogiri());
                        source = sources.get(new Key(ChineseTableScene.Area.HAND, seat, slot));
                    }
                }
            }
            if (source == null && target.area() == ChineseTableScene.Area.HAND && riichi != null && riichi.handling() != null
                && riichi.handling().sourceSlot() >= 0 && target.seat() == riichi.turn() && handled < riichi.handling().packetSize()) {
                source = sources.get(new Key(ChineseTableScene.Area.WALL, -1, riichi.handling().sourceSlot() + handled++));
                if (source != null) drawnWalls.remove(source);
            }
            if (source == null && target.area() == ChineseTableScene.Area.HAND && !drawnWalls.isEmpty()) {
                source = drawnWalls.removeFirst();
            }
            if (source == null && target.area() != ChineseTableScene.Area.WALL) {
                int owner = target.seat();
                for (int i = concealedHands.size() - 1; i >= 0; i--) {
                    if (concealedHands.get(i).seat() == owner) {
                        source = concealedHands.remove(i);
                        break;
                    }
                }
            }
            boolean rising = source == null && tileBag && target.area() == ChineseTableScene.Area.WALL && target.tile() < 0;
            if (rising) {
                source = moved(target, target.position().add(0, -0.1, 0), target.yaw(), target.pitch(), target.tile(), target.back());
            }
            if (source == null && riichi != null && holeWall
                && (target.area() == ChineseTableScene.Area.HAND || target.area() == ChineseTableScene.Area.WALL)) {
                var hp = RiichiTableScene.holePiece(riichi, target.seat(), target.index());
                source = moved(target, hp.position(), hp.yaw(), 90, target.tile(), target.back());
            }
            if (source == null) source = target;
            boolean moving = source.position().squareDistanceTo(target.position()) > 0.0025;
            boolean drawFromWall = target.area() == ChineseTableScene.Area.HAND && source.area() == ChineseTableScene.Area.WALL;
            long duration = source.equals(target) ? 0
                : discard != null ? (discard.tsumogiri() ? 300 : 480)
                : target.area() == ChineseTableScene.Area.MELD ? 440
                : drawFromWall ? 300
                : target.area() == ChineseTableScene.Area.HAND ? 220 : 300;
            double arc = discard != null ? (discard.tsumogiri() ? 0.045 : 0.16)
                : target.area() == ChineseTableScene.Area.HAND && !moving ? 0 : 0.10;
            long start = rising && filling ? now + BAG_DURATION - duration : now;
            Motion m = new Motion(source, target, start, duration, moving && !rising ? arc : 0, -1);
            updates.put(k, m);
            finish = Math.max(finish, start + duration);
        }
        for (var m : toBag) finish = Math.max(finish, m.start() + m.duration());

        // Track immersive discard & draw flights from real transition deltas.
        if (immersiveDiscard != null && nextState.seats().get(immersiveDiscard.seat()).river().stream()
            .noneMatch(d -> d.tile() == immersiveDiscard.tile() && !d.called())) {
            immersiveDiscard = null;
        }
        for (int seat = 0; seat < nextState.players(); seat++) {
            var oldRiver = previousBoard.seats().get(seat).river();
            var newRiver = nextState.seats().get(seat).river();
            if (newRiver.size() > oldRiver.size()) {
                var latest = newRiver.getLast();
                if (!latest.called()) {
                    long dur = ImmersiveMotion.duration(latest.tsumogiri());
                    immersiveDiscard = new ImmersiveDiscard(latest.tile(), seat, latest.tsumogiri(), latest.riichi(),
                        now, dur, previousBoard);
                    finish = Math.max(finish, now + dur);
                    break;
                }
            }
        }
        int vSeat = nextState.viewerSeat();
        if (vSeat >= 0) {
            var oldSelf = previousBoard.seats().get(vSeat);
            var newSelf = nextState.seats().get(vSeat);
            if (immersiveDraw != null && !newSelf.hand().contains(immersiveDraw.tile())) {
                immersiveDraw = null;
            }
            if (newSelf.drawn() >= 0 && newSelf.hand().size() == oldSelf.hand().size() + 1) {
                immersiveDraw = new ImmersiveDraw(newSelf.drawn(), now, DRAW_FLIGHT_DURATION);
                finish = Math.max(finish, now + DRAW_FLIGHT_DURATION);
            }
        }

        settled = targets;
        motions = updates;
        bagged = List.copyOf(toBag);
        ending = Math.max(finish, openingUntil);
        String phase = phaseOf(view);
        if ("HAND_END".equals(phase) || "MATCH_END".equals(phase)) {
            openingUntil = liftUntil = now;
        }
    }

    private void announce(TableBoardState nextState, boolean isRiichi, long now) {
        var nextCues = new ArrayList<>(cues(now));
        for (int seat = 0; seat < nextState.players(); seat++) {
            var old = previousBoard.seats().get(seat);
            var current = nextState.seats().get(seat);
            int bit = 1 << seat;
            if ((nextState.depositSeats() & bit) != 0 && (previousDepositSeats & bit) == 0) {
                riichiStarted[seat] = now;
                nextCues.add(new Cue(seat, "action.mchjong.riichi", now));
            } else if (current.river().size() > old.river().size() && current.river().getLast().riichi()) {
                nextCues.add(new Cue(seat, "action.mchjong.riichi", now));
            }
            for (int i = 0; i < current.melds().size(); i++) {
                var meld = current.melds().get(i);
                if (i >= old.melds().size() || meld.type() != old.melds().get(i).type()) {
                    String key = isRiichi
                        ? new RiichiAction(RiichiAction.Type.fromMeld(meld.type())).translationKey()
                        : meldCueKey(meld.type());
                    nextCues.add(new Cue(seat, key, now));
                }
            }
            if (current.norths().size() > old.norths().size()) {
                nextCues.add(new Cue(seat, isRiichi ? "action.mchjong.nuki" : "free_play.mchjong.action.flower", now));
            }
        }
        cues = List.copyOf(nextCues);
    }

    private static String meldCueKey(Meld.Type type) {
        return switch (type) {
            case SEQUENCE -> "action.mchjong.chi";
            case TRIPLET -> "action.mchjong.pon";
            case OPEN_QUAD -> "action.mchjong.open_kan";
            case CONCEALED_QUAD -> "action.mchjong.concealed_kan";
            case ADDED_QUAD -> "action.mchjong.added_kan";
        };
    }

    void notifyReorder(TableBoard board, long now) {
        if (board == null) return;
        List<Sample> before = sampleInternal(now);
        var sources = new HashMap<Key, Sample>();
        for (int i = 0; i < settled.size(); i++) sources.put(key(settled.get(i)), before.get(i));
        List<Sample> targets = board.pieces.stream().map(TableAnimator::toSample).toList();
        var updates = new HashMap<Key, Motion>();
        long finish = ending;
        for (var target : targets) {
            Key k = key(target);
            Sample src = sources.get(k);
            if (src == null || src.equals(target)) {
                Motion prior = motions.get(k);
                if (prior != null && prior.to().equals(target) && prior.start() + prior.duration() > now) {
                    updates.put(k, prior);
                } else {
                    updates.put(k, new Motion(target, target, now, 0, 0, -1));
                }
            } else {
                updates.put(k, new Motion(src, target, now, REORDER_DURATION, 0, -1));
                finish = Math.max(finish, now + REORDER_DURATION);
            }
        }
        settled = targets;
        motions = updates;
        ending = finish;
    }

    private List<Sample> sampleInternal(long now) {
        if (now >= ending && bagged.isEmpty()) return settled;
        var out = new ArrayList<Sample>(settled.size() + bagged.size());
        for (var target : settled) {
            Motion m = motions.get(key(target));
            out.add(m == null ? target : m.at(now));
        }
        for (var m : bagged) if (now < m.start() + m.duration()) out.add(m.at(now));
        return out;
    }

    List<Sample> sample(long now, boolean animated) {
        return animated ? sampleInternal(now) : settled;
    }

    boolean moving(long now, boolean animated) {
        if (!animated) return false;
        if (now < ending || now < openingUntil || now < liftUntil) return true;
        if (washizuBag && now < bagFilling + BAG_DURATION) return true;
        for (long started : riichiStarted) if (now < started + RIICHI_SLIDE_DURATION) return true;
        if (activeDiscard(now, true) != null || activeDraw(now, true) != null) return true;
        return !cues(now).isEmpty();
    }

    @Override public boolean dealing(long now) { return now < openingUntil; }

    boolean lifting(long now) { return now < liftUntil; }

    @Override public double dealProgress(int seat, int index, long now) {
        if (!dealing(now)) return 1;
        if (previousBoard == null) return 1;
        int players = previousBoard.players();
        int offset = Math.floorMod(seat - previousBoard.dealer(), players);
        int packets = previousBoard.seats().get(seat).concealedHandSize() / 4;
        long start = WallLift.dealFlightStart(dealSchedule, dealStarted, packets, players, offset, index);
        return Math.clamp((now - start) / (double) WallLift.FLIGHT_DURATION, 0, 1);
    }

    double bagHeight(double targetHeight, long now, boolean animated) {
        if (!animated || !washizuBag) return targetHeight;
        double filled = Math.clamp((now - bagFilling) / (double) BAG_DURATION, 0, 1);
        return RiichiTableScene.BAG_EMPTY_HEIGHT + (targetHeight - RiichiTableScene.BAG_EMPTY_HEIGHT) * filled;
    }

    double riichiProgress(int seat, long now, boolean animated) {
        if (!animated || seat < 0 || seat >= riichiStarted.length) return 1;
        return ImmersiveMotion.smooth(Math.clamp((now - riichiStarted[seat]) / (double) RIICHI_SLIDE_DURATION, 0, 1));
    }

    List<Cue> cues(long now) {
        return cues.stream().filter(c -> now >= c.started() && now - c.started() < CUE_DURATION).toList();
    }

    ImmersiveDiscard activeDiscard(long now, boolean animated) {
        if (!animated || immersiveDiscard == null) return null;
        return now < immersiveDiscard.started() + immersiveDiscard.duration() ? immersiveDiscard : null;
    }

    ImmersiveDraw activeDraw(long now, boolean animated) {
        if (!animated || immersiveDraw == null) return null;
        return now < immersiveDraw.started() + immersiveDraw.duration() ? immersiveDraw : null;
    }
}
