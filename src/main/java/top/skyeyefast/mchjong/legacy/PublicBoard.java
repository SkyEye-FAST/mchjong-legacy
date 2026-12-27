package top.skyeyefast.mchjong.legacy;

import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.util.math.Vec3d;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.SpectatorHandVisibility;
import top.skyeyefast.mchjong.engine.TableSession;
import top.skyeyefast.mchjong.engine.Tile;

/** Bounded draw instructions, not a serialized game view. No players, actions, tile copy IDs or item stacks. */
record PublicBoard(MahjongVariant variant, int dealer, int turn, int round, int honba, int deposits,
                   int depositSeats, int remaining, Center center, List<Long> scores, List<Pose> tiles) {
    enum Center { NORMAL, HOLE, BAG }
    private static final List<String> VARIANTS = List.of("riichi", "mcr", "sichuan", "taiwan", "hong_kong", "zung_jung");
    static final int MAX_PIECES = 192;
    private static final int POSE_BYTES = 10;

    PublicBoard(MahjongVariant variant, int dealer, int turn, int round, int honba, int deposits,
                int depositSeats, int remaining, List<Long> scores, List<Pose> tiles) {
        this(variant, dealer, turn, round, honba, deposits, depositSeats, remaining, Center.NORMAL, scores, tiles);
    }

    PublicBoard {
        scores = List.copyOf(scores);
        tiles = List.copyOf(tiles);
        if (center == null || !VARIANTS.contains(variant.key()) || scores.size() < 3 || scores.size() > 4
                || tiles.size() > MAX_PIECES || dealer < 0 || dealer >= scores.size()
                || turn < -1 || turn >= scores.size() || remaining < 0 || remaining > MAX_PIECES
                || deposits < 0 || depositSeats >>> scores.size() != 0
                || depositSeats != 0 && Integer.bitCount(depositSeats) != deposits
                || variant != MahjongVariant.RIICHI && deposits != 0) throw new IllegalArgumentException("Invalid public board");
    }

    static PublicBoard project(TableSession room, SpectatorHandVisibility visibility, boolean console) {
        var board = TableBoard.spectator(room, visibility, console);
        if (board == null) return null;
        var state = board.state;
        if (state.viewerSeat() != -1) throw new IllegalStateException("Private board in spectator projection");
        boolean washizu = room instanceof top.skyeyefast.mchjong.engine.RiichiSession riichi
            && riichi.rules().holeWall();
        var center = !washizu ? Center.NORMAL : room.manual() ? Center.BAG : Center.HOLE;
        var glassRules = room instanceof top.skyeyefast.mchjong.engine.RiichiSession riichi
            && riichi.rules().holeWall() ? riichi.rules() : null;
        return new PublicBoard(state.seats().getFirst().variant(), state.dealer(), state.turn(), state.round(),
            state.honba(), state.tableDepositCount(), state.depositSeats(), state.remaining(), center,
            state.seats().stream().map(TableBoardState.Seat::points).toList(),
            board.pieces.stream().map(piece -> Pose.of(piece,
                glassRules != null && piece.tile() >= 0 && glassRules.glassTile(piece.tile()))).toList());
    }

    /** A face is one engraving (34 ordinary, 3 red, 8 flowers), or -1 for no engraving. */
    record Pose(int face, short x, short y, short z, short angle, int tilt, boolean glass) {
        Pose(int face, short x, short y, short z, short angle, int tilt) {
            this(face, x, y, z, angle, tilt, false);
        }

        Pose {
            if (face < -1 || face >= 45 || tilt < -1 || tilt > 1 || (tilt > 0 && face != -1 && !glass))
                throw new IllegalArgumentException("Invalid public tile pose");
        }

        static Pose of(ChineseTableScene.Piece piece) {
            return of(piece, false);
        }

        static Pose of(ChineseTableScene.Piece piece, boolean glass) {
            int id = piece.tile();
            int face = (piece.back() && !glass) || id < 0 ? -1 : Tile.isFlower(id) ? 37 + id - 136
                : Tile.red(id) ? 34 + Tile.kind(id) / 9 : Tile.kind(id);
            var p = piece.position();
            return new Pose(face, coordinate(p.x), coordinate(p.y), coordinate(p.z),
                (short) Math.round(piece.yaw() * 65536.0 / 360), piece.flat() ? piece.back() ? 1 : -1 : 0, glass);
        }

        private static short coordinate(double value) {
            if (!Double.isFinite(value) || Math.abs(value) > 7) throw new IllegalArgumentException("Invalid board coordinate");
            return (short) Math.round(value * 4096);
        }

        Vec3d position() { return new Vec3d(x / 4096.0, y / 4096.0, z / 4096.0); }
        double yaw() { return angle * Math.PI / 32768; }

        int tile() {
            if (face < 0) return Tile.HIDDEN;
            if (face < 34) return Tile.id(face, 0, false);
            if (face < 37) return Tile.id(4 + (face - 34) * 9, 0, true);
            return 136 + face - 37;
        }
    }

    void write(ByteBuf buffer) {
        buffer.writeByte(VARIANTS.indexOf(variant.key())).writeByte(dealer).writeByte(turn).writeInt(round)
            .writeInt(honba).writeInt(deposits).writeByte((depositSeats & 0x0f) | (center.ordinal() << 4))
            .writeByte(remaining).writeByte(scores.size());
        for (long score : scores) buffer.writeLong(score);
        buffer.writeByte(tiles.size());
        for (Pose p : tiles) buffer.writeByte(p.face).writeShort(p.x).writeShort(p.y).writeShort(p.z)
            .writeShort(p.angle).writeByte((p.tilt + 1) | (p.glass ? 4 : 0));
    }

    static PublicBoard read(ByteBuf buffer) {
        int key = buffer.readUnsignedByte();
        if (key >= VARIANTS.size()) throw new IllegalArgumentException("Unknown public board type");
        var variant = MahjongVariant.valueOf(VARIANTS.get(key).toUpperCase(Locale.ROOT));
        int dealer = buffer.readByte(), turn = buffer.readByte(), round = buffer.readInt(), honba = buffer.readInt();
        int deposits = buffer.readInt();
        int packedCenter = buffer.readUnsignedByte();
        int depositSeats = packedCenter & 0x0f;
        int centerOrdinal = packedCenter >>> 4;
        if (centerOrdinal >= Center.values().length) throw new IllegalArgumentException("Invalid public board center");
        var center = Center.values()[centerOrdinal];
        int remaining = buffer.readUnsignedByte();
        int players = buffer.readUnsignedByte();
        if (players < 3 || players > 4) throw new IllegalArgumentException("Invalid public seat count");
        var scores = new ArrayList<Long>(players);
        for (int i = 0; i < players; i++) scores.add(buffer.readLong());
        int count = buffer.readUnsignedByte();
        if (count > MAX_PIECES || buffer.readableBytes() != count * POSE_BYTES)
            throw new IllegalArgumentException("Invalid public tile count");
        var pieces = new ArrayList<Pose>(count);
        for (int i = 0; i < count; i++) {
            int face = buffer.readByte();
            short x = buffer.readShort(), y = buffer.readShort(), z = buffer.readShort(), angle = buffer.readShort();
            int flags = buffer.readUnsignedByte();
            if ((flags & ~7) != 0 || (flags & 3) > 2) throw new IllegalArgumentException("Invalid public tile flags");
            pieces.add(new Pose(face, x, y, z, angle, (flags & 3) - 1, (flags & 4) != 0));
        }
        return new PublicBoard(variant, dealer, turn, round, honba, deposits, depositSeats, remaining, center, scores, pieces);
    }
}
