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

/** One publisher per loaded tile. Only nearby chunk watchers receive the small, public world scene. */
final class PublicTables {
    static final int RANGE = 32;
    private static SimpleNetworkWrapper channel;
    // Not a session identifier. Replacing the block or reloading a chunk invalidates earlier packets.
    long instance = ThreadLocalRandom.current().nextLong();
    private final Map<Integer, PublicBoard> sent = new HashMap<>();
    private final Map<SpectatorHandVisibility, PublicBoard> frames = new EnumMap<>(SpectatorHandVisibility.class);
    private UUID incarnation;
    private long revision, refresh;
    private boolean console, failed;

    static void register(SimpleNetworkWrapper network, int id) {
        channel = network;
        network.registerMessage((Update packet, MessageContext context) -> {
            PublicTableRenderer.receive(packet, context);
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
        if (room == null || room.lobby()) {
            clear(table);
            return;
        }
        var world = (WorldServer) table.getWorld();
        var pos = table.getPos();
        long tick = world.getTotalWorldTime();
        if (Math.floorMod(tick + pos.hashCode(), 5) != 0) return;
        boolean scorer = table.getBlockType() == MchjongLegacy.AUTOMATIC || table.appearance().scorer();
        if (!room.incarnation().equals(incarnation) || room.revision() != revision || console != scorer) {
            incarnation = room.incarnation();
            revision = room.revision();
            console = scorer;
            frames.clear();
        }
        boolean renew = tick >= refresh;
        if (renew) refresh = tick + 40;
        var policy = LegacyWorldSettings.of(world.getMinecraftServer()).policy().spectatorHandVisibility();
        sent.keySet().removeIf(id -> !(world.getEntityByID(id) instanceof EntityPlayerMP player)
            || !watching(player, world, pos));
        for (var viewer : world.playerEntities) {
            if (!(viewer instanceof EntityPlayerMP player) || !watching(player, world, pos)) continue;
            var mode = visibility(room, player.getUniqueID(), policy);
            if (!frames.containsKey(mode)) {
                try {
                    frames.put(mode, PublicBoard.project(room, mode, console));
                    failed = false;
                } catch (RuntimeException failure) {
                    // A malformed or unsupported presentation cannot halt gameplay or fall back to a private view.
                    if (!failed) LogManager.getLogger(MchjongLegacy.ID).warn("Cannot project public table at {}", pos, failure);
                    failed = true;
                    frames.put(mode, null);
                }
            }
            var board = frames.get(mode);
            int id = player.getEntityId();
            if (board == null) {
                if (sent.remove(id) != null) send(table, player, null);
            } else {
                var previous = sent.put(id, board);
                if (renew || !board.equals(previous)) send(table, player, board);
            }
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
                send(table, player, null);
        }
        incarnation = null;
        sent.clear();
        frames.clear();
    }

    private void send(TableEntity table, EntityPlayerMP player, PublicBoard board) {
        var packet = new Update();
        packet.dimension = table.getWorld().provider.getDimension();
        packet.pos = table.getPos();
        packet.instance = instance;
        packet.board = board;
        channel.sendTo(packet, player);
    }

    public static final class Update implements IMessage {
        int dimension;
        BlockPos pos;
        long instance;
        PublicBoard board;

        @Override public void fromBytes(ByteBuf buffer) {
            dimension = buffer.readInt();
            pos = BlockPos.fromLong(buffer.readLong());
            instance = buffer.readLong();
            board = buffer.readBoolean() ? PublicBoard.read(buffer) : null;
            if (buffer.isReadable()) throw new IllegalArgumentException("Trailing public board data");
        }

        @Override public void toBytes(ByteBuf buffer) {
            buffer.writeInt(dimension).writeLong(pos.toLong()).writeLong(instance).writeBoolean(board != null);
            if (board != null) board.write(buffer);
        }
    }
}
