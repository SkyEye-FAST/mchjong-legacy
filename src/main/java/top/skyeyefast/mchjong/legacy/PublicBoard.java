package top.skyeyefast.mchjong.legacy;

import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.network.PacketBuffer;
import net.minecraft.util.math.Vec3d;
import top.skyeyefast.mchjong.engine.FreePlayProfile;
import top.skyeyefast.mchjong.engine.FreePlaySession;
import top.skyeyefast.mchjong.engine.FreePlayWallLayout;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.RiichiSession;
import top.skyeyefast.mchjong.engine.RiichiView;
import top.skyeyefast.mchjong.engine.SpectatorHandVisibility;
import top.skyeyefast.mchjong.engine.TableSession;
import top.skyeyefast.mchjong.engine.Tile;
import top.skyeyefast.mchjong.engine.VariantDefinitions;

/** Bounded draw instructions, not a serialized game view. Opaque IDs never reveal hidden tile faces. */
record PublicBoard(MahjongVariant variant, int dealer, int turn, int round, int honba, int deposits,
                   int depositSeats, int remaining, Center center, List<Long> scores, List<Pose> tiles,
                   int viewerSeat, boolean playing, boolean winds, int bagHeightMm, int dealWaitTicks, int dealTicks,
                   int diceCount, int dicePacked, int wallStacksPacked, int markerPacked,
                   List<String> depositSticks) {
    enum Center { NORMAL, HOLE, BAG }

    record AudioCue(String sound, String voice, int delay, String voicePreset) {
        AudioCue {
            if (delay < 0 || delay > 200) throw new IllegalArgumentException("Invalid audio delay");
            if (sound != null && sound.length() > 64) throw new IllegalArgumentException("Invalid sound cue");
            if (voice != null && voice.length() > 64) throw new IllegalArgumentException("Invalid voice cue");
            if (voicePreset == null || voicePreset.isEmpty()) voicePreset = VoicePresets.DEFAULT;
            if (voicePreset.length() > 128) throw new IllegalArgumentException("Invalid voice preset");
        }
    }

    /** Per-hand random permutation mapping visible copy IDs (0..143) to opaque non-zero IDs. */
    static final class OpaqueIds {
        private UUID incarnation;
        private int handNumber = -1;
        private int[] permutation = new int[144];

        private void ensure(UUID nextIncarnation, int nextHand) {
            if (nextIncarnation != null && nextIncarnation.equals(incarnation) && nextHand == handNumber) return;
            incarnation = nextIncarnation;
            handNumber = nextHand;
            int[] values = new int[144];
            for (int i = 0; i < 144; i++) values[i] = i + 1;
            var rng = ThreadLocalRandom.current();
            for (int i = 143; i > 0; i--) {
                int j = rng.nextInt(i + 1);
                int tmp = values[i];
                values[i] = values[j];
                values[j] = tmp;
            }
            permutation = values;
        }

        int idFor(ChineseTableScene.Piece piece, boolean glass) {
            int tile = piece.tile();
            if (tile < 0 || (piece.back() && !glass) || tile >= permutation.length) return 0;
            return permutation[tile];
        }
    }

    private static final List<String> VARIANTS = List.of("riichi", "mcr", "sichuan", "taiwan", "hong_kong", "zung_jung");
    static final int MAX_PIECES = 192;
    private static final int POSE_BYTES = 14;

    PublicBoard(MahjongVariant variant, int dealer, int turn, int round, int honba, int deposits,
                int depositSeats, int remaining, List<Long> scores, List<Pose> tiles) {
        this(variant, dealer, turn, round, honba, deposits, depositSeats, remaining, Center.NORMAL, scores, tiles,
            -1, true, variant != MahjongVariant.SICHUAN, 0, 0, 0, 0, 0, 0, 0, List.of());
    }

    PublicBoard(MahjongVariant variant, int dealer, int turn, int round, int honba, int deposits,
                int depositSeats, int remaining, Center center, List<Long> scores, List<Pose> tiles) {
        this(variant, dealer, turn, round, honba, deposits, depositSeats, remaining, center, scores, tiles,
            -1, true, variant != MahjongVariant.SICHUAN, 0, 0, 0, 0, 0, 0, 0, List.of());
    }

    PublicBoard {
        scores = List.copyOf(scores);
        tiles = List.copyOf(tiles);
        depositSticks = List.copyOf(depositSticks);
        if (center == null || !VARIANTS.contains(variant.key()) || scores.size() < 3 || scores.size() > 4
                || tiles.size() > MAX_PIECES || dealer < 0 || dealer >= scores.size()
                || turn < -1 || turn >= scores.size() || viewerSeat < -1 || viewerSeat >= scores.size()
                || remaining < 0 || remaining > MAX_PIECES
                || deposits < 0 || depositSeats >>> scores.size() != 0
                || depositSeats != 0 && Integer.bitCount(depositSeats) != deposits
                || variant != MahjongVariant.RIICHI && deposits != 0
                || bagHeightMm < 0 || bagHeightMm > 255
                || dealWaitTicks < 0 || dealWaitTicks > 65535
                || dealTicks < 0 || dealTicks > 65535
                || diceCount < 0 || diceCount > 3
                || depositSticks.size() > 4) throw new IllegalArgumentException("Invalid public board");
    }

    double bagHeight() { return bagHeightMm / 1000.0; }

    int[] diceFaces() {
        return new int[]{dicePacked & 7, (dicePacked >>> 3) & 7, (dicePacked >>> 6) & 7};
    }

    int wallStacks(int side) {
        return side < 0 || side >= 4 ? 0 : (wallStacksPacked >>> (side * 5)) & 31;
    }

    boolean hasFreePlayMarker() { return (markerPacked & 1) != 0; }
    int markerRoundWind() { return (markerPacked >>> 1) & 3; }
    int markerRepeatCount() { return (markerPacked >>> 3) & 15; }

    static PublicBoard project(TableSession room, SpectatorHandVisibility visibility, boolean console) {
        return project(room, visibility, console, new OpaqueIds());
    }

    static PublicBoard project(TableSession room, SpectatorHandVisibility visibility, boolean console, OpaqueIds ids) {
        var board = TableBoard.spectator(room, visibility, console);
        if (board == null) return null;
        if (board.state.viewerSeat() != -1) throw new IllegalStateException("Private board in spectator projection");
        return build(room, board, null, -1, ids);
    }

    static PublicBoard projectForMember(TableSession room, UUID member, boolean console, OpaqueIds ids) {
        if (room == null || room.lobby() || member == null) return null;
        var view = TableView.of(room, member, null, false);
        if (view.viewer() < 0) return null;
        var board = new TableBoard(view, null, console, null);
        return build(room, board, view, view.viewer(), ids);
    }

    private static PublicBoard build(TableSession room, TableBoard board, TableView memberView, int viewerSeat, OpaqueIds ids) {
        var state = board.state;
        int players = state.seats().size();
        boolean washizu = room instanceof RiichiSession riichi && riichi.rules().holeWall();
        var center = !washizu ? Center.NORMAL : room.manual() ? Center.BAG : Center.HOLE;
        var glassRules = washizu ? ((RiichiSession) room).rules() : null;

        int handNumber = state.round();
        boolean playing = false;
        boolean winds = state.seats().getFirst().variant() != MahjongVariant.SICHUAN;
        int bagHeightMm = 0;
        int dealWaitTicks = 0;
        int dealTicks = 0;
        int diceCount = 0;
        int dicePacked = 0;
        int wallStacksPacked = 0;
        int markerPacked = 0;
        List<String> depositSticks = List.of();

        if (room instanceof RiichiSession riichi) {
            var rv = memberView != null && memberView.riichi() != null ? memberView.riichi()
                : riichi.spectatorView(SpectatorHandVisibility.HIDDEN);
            if (rv != null) {
                handNumber = rv.handNumber();
                playing = rv.phase() == RiichiView.Phase.TURN || rv.phase() == RiichiView.Phase.REACTION;
                if (center == Center.BAG) bagHeightMm = Math.clamp((int) Math.round(RiichiTableScene.bagHeight(rv) * 1000.0), 0, 255);
                dealWaitTicks = Math.clamp(room.dealWaitTicks(), 0, 65535);
                dealTicks = Math.clamp(room.dealTicks(), 0, 65535);
                var handling = rv.handling();
                if (!washizu && handling != null && !handling.diceHeld() && rv.phase() != RiichiView.Phase.SHUFFLE
                    && rv.phase() != RiichiView.Phase.MATCH_END
                    && (rv.phase() != RiichiView.Phase.BUILD_WALL || handling.builtWalls() == (1 << players) - 1)) {
                    diceCount = handling.diceOne() == 0 ? 2 : handling.diceThree() == 0 ? 2 : 3;
                    dicePacked = packDice(handling.diceOne(), handling.diceTwo(), handling.diceThree());
                }
                if (!washizu && !rv.wall().isEmpty()) {
                    int perSide = Math.min(31, rv.wall().size() / (2 * players));
                    for (int s = 0; s < players; s++) wallStacksPacked |= (perSide & 31) << (s * 5);
                }
            }
            if (state.depositSeats() != 0) {
                var participants = room.participants();
                var sticks = new ArrayList<String>(players);
                for (int seat = 0; seat < players; seat++) {
                    String name = seat < participants.size() ? participants.get(seat).name() : "";
                    sticks.add((state.depositSeats() & (1 << seat)) != 0 ? ServerVoices.stickOf(name) : VoicePresets.DEFAULT);
                }
                depositSticks = List.copyOf(sticks);
            }
        } else if (room instanceof FreePlaySession free) {
            var freeView = free.view(null);
            var fv = freeView != null ? freeView.table() : null;
            if (fv != null) {
                var profile = VariantDefinitions.freePlayProfile(fv.profileId()).orElse(null);
                if (profile != null) winds = profile.variant() != MahjongVariant.SICHUAN
                    && !"zung_jung".equals(profile.variant().key());
                playing = true;
                dealWaitTicks = Math.clamp(room.dealWaitTicks(), 0, 65535);
                dealTicks = Math.clamp(room.dealTicks(), 0, 65535);
                int allSides = (1 << players) - 1;
                if (!fv.diceHeld() && fv.builtSides() == allSides) {
                    diceCount = Math.clamp(fv.diceCount(), 0, 3);
                    int d0 = !fv.dice().isEmpty() ? fv.dice().get(0) : 0;
                    int d1 = fv.dice().size() > 1 ? fv.dice().get(1) : 0;
                    int d2 = fv.dice().size() > 2 ? fv.dice().get(2) : 0;
                    dicePacked = packDice(d0, d1, d2);
                }
                if (!fv.wall().isEmpty()) {
                    for (int s = 0; s < players; s++) {
                        int st = Math.min(31, FreePlayWallLayout.stacks(players, fv.wall().size(), s));
                        wallStacksPacked |= (st & 31) << (s * 5);
                    }
                }
                markerPacked = 1 | ((fv.markers().roundWind() & 3) << 1) | ((Math.min(8, fv.markers().repeatCount()) & 15) << 3);
            }
        } else {
            var gv = memberView != null && memberView.scored() != null ? memberView.scored() : TableView.spectatorGame(room);
            if (gv != null) {
                handNumber = gv.handNumber();
                playing = "TURN".equals(gv.phase()) || "REACTION".equals(gv.phase());
                dealWaitTicks = Math.clamp(room.dealing() ? 1 : 0, 0, 65535);
                var handling = gv.handling();
                if (handling != null && !handling.diceHeld() && !"SHUFFLE".equals(gv.phase()) && !"MATCH_END".equals(gv.phase())
                    && (!"BUILD_WALL".equals(gv.phase()) || handling.builtWalls() == (1 << players) - 1)) {
                    int fallbackDice = VariantDefinitions.freePlayProfiles().stream()
                        .filter(p -> p.variant() == state.seats().getFirst().variant())
                        .mapToInt(FreePlayProfile::dice).findFirst().orElse(2);
                    diceCount = handling.diceOne() == 0 ? fallbackDice : handling.diceThree() == 0 ? 2 : 3;
                    dicePacked = packDice(handling.diceOne(), handling.diceTwo(), handling.diceThree());
                }
                if (!gv.wall().isEmpty()) {
                    int[] stacks = new int[players];
                    for (var slot : TableBoard.wall(gv, room.variant().key()).slots()) {
                        if (slot.seat() >= 0 && slot.seat() < players) stacks[slot.seat()] = Math.min(31, slot.stacks());
                    }
                    for (int s = 0; s < players; s++) wallStacksPacked |= (stacks[s] & 31) << (s * 5);
                }
            }
        }

        ids.ensure(room.incarnation(), handNumber);
        var poses = new ArrayList<Pose>(board.pieces.size());
        for (var piece : board.pieces) {
            boolean glass = glassRules != null && piece.tile() >= 0 && glassRules.glassTile(piece.tile());
            poses.add(Pose.of(piece, glass, ids.idFor(piece, glass)));
        }

        return new PublicBoard(state.seats().getFirst().variant(), state.dealer(), state.turn(), state.round(),
            state.honba(), state.tableDepositCount(), state.depositSeats(), state.remaining(), center,
            state.seats().stream().map(TableBoardState.Seat::points).toList(), poses,
            viewerSeat, playing, winds, bagHeightMm, dealWaitTicks, dealTicks,
            diceCount, dicePacked, wallStacksPacked, markerPacked, depositSticks);
    }

    private static int packDice(int d0, int d1, int d2) {
        return (Math.clamp(d0, 0, 6)) | (Math.clamp(d1, 0, 6) << 3) | (Math.clamp(d2, 0, 6) << 6);
    }

    /** A face is one engraving (34 ordinary, 3 red, 8 flowers), or -1 for no engraving. */
    record Pose(int face, short x, short y, short z, short angle, int tilt, boolean glass,
                int id, int area, int seat, int index) {
        Pose(int face, short x, short y, short z, short angle, int tilt) {
            this(face, x, y, z, angle, tilt, false, 0, 0, 0, 0);
        }

        Pose(int face, short x, short y, short z, short angle, int tilt, boolean glass) {
            this(face, x, y, z, angle, tilt, glass, 0, 0, 0, 0);
        }

        Pose {
            if (face < -1 || face >= 45 || tilt < -1 || tilt > 1 || (tilt > 0 && face != -1 && !glass)
                || id < 0 || id > 65535 || area < 0 || area >= ChineseTableScene.Area.values().length
                || seat < 0 || seat > 3 || index < 0 || index > 255)
                throw new IllegalArgumentException("Invalid public tile pose");
        }

        static Pose of(ChineseTableScene.Piece piece) {
            return of(piece, false, 0);
        }

        static Pose of(ChineseTableScene.Piece piece, boolean glass) {
            return of(piece, glass, 0);
        }

        static Pose of(ChineseTableScene.Piece piece, boolean glass, int opaqueId) {
            int id = piece.tile();
            int face = (piece.back() && !glass) || id < 0 ? -1 : Tile.isFlower(id) ? 37 + id - 136
                : Tile.red(id) ? 34 + Tile.kind(id) / 9 : Tile.kind(id);
            var p = piece.position();
            return new Pose(face, coordinate(p.x), coordinate(p.y), coordinate(p.z),
                (short) Math.round(piece.yaw() * 65536.0 / 360), piece.flat() ? piece.back() ? 1 : -1 : 0, glass,
                opaqueId, piece.area().ordinal(), Math.clamp(piece.seat(), 0, 3), Math.clamp(piece.index(), 0, 255));
        }

        private static short coordinate(double value) {
            if (!Double.isFinite(value) || Math.abs(value) > 7) throw new IllegalArgumentException("Invalid board coordinate");
            return (short) Math.round(value * 4096);
        }

        Vec3d position() { return new Vec3d(x / 4096.0, y / 4096.0, z / 4096.0); }
        double yaw() { return angle * Math.PI / 32768; }
        float yawDegrees() { return (float) (angle * 360.0 / 65536.0); }

        int tile() {
            if (face < 0) return Tile.HIDDEN;
            if (face < 34) return Tile.id(face, 0, false);
            if (face < 37) return Tile.id(4 + (face - 34) * 9, 0, true);
            return 136 + face - 37;
        }
    }

    void write(ByteBuf buffer) {
        var pb = new PacketBuffer(buffer);
        pb.writeByte(VARIANTS.indexOf(variant.key())).writeByte(dealer).writeByte(turn).writeInt(round)
            .writeInt(honba).writeInt(deposits).writeByte((depositSeats & 0x0f) | (center.ordinal() << 4))
            .writeByte(remaining).writeByte(scores.size());
        for (long score : scores) pb.writeLong(score);
        pb.writeByte(viewerSeat + 1);
        pb.writeByte((playing ? 1 : 0) | (winds ? 2 : 0));
        pb.writeByte(bagHeightMm);
        pb.writeShort(dealWaitTicks).writeShort(dealTicks);
        pb.writeByte(diceCount).writeShort(dicePacked);
        pb.writeInt(wallStacksPacked).writeByte(markerPacked);
        pb.writeByte(depositSticks.size());
        for (var stick : depositSticks) pb.writeString(stick);
        pb.writeByte(tiles.size());
        for (Pose p : tiles) pb.writeByte(p.face).writeShort(p.x).writeShort(p.y).writeShort(p.z)
            .writeShort(p.angle).writeByte((p.tilt + 1) | (p.glass ? 4 : 0))
            .writeShort(p.id).writeByte((p.area & 7) | ((p.seat & 3) << 3)).writeByte(p.index);
    }

    static PublicBoard read(ByteBuf buffer) {
        var pb = new PacketBuffer(buffer);
        int key = pb.readUnsignedByte();
        if (key >= VARIANTS.size()) throw new IllegalArgumentException("Unknown public board type");
        var variant = MahjongVariant.valueOf(VARIANTS.get(key).toUpperCase(Locale.ROOT));
        int dealer = pb.readByte(), turn = pb.readByte(), round = pb.readInt(), honba = pb.readInt();
        int deposits = pb.readInt();
        int packedCenter = pb.readUnsignedByte();
        int depositSeats = packedCenter & 0x0f;
        int centerOrdinal = packedCenter >>> 4;
        if (centerOrdinal >= Center.values().length) throw new IllegalArgumentException("Invalid public board center");
        var center = Center.values()[centerOrdinal];
        int remaining = pb.readUnsignedByte();
        int players = pb.readUnsignedByte();
        if (players < 3 || players > 4) throw new IllegalArgumentException("Invalid public seat count");
        var scores = new ArrayList<Long>(players);
        for (int i = 0; i < players; i++) scores.add(pb.readLong());
        int viewerSeat = pb.readUnsignedByte() - 1;
        int stateFlags = pb.readUnsignedByte();
        boolean playing = (stateFlags & 1) != 0;
        boolean winds = (stateFlags & 2) != 0;
        int bagHeightMm = pb.readUnsignedByte();
        int dealWaitTicks = pb.readUnsignedShort();
        int dealTicks = pb.readUnsignedShort();
        int diceCount = pb.readUnsignedByte();
        int dicePacked = pb.readUnsignedShort();
        int wallStacksPacked = pb.readInt();
        int markerPacked = pb.readUnsignedByte();
        int stickCount = pb.readUnsignedByte();
        if (stickCount > 4) throw new IllegalArgumentException("Invalid deposit stick count");
        var sticks = new ArrayList<String>(stickCount);
        for (int i = 0; i < stickCount; i++) sticks.add(pb.readString(128));
        int count = pb.readUnsignedByte();
        if (count > MAX_PIECES || pb.readableBytes() < count * POSE_BYTES)
            throw new IllegalArgumentException("Invalid public tile count");
        var pieces = new ArrayList<Pose>(count);
        for (int i = 0; i < count; i++) {
            int face = pb.readByte();
            short x = pb.readShort(), y = pb.readShort(), z = pb.readShort(), angle = pb.readShort();
            int flags = pb.readUnsignedByte();
            if ((flags & ~7) != 0 || (flags & 3) > 2) throw new IllegalArgumentException("Invalid public tile flags");
            int id = pb.readUnsignedShort();
            int meta = pb.readUnsignedByte();
            int index = pb.readUnsignedByte();
            pieces.add(new Pose(face, x, y, z, angle, (flags & 3) - 1, (flags & 4) != 0,
                id, meta & 7, (meta >>> 3) & 3, index));
        }
        return new PublicBoard(variant, dealer, turn, round, honba, deposits, depositSeats, remaining, center, scores, pieces,
            viewerSeat, playing, winds, bagHeightMm, dealWaitTicks, dealTicks, diceCount, dicePacked, wallStacksPacked,
            markerPacked, sticks);
    }
}
