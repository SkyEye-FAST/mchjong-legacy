package top.skyeyefast.mchjong.legacy;

import io.netty.buffer.ByteBuf;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import java.util.UUID;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraftforge.fml.common.network.simpleimpl.IMessage;
import net.minecraftforge.fml.common.network.simpleimpl.MessageContext;
import net.minecraftforge.fml.common.network.simpleimpl.SimpleNetworkWrapper;
import net.minecraftforge.fml.relauncher.Side;
import top.skyeyefast.mchjong.config.PresetArchives;
import top.skyeyefast.mchjong.config.PresetArchives.Kind;

/** The only client-to-server messages are a request for the announced snapshot or a public preset ID. */
public final class PresetNetwork {
    static final int CHUNK = 24 * 1024;
    static final int TOTAL_LIMIT = 64 * 1024 * 1024;
    private static SimpleNetworkWrapper channel;

    private PresetNetwork() {}

    static void register(SimpleNetworkWrapper network) {
        channel = network;
        channel.registerMessage((Notice message, MessageContext context) -> {
            ClientVoices.receive(context, message);
            return null;
        }, Notice.class, 11, Side.CLIENT);
        channel.registerMessage((Part message, MessageContext context) -> {
            ClientVoices.receive(context, message);
            return null;
        }, Part.class, 12, Side.CLIENT);
        channel.registerMessage((Request message, MessageContext context) -> {
            var player = context.getServerHandler().player;
            player.getServerWorld().addScheduledTask(() -> ServerVoices.accept(player, message));
            return null;
        }, Request.class, 13, Side.SERVER);
    }

    static void send(EntityPlayerMP player, IMessage message) { channel.sendTo(message, player); }
    static void send(Request request) { channel.sendToServer(request); }

    private static void check(boolean valid) {
        if (!valid) throw new IllegalArgumentException("Invalid MChjong voice packet");
    }

    private static void text(ByteBuf buf, String value) {
        byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        check(bytes.length > 0 && bytes.length <= 128);
        buf.writeByte(bytes.length).writeBytes(bytes);
    }

    private static String text(ByteBuf buf) {
        int length = buf.readUnsignedByte();
        check(length > 0 && length <= 128 && length <= buf.readableBytes());
        return buf.readCharSequence(length, StandardCharsets.UTF_8).toString();
    }

    public static final class Notice implements IMessage {
        UUID generation;
        Kind kind = Kind.VOICE;
        int size;
        String hash, player, preset;

        public Notice() {}
        Notice(UUID generation, int size, String hash) {
            this.generation = generation;
            this.size = size;
            this.hash = hash;
        }
        Notice(Kind kind, byte[] bytes) {
            this(UUID.randomUUID(), bytes.length, bytes.length == 0 ? "" : PresetArchives.sha256(bytes));
            this.kind = kind;
        }
        Notice(UUID generation, String player, String preset) {
            this.generation = generation;
            this.player = player;
            this.preset = preset;
        }
        @Override public void toBytes(ByteBuf buf) {
            buf.writeLong(generation.getMostSignificantBits()).writeLong(generation.getLeastSignificantBits());
            // Tags 0 and 1 retain the voice-only format. Send other families only after explicit discovery.
            buf.writeByte(player != null ? 1 : kind == Kind.VOICE ? 0 : 2 + kind.ordinal());
            if (player == null) buf.writeInt(size).writeBytes(HexFormat.of().parseHex(hash));
            else { text(buf, player); text(buf, preset); }
        }
        @Override public void fromBytes(ByteBuf buf) {
            generation = new UUID(buf.readLong(), buf.readLong());
            int tag = buf.readUnsignedByte();
            if (tag == 1) {
                player = text(buf);
                preset = text(buf);
            } else {
                check(tag == 0 || tag >= 2 && tag <= 4);
                kind = tag == 0 ? Kind.VOICE : Kind.values()[tag - 2];
                size = buf.readInt();
                check(size >= 0 && size <= PresetArchives.MAX_ARCHIVE_BYTES);
                byte[] digest = new byte[size > 0 ? 32 : 0];
                buf.readBytes(digest);
                hash = HexFormat.of().formatHex(digest);
            }
            check(!buf.isReadable());
        }
    }

    public static final class Part implements IMessage {
        UUID generation;
        int index;
        byte[] bytes;

        public Part() {}
        Part(UUID generation, int index, byte[] bytes) {
            this.generation = generation;
            this.index = index;
            this.bytes = bytes;
        }
        @Override public void toBytes(ByteBuf buf) {
            buf.writeLong(generation.getMostSignificantBits()).writeLong(generation.getLeastSignificantBits());
            buf.writeShort(index).writeBytes(bytes);
        }
        @Override public void fromBytes(ByteBuf buf) {
            generation = new UUID(buf.readLong(), buf.readLong());
            index = buf.readUnsignedShort();
            check(index <= (PresetArchives.MAX_ARCHIVE_BYTES - 1) / CHUNK
                && buf.readableBytes() > 0 && buf.readableBytes() <= CHUNK);
            bytes = new byte[buf.readableBytes()];
            buf.readBytes(bytes);
        }
    }

    public static final class Request implements IMessage {
        UUID generation;
        String preset;

        public Request() {}
        Request(UUID generation, String preset) { this.generation = generation; this.preset = preset; }
        @Override public void toBytes(ByteBuf buf) {
            buf.writeLong(generation.getMostSignificantBits()).writeLong(generation.getLeastSignificantBits());
            if (preset != null) text(buf, preset);
        }
        @Override public void fromBytes(ByteBuf buf) {
            generation = new UUID(buf.readLong(), buf.readLong());
            preset = buf.isReadable() ? text(buf) : null;
            check(!buf.isReadable());
        }
    }
}
