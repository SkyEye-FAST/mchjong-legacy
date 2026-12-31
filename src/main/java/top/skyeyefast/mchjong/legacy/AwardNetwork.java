package top.skyeyefast.mchjong.legacy;

import io.netty.buffer.ByteBuf;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.network.PacketBuffer;
import net.minecraftforge.fml.common.network.simpleimpl.IMessage;
import net.minecraftforge.fml.common.network.simpleimpl.MessageContext;
import net.minecraftforge.fml.common.network.simpleimpl.SimpleNetworkWrapper;
import net.minecraftforge.fml.relauncher.Side;
import top.skyeyefast.mchjong.engine.*;

/** Full definitions travel only to the client. A proposal names exactly the reviewed server sets. */
public final class AwardNetwork {
    private static SimpleNetworkWrapper channel;

    private AwardNetwork() {}

    static void register(SimpleNetworkWrapper network, int firstId) {
        channel = network;
        network.registerMessage((CatalogPacket message, MessageContext context) -> {
            AwardPanel.receive(context.netHandler, message.catalog);
            return null;
        }, CatalogPacket.class, firstId, Side.CLIENT);
        network.registerMessage((Proposal request, MessageContext context) -> {
            var player = context.getServerHandler().player;
            player.getServerWorld().addScheduledTask(() -> {
                if (player.openContainer instanceof TableContainer container) container.submitAwards(player, request);
            });
            return null;
        }, Proposal.class, firstId + 1, Side.SERVER);
    }

    static void send(EntityPlayerMP player, LegacyAwards.Catalog catalog) {
        var packet = new CatalogPacket();
        packet.catalog = catalog;
        channel.sendTo(packet, player);
    }

    static void submit(int window, UUID incarnation, long decision, MatchRules rules) {
        channel.sendToServer(new Proposal(window, incarnation, decision, rules));
    }

    public static final class CatalogPacket implements IMessage {
        private static final int LIMIT = 1 + 4 * YakuSelection.MAX_SETS + YakuSelection.MAX_DEFINITION_BYTES;
        LegacyAwards.Catalog catalog;

        @Override public void toBytes(ByteBuf buf) {
            buf.writeByte(catalog.sets().size());
            for (var set : catalog.sets()) {
                byte[] data = YakuSetCodec.encode(set).getBytes(StandardCharsets.UTF_8);
                buf.writeInt(data.length).writeBytes(data);
            }
        }

        @Override public void fromBytes(ByteBuf buf) {
            if (buf.readableBytes() > LIMIT) throw new IllegalArgumentException("Oversized award catalog");
            int count = buf.readUnsignedByte();
            if (count > YakuSelection.MAX_SETS) throw new IllegalArgumentException("Too many award sets");
            var sets = new ArrayList<YakuSet>(count);
            for (int i = 0; i < count; i++) {
                int length = buf.readInt();
                if (length <= 0 || length > 3 * YakuSetCodec.MAX_CHARS || length > buf.readableBytes())
                    throw new IllegalArgumentException("Invalid award definition length");
                sets.add(YakuSetCodec.decode(buf.readCharSequence(length, StandardCharsets.UTF_8).toString()));
            }
            if (buf.isReadable()) throw new IllegalArgumentException("Trailing catalog data");
            catalog = new LegacyAwards.Catalog(sets);
        }
    }

    public static final class Proposal implements IMessage {
        private static final int LIMIT = 16 * 1024;
        int window, preset;
        UUID incarnation;
        long decision;
        List<Integer> values;
        YakuSelectionRequest request;

        public Proposal() {}

        Proposal(int window, UUID incarnation, long decision, MatchRules rules) {
            this.window = window;
            this.incarnation = incarnation;
            this.decision = decision;
            this.preset = rules.preset();
            this.values = rules.values();
            this.request = YakuSelectionRequest.of(rules.selection());
        }

        @Override public void toBytes(ByteBuf buf) {
            int start = buf.writerIndex();
            buf.writeInt(window).writeLong(incarnation.getMostSignificantBits()).writeLong(incarnation.getLeastSignificantBits());
            buf.writeLong(decision).writeInt(preset).writeByte(values.size());
            for (int value : values) buf.writeInt(value);
            request.write(new PacketBuffer(buf));
            if (buf.writerIndex() - start > LIMIT) throw new IllegalArgumentException("Oversized award proposal");
        }

        @Override public void fromBytes(ByteBuf buf) {
            if (buf.readableBytes() > LIMIT) throw new IllegalArgumentException("Oversized award proposal");
            window = buf.readInt();
            incarnation = new UUID(buf.readLong(), buf.readLong());
            decision = buf.readLong();
            preset = buf.readInt();
            int count = buf.readUnsignedByte();
            if (count != 5 && count != RiichiRuleOption.values().length)
                throw new IllegalArgumentException("Invalid rule count");
            values = new ArrayList<>(count);
            for (int i = 0; i < count; i++) values.add(buf.readInt());
            request = YakuSelectionRequest.read(new PacketBuffer(buf));
            if (buf.isReadable()) throw new IllegalArgumentException("Trailing award proposal data");
        }

        boolean apply(TableSession session, UUID actor, LegacyAwards.Catalog catalog) {
            return apply(session, actor, catalog, _ -> true);
        }

        boolean apply(TableSession session, UUID actor, LegacyAwards.Catalog catalog,
                      java.util.function.Predicate<TableRules> allowed) {
            if (!session.incarnation().equals(incarnation) || session.decision() != decision || !session.lobby()
                    || session.host() < 0 || session.host() != session.viewerSeat(actor)) return false;
            var variant = session.variant();
            if (variant != MahjongVariant.RIICHI && variant != MahjongVariant.TAIWAN) return false;
            var selection = request.resolve(variant, catalog::find);
            return selection != null && new MatchRules(variant, preset, values, selection).apply(session, actor, decision, allowed);
        }
    }
}
