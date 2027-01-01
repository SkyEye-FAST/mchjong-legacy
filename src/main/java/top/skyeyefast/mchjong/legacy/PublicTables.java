package top.skyeyefast.mchjong.legacy;

import io.netty.buffer.ByteBuf;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.WorldServer;
import net.minecraftforge.fml.common.network.simpleimpl.IMessage;
import net.minecraftforge.fml.common.network.simpleimpl.MessageContext;
import net.minecraftforge.fml.common.network.simpleimpl.SimpleNetworkWrapper;
import net.minecraftforge.fml.relauncher.Side;
import org.apache.logging.log4j.LogManager;
import top.skyeyefast.mchjong.engine.RiichiSession;
import top.skyeyefast.mchjong.engine.SpectatorHandVisibility;
import top.skyeyefast.mchjong.engine.TableSession;

/**
 * Shows a loaded table to everyone near it. A seated member receives the view of that seat, everybody else the
 * spectators' view; the client draws and plays both exactly as it does behind an open table screen.
 */
final class PublicTables {
    static final int RANGE = 32;
    static final int RENEW_TICKS = 40;
    private static SimpleNetworkWrapper channel;
    // Not a session identifier. Replacing the block or reloading a chunk invalidates earlier packets.
    long instance = ThreadLocalRandom.current().nextLong();
    /** What each nearby player was last sent: their own seat's view, or one of the spectators' views. */
    private final Map<Integer, Object> sent = new HashMap<>();
    private final Map<SpectatorHandVisibility, byte[]> frames = new EnumMap<>(SpectatorHandVisibility.class);
    private UUID incarnation;
    private long revision = -1, refresh;
    private boolean failed;

    static void register(SimpleNetworkWrapper network, int id) {
        channel = network;
        network.registerMessage((Update packet, MessageContext context) -> {
            ClientTable.receive(packet, context);
            return null;
        }, Update.class, id, Side.CLIENT);
    }

    static SpectatorHandVisibility visibility(TableSession room, UUID viewer, SpectatorHandVisibility world) {
        // Even with unrestricted spectators, a participant may not bypass the normal player-hand policy.
        return room instanceof RiichiSession && room.seatOf(viewer) < 0 && world != null
            ? world : SpectatorHandVisibility.HIDDEN;
    }

    void sync(TableEntity table) {
        var room = table.session();
        if (room == null) {
            clear(table);
            return;
        }
        var world = (WorldServer) table.getWorld();
        var pos = table.getPos();
        long tick = world.getTotalWorldTime();
        boolean changed = !room.incarnation().equals(incarnation) || room.revision() != revision;
        if (!changed && Math.floorMod(tick + pos.hashCode(), 5) != 0) return;
        if (changed) {
            incarnation = room.incarnation();
            revision = room.revision();
            frames.clear();
        }
        boolean renew = tick >= refresh;
        if (renew) refresh = tick + RENEW_TICKS;
        var policy = LegacyWorldSettings.of(world.getMinecraftServer()).policy().spectatorHandVisibility();
        sent.keySet().removeIf(id -> !(world.getEntityByID(id) instanceof EntityPlayerMP player)
            || !watching(player, world, pos));
        for (var viewer : world.playerEntities) {
            if (!(viewer instanceof EntityPlayerMP player) || !watching(player, world, pos)) continue;
            int id = player.getEntityId();
            // An open table screen receives the same view with everything the screen needs.
            if (player.openContainer instanceof TableContainer open && open.belongsTo(table) && !open.readOnly()) {
                sent.remove(id);
                continue;
            }
            UUID member = room.seatOf(player.getUniqueID()) >= 0 && TableSeats.isSeated(player, table)
                ? player.getUniqueID() : null;
            var mode = visibility(room, player.getUniqueID(), policy);
            Object audience = member == null ? mode : member;
            if (!changed && audience.equals(sent.get(id))) {
                if (renew) send(table, player, Update.KEEP, null);
                continue;
            }
            byte[] view = member != null ? project(table, room, member, mode)
                : frames.computeIfAbsent(mode, visible -> project(table, room, null, visible));
            if (view != null) {
                sent.put(id, audience);
                send(table, player, Update.VIEW, view);
            } else if (sent.remove(id) != null) {
                send(table, player, Update.CLEAR, null);
            }
        }
    }

    /** Null when the view cannot be shown: that must neither halt the game nor fall back to a private view. */
    private byte[] project(TableEntity table, TableSession room, UUID member, SpectatorHandVisibility mode) {
        try {
            byte[] view = TableNetwork.Snapshot.encode(TableView.world(room, member, mode));
            failed = false;
            return view;
        } catch (RuntimeException failure) {
            if (!failed) LogManager.getLogger(MchjongLegacy.ID).warn("Cannot show the table at {}", table.getPos(), failure);
            failed = true;
            return null;
        }
    }

    private static boolean watching(EntityPlayerMP player, WorldServer world, BlockPos pos) {
        return player.world == world && player.connection != null && player.getDistanceSqToCenter(pos) <= RANGE * RANGE
            && world.getPlayerChunkMap().isPlayerWatchingChunk(player, pos.getX() >> 4, pos.getZ() >> 4);
    }

    void clear(TableEntity table) {
        if (incarnation == null && sent.isEmpty()) return;
        var world = (WorldServer) table.getWorld();
        for (int id : sent.keySet()) {
            if (world.getEntityByID(id) instanceof EntityPlayerMP player && watching(player, world, table.getPos()))
                send(table, player, Update.CLEAR, null);
        }
        incarnation = null;
        revision = -1;
        sent.clear();
        frames.clear();
    }

    private void send(TableEntity table, EntityPlayerMP player, int kind, byte[] view) {
        var packet = new Update();
        packet.dimension = table.getWorld().provider.getDimension();
        packet.pos = table.getPos();
        packet.instance = instance;
        packet.kind = kind;
        packet.data = view;
        channel.sendTo(packet, player);
    }

    public static final class Update implements IMessage {
        /** The table holds no game, its last view still applies, or a new view follows. */
        static final int CLEAR = 0, KEEP = 1, VIEW = 2;
        int dimension, kind;
        BlockPos pos;
        long instance;
        byte[] data;
        TableView view;

        @Override public void toBytes(ByteBuf buffer) {
            buffer.writeInt(dimension).writeLong(pos.toLong()).writeLong(instance).writeByte(kind);
            if (kind == VIEW) TableNetwork.Snapshot.write(buffer, data);
        }

        @Override public void fromBytes(ByteBuf buffer) {
            dimension = buffer.readInt();
            pos = BlockPos.fromLong(buffer.readLong());
            instance = buffer.readLong();
            kind = buffer.readUnsignedByte();
            if (kind > VIEW) throw new IllegalArgumentException("Unknown table update");
            if (kind == VIEW) view = TableNetwork.Snapshot.read(buffer);
            else if (buffer.isReadable()) throw new IllegalArgumentException("Trailing table update");
        }
    }
}
