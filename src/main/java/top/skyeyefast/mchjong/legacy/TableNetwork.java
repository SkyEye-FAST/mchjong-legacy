package top.skyeyefast.mchjong.legacy;

import com.google.gson.Gson;
import io.netty.buffer.ByteBuf;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.network.PacketBuffer;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraftforge.fml.common.network.ByteBufUtils;
import net.minecraftforge.fml.common.network.IGuiHandler;
import net.minecraftforge.fml.common.network.NetworkRegistry;
import net.minecraftforge.fml.common.network.simpleimpl.IMessage;
import net.minecraftforge.fml.common.network.simpleimpl.MessageContext;
import net.minecraftforge.fml.common.network.simpleimpl.SimpleNetworkWrapper;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import top.skyeyefast.mchjong.replay.ReplayStore;
import top.skyeyefast.mchjong.engine.stats.ProfileView;
import top.skyeyefast.mchjong.engine.stats.LeaderboardView;

public final class TableNetwork implements IGuiHandler {
    static final int PLAY_TABLE = 0;
    static final int EQUIPMENT = 1;
    static final int VIEW_LOBBY = 4;
    static final int POINT_STICKS_BASE = 20;
    static final int MATCH_MONITOR = 6;
    private static final SimpleNetworkWrapper CHANNEL = NetworkRegistry.INSTANCE.newSimpleChannel(MchjongLegacy.ID);
    private static final Gson JSON = new Gson();

    static void register() {
        NetworkRegistry.INSTANCE.registerGuiHandler(MchjongLegacy.INSTANCE, new TableNetwork());
        CHANNEL.registerMessage((Choice choice, MessageContext ctx) -> {
            EntityPlayerMP player = ctx.getServerHandler().player;
            player.getServerWorld().addScheduledTask(() -> {
                if (player.openContainer instanceof TableContainer container) container.choose(player, choice);
            });
            return null;
        }, Choice.class, 0, Side.SERVER);
        CHANNEL.registerMessage((Snapshot packet, MessageContext _) -> {
            TableScreen.receive(packet.window, packet.view);
            return null;
        }, Snapshot.class, 1, Side.CLIENT);
        CHANNEL.registerMessage((Replay packet, MessageContext _) -> {
            ReplayScreen.receive(packet);
            return null;
        }, Replay.class, 2, Side.CLIENT);
        CHANNEL.registerMessage((Profile packet, MessageContext _) -> {
            StatisticsScreen.receive(packet.view);
            return null;
        }, Profile.class, 3, Side.CLIENT);
        CHANNEL.registerMessage((Leaderboard packet, MessageContext _) -> {
            StatisticsScreen.receive(packet.view);
            return null;
        }, Leaderboard.class, 8, Side.CLIENT);
        CalculatorUse.register(CHANNEL, 9);
        TableSeats.register(CHANNEL, 10);
        PresetNetwork.register(CHANNEL);
        BotAdvice.register(CHANNEL, 14);
        AwardNetwork.register(CHANNEL, 19);
        PublicTables.register(CHANNEL, 18);
        TableLeave.register(CHANNEL, 16);
        CHANNEL.registerMessage((ReopenTable message, MessageContext ctx) -> {
            EntityPlayerMP player = ctx.getServerHandler().player;
            player.getServerWorld().addScheduledTask(() -> {
                var world = player.getServerWorld();
                if (world.isBlockLoaded(message.pos) && world.getTileEntity(message.pos) instanceof TableEntity table
                    && !table.isInvalid() && table.session() != null
                    && (TableSeats.mounted(player, table) || !TableSeats.physical(table)
                        && table.session().seatOf(player.getUniqueID()) >= 0 && player.getDistanceSqToCenter(message.pos) <= 64)
                    && !(player.openContainer instanceof TableContainer c && c.belongsTo(table))) {
                    TableSeats.open(player, table);
                }
            });
            return null;
        }, ReopenTable.class, 21, Side.SERVER);
        CHANNEL.registerMessage((BoxPrint message, MessageContext ctx) -> {
            EntityPlayerMP player = ctx.getServerHandler().player;
            player.getServerWorld().addScheduledTask(() -> {
                if (player.openContainer instanceof BoxContainer container && container.windowId == message.window)
                    container.applyPrint(player, message.face, message.back);
            });
            return null;
        }, BoxPrint.class, 22, Side.SERVER);
        CHANNEL.registerMessage((StickChoice message, MessageContext ctx) -> {
            EntityPlayerMP player = ctx.getServerHandler().player;
            player.getServerWorld().addScheduledTask(() -> ServerVoices.chooseStick(player, message.preset));
            return null;
        }, StickChoice.class, 23, Side.SERVER);
        CHANNEL.registerMessage((StickAppearance message, MessageContext ctx) -> {
            ClientVoices.receiveStickAppearance(ctx, message.playerName, message.preset);
            return null;
        }, StickAppearance.class, 24, Side.CLIENT);
        CHANNEL.registerMessage((StickNames message, MessageContext _) -> {
            PointStickScreen.receiveNames(message.window, message.names);
            return null;
        }, StickNames.class, 25, Side.CLIENT);
    }

    static void sendStickChoice(String preset) {
        var msg = new StickChoice();
        msg.preset = preset == null || preset.isEmpty() ? VoicePresets.DEFAULT : preset;
        CHANNEL.sendToServer(msg);
    }

    static void sendStickAppearance(EntityPlayerMP target, String playerName, String preset) {
        var msg = new StickAppearance();
        msg.playerName = playerName;
        msg.preset = preset;
        CHANNEL.sendTo(msg, target);
    }

    static void sendStickNames(EntityPlayerMP target, int window, List<String> names) {
        var msg = new StickNames();
        msg.window = window;
        msg.names = names;
        CHANNEL.sendTo(msg, target);
    }

    public static final class StickNames implements IMessage {
        int window;
        List<String> names;
        public StickNames() {}
        @Override public void toBytes(ByteBuf buf) {
            var pb = new PacketBuffer(buf);
            pb.writeInt(window);
            pb.writeByte(names.size());
            for (var name : names) pb.writeString(name);
        }
        @Override public void fromBytes(ByteBuf buf) {
            var pb = new PacketBuffer(buf);
            window = pb.readInt();
            int size = pb.readUnsignedByte();
            if (size > 4) throw new IllegalArgumentException("Too many drawer names");
            names = new ArrayList<>(size);
            for (int i = 0; i < size; i++) names.add(pb.readString(256));
        }
    }

    public static final class StickChoice implements IMessage {
        String preset;
        public StickChoice() {}
        @Override public void toBytes(ByteBuf buf) { new PacketBuffer(buf).writeString(preset); }
        @Override public void fromBytes(ByteBuf buf) { preset = new PacketBuffer(buf).readString(128); }
    }

    public static final class StickAppearance implements IMessage {
        String playerName;
        String preset;
        public StickAppearance() {}
        @Override public void toBytes(ByteBuf buf) {
            var pb = new PacketBuffer(buf);
            pb.writeString(playerName);
            pb.writeString(preset);
        }
        @Override public void fromBytes(ByteBuf buf) {
            var pb = new PacketBuffer(buf);
            playerName = pb.readString(128);
            preset = pb.readString(128);
        }
    }

    static void reopenTable(BlockPos pos) {
        var msg = new ReopenTable();
        msg.pos = pos;
        CHANNEL.sendToServer(msg);
    }

    static void sendBoxPrint(int window, String face, String back) {
        var msg = new BoxPrint();
        msg.window = window;
        msg.face = face;
        msg.back = back;
        CHANNEL.sendToServer(msg);
    }

    public static final class BoxPrint implements IMessage {
        int window;
        String face;
        String back;
        public BoxPrint() {}
        @Override public void toBytes(ByteBuf buf) {
            var pb = new PacketBuffer(buf);
            pb.writeInt(window);
            pb.writeString(face);
            pb.writeString(back);
        }
        @Override public void fromBytes(ByteBuf buf) {
            var pb = new PacketBuffer(buf);
            window = pb.readInt();
            face = pb.readString(128);
            back = pb.readString(128);
        }
    }

    public static final class ReopenTable implements IMessage {
        BlockPos pos;
        public ReopenTable() {}
        @Override public void toBytes(ByteBuf buf) { buf.writeLong(pos.toLong()); }
        @Override public void fromBytes(ByteBuf buf) { pos = BlockPos.fromLong(buf.readLong()); }
    }

    @Override
    public Object getServerGuiElement(int id, EntityPlayer player, World world, int x, int y, int z) {
        if (id == MATCH_MONITOR && world.getTileEntity(new BlockPos(x, y, z)) instanceof MatchMonitor.MonitorEntity monitor)
            return new MonitorMenu(monitor);
        if (id == Equipment.BOX_GUI) return BoxContainer.open(player, x);
        if (!(world.getTileEntity(new BlockPos(x, y, z)) instanceof TableEntity table)) return null;
        if (id >= POINT_STICKS_BASE && id < POINT_STICKS_BASE + 4) {
            int side = id - POINT_STICKS_BASE;
            if (table.canUseSticks(player, side)) return new PointStickContainer(player.inventory, table, side);
            return null;
        }
        if (id == VIEW_LOBBY && table.session() != null && table.session().lobby()
            && player.world == world && player.getDistanceSqToCenter(table.getPos()) <= 64) {
            return new TableContainer(table, player, true);
        }
        if (id == EQUIPMENT && table.canEquip(player) && player.world == world && player.getDistanceSqToCenter(table.getPos()) <= 64)
            return new EquipmentContainer(table, player);
        if (id == PLAY_TABLE && table.session() != null && table.session().viewerSeat(player.getUniqueID()) >= 0)
            return new TableContainer(table, player);
        return null;
    }

    @Override
    @SideOnly(Side.CLIENT)
    public Object getClientGuiElement(int id, EntityPlayer player, World world, int x, int y, int z) {
        if (id == MATCH_MONITOR && world.getTileEntity(new BlockPos(x, y, z)) instanceof MatchMonitor.MonitorEntity monitor)
            return new MonitorMenu.Screen(new MonitorMenu(monitor));
        if (id == Equipment.BOX_GUI) return new BoxScreen(new BoxContainer(player, x));
        if (!(world.getTileEntity(new BlockPos(x, y, z)) instanceof TableEntity table)) return null;
        if (id >= POINT_STICKS_BASE && id < POINT_STICKS_BASE + 4) {
            int side = id - POINT_STICKS_BASE;
            boolean fromTable = net.minecraft.client.Minecraft.getMinecraft().currentScreen instanceof TableScreen
                && PointStickScreen.seatedAt(player, table);
            return new PointStickScreen(new PointStickContainer(player.inventory, table, side), fromTable);
        }
        if (id == VIEW_LOBBY) return new TableScreen(new TableContainer(table, player, true));
        return switch (id) {
            case EQUIPMENT -> new EquipmentScreen(new EquipmentContainer(table, player));
            case PLAY_TABLE -> new TableScreen(new TableContainer(table, player));
            default -> null;
        };
    }

    static void send(EntityPlayerMP player, int window, TableView view) {
        Snapshot snapshot = new Snapshot();
        snapshot.window = window;
        snapshot.view = view;
        CHANNEL.sendTo(snapshot, player);
    }

    enum Kind { ROOM, VARIANT, PLAY, NEXT, EXIT, AGREE, DECLINE, PROFILE, FREE_PLAY, PAYMENT, HINTS, RULES,
        CLOCK, MANUAL_TIMEOUT, VISIBILITY, OPEN_HANDS, AUTOMATION, RIICHI_CONTROL, RIICHI_REORDER, OPEN_DRAWER }

    static void sendReplay(EntityPlayerMP player, Replay replay) { CHANNEL.sendTo(replay, player); }
    static void sendProfile(EntityPlayerMP player, ProfileView view) { CHANNEL.sendTo(new Profile(view), player); }

    static void sendLeaderboard(EntityPlayerMP player, LeaderboardView view) {
        CHANNEL.sendTo(new Leaderboard(view), player);
    }

    public static final class Leaderboard implements IMessage {
        private LeaderboardView view;

        public Leaderboard() {}
        Leaderboard(LeaderboardView view) { this.view = view; }

        @Override public void toBytes(ByteBuf buf) {
            buf.writeBytes(JSON.toJson(view).getBytes(StandardCharsets.UTF_8));
        }

        @Override public void fromBytes(ByteBuf buf) {
            int length = buf.readableBytes();
            if (length > 256 * 1024) throw new IllegalArgumentException("Oversized leaderboard");
            view = JSON.fromJson(buf.readCharSequence(length, StandardCharsets.UTF_8).toString(), LeaderboardView.class);
        }
    }

    public static final class Profile implements IMessage {
        // The engine represents a rate without a sample (for example, no draws) with NaN.
        private static final Gson CODEC = JSON.newBuilder().serializeSpecialFloatingPointValues().create();
        private ProfileView view;

        public Profile() {}
        Profile(ProfileView view) { this.view = view; }

        @Override public void toBytes(ByteBuf buf) {
            buf.writeBytes(CODEC.toJson(view).getBytes(StandardCharsets.UTF_8));
        }

        @Override public void fromBytes(ByteBuf buf) {
            if (buf.readableBytes() > ReplayStore.MAX_BYTES) throw new IllegalArgumentException("Oversized profile");
            view = CODEC.fromJson(buf.readCharSequence(buf.readableBytes(), StandardCharsets.UTF_8).toString(), ProfileView.class);
        }
    }

    public static final class Replay implements IMessage {
        int window;
        boolean index;
        String json;

        @Override public void toBytes(ByteBuf buf) {
            buf.writeInt(window).writeBoolean(index);
            buf.writeBytes(json.getBytes(StandardCharsets.UTF_8));
        }

        @Override public void fromBytes(ByteBuf buf) {
            window = buf.readInt();
            index = buf.readBoolean();
            int length = buf.readableBytes();
            if (length > ReplayStore.MAX_BYTES) throw new IllegalArgumentException("Oversized replay");
            json = buf.readCharSequence(length, StandardCharsets.UTF_8).toString();
        }
    }

    static void choose(int window, UUID incarnation, Kind kind, long decision, int index) {
        choose(window, incarnation, kind, decision, index, List.of());
    }

    static void choose(int window, UUID incarnation, Kind kind, long decision, int index, List<Integer> arguments) {
        Choice choice = new Choice();
        choice.window = window;
        choice.incarnation = incarnation;
        choice.kind = kind;
        choice.decision = decision;
        choice.index = index;
        choice.arguments = arguments;
        CHANNEL.sendToServer(choice);
    }

    public static final class Choice implements IMessage {
        int window;
        UUID incarnation;
        Kind kind;
        long decision;
        int index;
        List<Integer> arguments;

        @Override public void toBytes(ByteBuf buf) {
            buf.writeInt(window).writeLong(incarnation.getMostSignificantBits()).writeLong(incarnation.getLeastSignificantBits());
            buf.writeByte(kind.ordinal()).writeLong(decision).writeInt(index);
            for (int arg : arguments) buf.writeInt(arg);
        }

        @Override public void fromBytes(ByteBuf buf) {
            window = buf.readInt();
            incarnation = new UUID(buf.readLong(), buf.readLong());
            int code = buf.readUnsignedByte();
            if (code >= Kind.values().length) throw new IllegalArgumentException("Invalid table action");
            kind = Kind.values()[code];
            decision = buf.readLong();
            index = buf.readInt();
            int size = buf.readableBytes();
            int limit = switch (kind) {
                case FREE_PLAY -> 4;
                case PAYMENT -> 2;
                case CLOCK, AUTOMATION, RIICHI_CONTROL -> 1;
                case RIICHI_REORDER -> 3;
                case RULES -> top.skyeyefast.mchjong.engine.RiichiRuleOption.values().length;
                default -> 0;
            };
            if (size % 4 != 0 || size / 4 > limit)
                throw new IllegalArgumentException("Invalid table arguments");
            arguments = new ArrayList<>(size / 4);
            while (buf.isReadable()) arguments.add(buf.readInt());
        }
    }

    public static final class Snapshot implements IMessage {
        // Preserve the old wire format for small snapshots; frozen award definitions may need a third length byte.
        private static final int LIMIT = 512 * 1024;
        private static final Gson CODEC = new Gson();
        int window;
        TableView view;

        @Override public void toBytes(ByteBuf buf) {
            buf.writeInt(window);
            write(buf, encode(view));
        }

        @Override public void fromBytes(ByteBuf buf) {
            window = buf.readInt();
            view = read(buf);
        }

        static byte[] encode(TableView view) {
            byte[] data = CODEC.toJson(view).getBytes(StandardCharsets.UTF_8);
            if (data.length > LIMIT) throw new IllegalArgumentException("Oversized table snapshot");
            return data;
        }

        static void write(ByteBuf buf, byte[] data) {
            ByteBufUtils.writeVarInt(buf, data.length, 3);
            buf.writeBytes(data);
        }

        /** The view is the last part of its packet. */
        static TableView read(ByteBuf buf) {
            int length = ByteBufUtils.readVarInt(buf, 3);
            if (length < 0 || length > LIMIT || length != buf.readableBytes())
                throw new IllegalArgumentException("Invalid table snapshot length");
            return CODEC.fromJson(buf.readCharSequence(length, StandardCharsets.UTF_8).toString(), TableView.class);
        }
    }
}
