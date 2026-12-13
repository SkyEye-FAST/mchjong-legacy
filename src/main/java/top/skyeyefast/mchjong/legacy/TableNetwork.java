package top.skyeyefast.mchjong.legacy;

import com.google.gson.Gson;
import io.netty.buffer.ByteBuf;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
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

public final class TableNetwork implements IGuiHandler {
    static final int PLAY_TABLE = 0;
    static final int EQUIPMENT = 1;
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
        CHANNEL.registerMessage((Snapshot packet, MessageContext ctx) -> {
            TableScreen.receive(packet.window, packet.view);
            return null;
        }, Snapshot.class, 1, Side.CLIENT);
        CHANNEL.registerMessage((Replay packet, MessageContext ctx) -> {
            ReplayScreen.receive(packet);
            return null;
        }, Replay.class, 2, Side.CLIENT);
        CHANNEL.registerMessage((Profile packet, MessageContext ctx) -> {
            TableScreen.receiveProfile(packet.window, packet.view);
            return null;
        }, Profile.class, 3, Side.CLIENT);
    }

    @Override
    public Object getServerGuiElement(int id, EntityPlayer player, World world, int x, int y, int z) {
        if (!(world.getTileEntity(new BlockPos(x, y, z)) instanceof TableEntity table)) return null;
        if (id == EQUIPMENT && table.canEquip()) return new EquipmentContainer(table, player);
        if (id == PLAY_TABLE && table.session() != null && table.session().viewerSeat(player.getUniqueID()) >= 0)
            return new TableContainer(table, player);
        return null;
    }

    @Override
    @SideOnly(Side.CLIENT)
    public Object getClientGuiElement(int id, EntityPlayer player, World world, int x, int y, int z) {
        if (!(world.getTileEntity(new BlockPos(x, y, z)) instanceof TableEntity table)) return null;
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

    enum Kind { ROOM, VARIANT, PLAY, NEXT, EXIT, AGREE, DECLINE, INVITE, PROFILE, FREE_PLAY, PAYMENT, HINTS, RULES,
        CLOCK, MANUAL_TIMEOUT, VISIBILITY, OPEN_HANDS, STATISTICS }

    static void sendReplay(EntityPlayerMP player, Replay replay) { CHANNEL.sendTo(replay, player); }
    static void sendProfile(EntityPlayerMP player, Profile profile) { CHANNEL.sendTo(profile, player); }

    public static final class Profile implements IMessage {
        // The engine represents a rate without a sample (for example, no draws) with NaN.
        private static final Gson CODEC = JSON.newBuilder().serializeSpecialFloatingPointValues().create();
        int window;
        ProfileView view;

        public Profile() {}
        Profile(int window, ProfileView view) { this.window = window; this.view = view; }

        @Override public void toBytes(ByteBuf buf) {
            buf.writeInt(window);
            buf.writeBytes(CODEC.toJson(view).getBytes(StandardCharsets.UTF_8));
        }

        @Override public void fromBytes(ByteBuf buf) {
            window = buf.readInt();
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
                case CLOCK -> 1;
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
        int window;
        TableView view;

        @Override public void toBytes(ByteBuf buf) {
            buf.writeInt(window);
            ByteBufUtils.writeUTF8String(buf, JSON.toJson(view));
        }

        @Override public void fromBytes(ByteBuf buf) {
            window = buf.readInt();
            view = JSON.fromJson(ByteBufUtils.readUTF8String(buf), TableView.class);
        }
    }
}
