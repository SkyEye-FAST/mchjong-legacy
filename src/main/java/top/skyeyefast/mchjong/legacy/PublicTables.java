package top.skyeyefast.mchjong.legacy;

import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.network.PacketBuffer;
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

/** One publisher per loaded tile. Nearby watchers receive opaque, public updates and positioned audio cues. */
final class PublicTables {
    static final int RANGE = 32;
    private static final int MAX_CUES = 16;
    private static SimpleNetworkWrapper channel;
    // Not a session identifier. Replacing the block or reloading a chunk invalidates earlier packets.
    long instance = ThreadLocalRandom.current().nextLong();
    private final Map<Integer, PublicBoard> sent = new HashMap<>();
    private final Map<SpectatorHandVisibility, PublicBoard> frames = new EnumMap<>(SpectatorHandVisibility.class);
    private final PublicBoard.OpaqueIds opaqueIds = new PublicBoard.OpaqueIds();
    private TableView previousAudioView;
    private List<PublicBoard.AudioCue> pendingCues = List.of();
    private long audioSequence;
    private UUID incarnation;
    private long revision = -1, refresh;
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
        boolean scorer = table.getBlockType() == MchjongLegacy.AUTOMATIC || table.appearance().scorer();
        boolean changed = !room.incarnation().equals(incarnation) || room.revision() != revision || console != scorer;
        if (!changed && Math.floorMod(tick + pos.hashCode(), 5) != 0) return;
        if (changed) {
            boolean newSession = !room.incarnation().equals(incarnation);
            incarnation = room.incarnation();
            revision = room.revision();
            console = scorer;
            frames.clear();
            computeAudioCues(room, newSession);
        } else {
            pendingCues = List.of();
        }
        boolean renew = tick >= refresh;
        if (renew) refresh = tick + 40;
        var policy = LegacyWorldSettings.of(world.getMinecraftServer()).policy().spectatorHandVisibility();
        sent.keySet().removeIf(id -> !(world.getEntityByID(id) instanceof EntityPlayerMP player)
            || !watching(player, world, pos));
        for (var viewer : world.playerEntities) {
            if (!(viewer instanceof EntityPlayerMP player) || !watching(player, world, pos)) continue;
            PublicBoard board;
            boolean seatedMember = room.seatOf(player.getUniqueID()) >= 0 && TableSeats.isSeated(player, table);
            if (seatedMember) {
                try {
                    board = PublicBoard.projectForMember(room, player.getUniqueID(), console, opaqueIds);
                    failed = false;
                } catch (RuntimeException failure) {
                    if (!failed) LogManager.getLogger(MchjongLegacy.ID).warn("Cannot project seated table at {}", pos, failure);
                    failed = true;
                    board = null;
                }
            } else {
                var mode = visibility(room, player.getUniqueID(), policy);
                if (!frames.containsKey(mode)) {
                    try {
                        frames.put(mode, PublicBoard.project(room, mode, console, opaqueIds));
                        failed = false;
                    } catch (RuntimeException failure) {
                        // A malformed or unsupported presentation cannot halt gameplay or fall back to a private view.
                        if (!failed) LogManager.getLogger(MchjongLegacy.ID).warn("Cannot project public table at {}", pos, failure);
                        failed = true;
                        frames.put(mode, null);
                    }
                }
                board = frames.get(mode);
            }
            int id = player.getEntityId();
            if (board == null) {
                if (sent.remove(id) != null) send(table, player, null, List.of());
            } else {
                var previous = sent.put(id, board);
                if (renew || changed || !board.equals(previous)) {
                    send(table, player, board, changed ? pendingCues : List.of());
                }
            }
        }
        pendingCues = List.of();
    }

    private void computeAudioCues(TableSession room, boolean newSession) {
        try {
            TableView next = TableView.of(room, null, null, false);
            if (!newSession && previousAudioView != null) {
                var raw = TableAudioEvents.between(previousAudioView, next);
                if (!raw.isEmpty()) {
                    var cues = new ArrayList<PublicBoard.AudioCue>(Math.min(MAX_CUES, raw.size()));
                    for (int i = 0; i < raw.size() && cues.size() < MAX_CUES; i++) {
                        var cue = raw.get(i);
                        String preset = VoicePresets.DEFAULT;
                        if (cue.voice() != null && cue.seat() >= 0 && cue.seat() < next.members().size()) {
                            preset = ServerVoices.voiceOf(next.members().get(cue.seat()).name());
                        }
                        cues.add(new PublicBoard.AudioCue(cue.sound(), cue.voice(), Math.clamp(cue.delay(), 0, 200), preset));
                    }
                    pendingCues = List.copyOf(cues);
                    audioSequence++;
                }
            }
            previousAudioView = next;
        } catch (RuntimeException failure) {
            pendingCues = List.of();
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
                send(table, player, null, List.of());
        }
        incarnation = null;
        revision = -1;
        previousAudioView = null;
        pendingCues = List.of();
        sent.clear();
        frames.clear();
    }

    private void send(TableEntity table, EntityPlayerMP player, PublicBoard board, List<PublicBoard.AudioCue> cues) {
        var packet = new Update();
        packet.dimension = table.getWorld().provider.getDimension();
        packet.pos = table.getPos();
        packet.instance = instance;
        packet.board = board;
        packet.audioSequence = cues.isEmpty() ? 0 : audioSequence;
        packet.cues = cues;
        channel.sendTo(packet, player);
    }

    public static final class Update implements IMessage {
        int dimension;
        BlockPos pos;
        long instance;
        PublicBoard board;
        long audioSequence;
        List<PublicBoard.AudioCue> cues = List.of();

        @Override public void fromBytes(ByteBuf buffer) {
            var pb = new PacketBuffer(buffer);
            dimension = pb.readInt();
            pos = BlockPos.fromLong(pb.readLong());
            instance = pb.readLong();
            board = pb.readBoolean() ? PublicBoard.read(pb) : null;
            audioSequence = pb.readLong();
            int cueCount = pb.readUnsignedByte();
            if (cueCount > MAX_CUES) throw new IllegalArgumentException("Too many public audio cues");
            var list = new ArrayList<PublicBoard.AudioCue>(cueCount);
            for (int i = 0; i < cueCount; i++) {
                String sound = pb.readBoolean() ? pb.readString(64) : null;
                String voice = pb.readBoolean() ? pb.readString(64) : null;
                int delay = pb.readUnsignedByte();
                String preset = pb.readString(128);
                list.add(new PublicBoard.AudioCue(sound, voice, delay, preset));
            }
            cues = List.copyOf(list);
            if (pb.isReadable()) throw new IllegalArgumentException("Trailing public board data");
        }

        @Override public void toBytes(ByteBuf buffer) {
            var pb = new PacketBuffer(buffer);
            pb.writeInt(dimension).writeLong(pos.toLong()).writeLong(instance).writeBoolean(board != null);
            if (board != null) board.write(pb);
            pb.writeLong(audioSequence);
            pb.writeByte(cues.size());
            for (var cue : cues) {
                pb.writeBoolean(cue.sound() != null);
                if (cue.sound() != null) pb.writeString(cue.sound());
                pb.writeBoolean(cue.voice() != null);
                if (cue.voice() != null) pb.writeString(cue.voice());
                pb.writeByte(cue.delay());
                pb.writeString(cue.voicePreset());
            }
        }
    }
}
