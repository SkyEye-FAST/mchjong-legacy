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
                   int depositSeats, int remaining, List<Long> scores, List<Pose> tiles) {
    private static final List<String> VARIANTS = List.of("riichi", "mcr", "sichuan", "taiwan", "hong_kong", "zung_jung");
    static final int MAX_PIECES = 192;
    private static final int POSE_BYTES = 10;

    PublicBoard {
        scores = List.copyOf(scores);
        tiles = List.copyOf(tiles);
        if (!VARIANTS.contains(variant.key()) || scores.size() < 3 || scores.size() > 4 || tiles.size() > MAX_PIECES
                || dealer < 0 || dealer >= scores.size() || turn < -1 || turn >= scores.size()
                || remaining < 0 || remaining > MAX_PIECES || deposits < 0 || depositSeats >>> scores.size() != 0
                || depositSeats != 0 && Integer.bitCount(depositSeats) != deposits
                || variant != MahjongVariant.RIICHI && deposits != 0) throw new IllegalArgumentException("Invalid public board");
    }

    static PublicBoard project(TableSession room, SpectatorHandVisibility visibility, boolean console) {
        var board = TableBoard.spectator(room, visibility, console);
        if (board == null) return null;
        var state = board.state;
        if (state.viewerSeat() != -1) throw new IllegalStateException("Private board in spectator projection");
        return new PublicBoard(state.seats().getFirst().variant(), state.dealer(), state.turn(), state.round(),
            state.honba(), state.tableDepositCount(), state.depositSeats(), state.remaining(),
            state.seats().stream().map(TableBoardState.Seat::points).toList(),
            board.pieces.stream().map(Pose::of).toList());
    }

    /** A face is one engraving (34 ordinary, 3 red, 8 flowers), or -1 for no engraving. */
    record Pose(int face, short x, short y, short z, short angle, int tilt) {
        Pose {
            if (face < -1 || face >= 45 || tilt < -1 || tilt > 1 || tilt > 0 && face != -1)
                throw new IllegalArgumentException("Invalid public tile pose");
        }

        static Pose of(ChineseTableScene.Piece piece) {
            int id = piece.tile();
            int face = piece.back() || id < 0 ? -1 : Tile.isFlower(id) ? 37 + id - 136
                : Tile.red(id) ? 34 + Tile.kind(id) / 9 : Tile.kind(id);
            var p = piece.position();
            return new Pose(face, coordinate(p.x), coordinate(p.y), coordinate(p.z),
                (short) Math.round(piece.yaw() * 65536.0 / 360), piece.flat() ? piece.back() ? 1 : -1 : 0);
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
            .writeInt(honba).writeInt(deposits).writeByte(depositSeats).writeByte(remaining).writeByte(scores.size());
        for (long score : scores) buffer.writeLong(score);
        buffer.writeByte(tiles.size());
        for (Pose p : tiles) buffer.writeByte(p.face).writeShort(p.x).writeShort(p.y).writeShort(p.z)
            .writeShort(p.angle).writeByte(p.tilt);
    }

    static PublicBoard read(ByteBuf buffer) {
        int key = buffer.readUnsignedByte();
        if (key >= VARIANTS.size()) throw new IllegalArgumentException("Unknown public board type");
        var variant = MahjongVariant.valueOf(VARIANTS.get(key).toUpperCase(Locale.ROOT));
        int dealer = buffer.readByte(), turn = buffer.readByte(), round = buffer.readInt(), honba = buffer.readInt();
        int deposits = buffer.readInt(), depositSeats = buffer.readUnsignedByte(), remaining = buffer.readUnsignedByte();
        int players = buffer.readUnsignedByte();
        if (players < 3 || players > 4) throw new IllegalArgumentException("Invalid public seat count");
        var scores = new ArrayList<Long>(players);
        for (int i = 0; i < players; i++) scores.add(buffer.readLong());
        int count = buffer.readUnsignedByte();
        if (count > MAX_PIECES || buffer.readableBytes() != count * POSE_BYTES)
            throw new IllegalArgumentException("Invalid public tile count");
        var pieces = new ArrayList<Pose>(count);
        for (int i = 0; i < count; i++) pieces.add(new Pose(buffer.readByte(), buffer.readShort(), buffer.readShort(),
            buffer.readShort(), buffer.readShort(), buffer.readByte()));
        return new PublicBoard(variant, dealer, turn, round, honba, deposits, depositSeats, remaining, scores, pieces);
    }
}
