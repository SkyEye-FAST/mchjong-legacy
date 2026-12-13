package top.skyeyefast.mchjong.legacy;

import io.netty.buffer.ByteBuf;
import java.util.UUID;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.util.math.BlockPos;
import net.minecraftforge.fml.common.network.simpleimpl.IMessage;
import net.minecraftforge.fml.common.network.simpleimpl.MessageContext;
import net.minecraftforge.fml.common.network.simpleimpl.SimpleNetworkWrapper;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import top.skyeyefast.mchjong.engine.TableSession;

/** One pending, short-lived decision per table, never part of a chunk update or save. */
final class TableLeave {
    static final int LIFETIME = TableSession.AWAY_GRACE_TICKS;
    private static SimpleNetworkWrapper channel;

    private TableLeave() {}

    record Pending(UUID actor, UUID incarnation, long decision, UUID token, long created) {
        boolean accepts(TableSession room, UUID player, UUID answer, long now) {
            return room != null && actor.equals(player) && token.equals(answer) && incarnation.equals(room.incarnation())
                && decision == room.decision() && now >= created && now - created < LIFETIME && room.leaveDecision(player);
        }
    }

    static Pending ask(EntityPlayerMP player, TableEntity table) {
        var room = table.session();
        var pending = new Pending(player.getUniqueID(), room.incarnation(), room.decision(), UUID.randomUUID(),
            table.getWorld().getTotalWorldTime());
        var packet = new Prompt();
        packet.pos = table.getPos();
        packet.token = pending.token();
        channel.sendTo(packet, player);
        return pending;
    }

    static void register(SimpleNetworkWrapper network, int id) {
        channel = network;
        network.registerMessage((Prompt prompt, MessageContext context) -> {
            receive(prompt);
            return null;
        }, Prompt.class, id, Side.CLIENT);
        network.registerMessage((Answer answer, MessageContext context) -> {
            var player = context.getServerHandler().player;
            var world = player.getServerWorld();
            world.addScheduledTask(() -> {
                if (player.world == world && player.isEntityAlive() && !player.isSpectator()
                        && world.getPlayerEntityByUUID(player.getUniqueID()) == player && world.isBlockLoaded(answer.pos)
                        && world.getTileEntity(answer.pos) instanceof TableEntity table && !table.isInvalid())
                    table.answerLeave(player.getUniqueID(), answer.token, answer.retain);
            });
            return null;
        }, Answer.class, id + 1, Side.SERVER);
    }

    @SideOnly(Side.CLIENT)
    private static void receive(Prompt prompt) {
        var client = net.minecraft.client.Minecraft.getMinecraft();
        client.addScheduledTask(() -> {
            if (client.player == null || client.world == null) return;
            if (client.currentScreen == null || client.currentScreen instanceof TableScreen)
                client.displayGuiScreen(new TableLeaveScreen(prompt));
            else answer(prompt, true);
        });
    }

    static void answer(Prompt prompt, boolean retain) {
        var packet = new Answer();
        packet.pos = prompt.pos;
        packet.token = prompt.token;
        packet.retain = retain;
        channel.sendToServer(packet);
    }

    public static class Prompt implements IMessage {
        BlockPos pos;
        UUID token;

        @Override public void toBytes(ByteBuf buf) {
            buf.writeLong(pos.toLong()).writeLong(token.getMostSignificantBits()).writeLong(token.getLeastSignificantBits());
        }

        @Override public void fromBytes(ByteBuf buf) {
            if (buf.readableBytes() != (this instanceof Answer ? 25 : 24))
                throw new IllegalArgumentException("Invalid leave message");
            pos = BlockPos.fromLong(buf.readLong());
            token = new UUID(buf.readLong(), buf.readLong());
        }
    }

    public static final class Answer extends Prompt {
        boolean retain;

        @Override public void toBytes(ByteBuf buf) {
            super.toBytes(buf);
            buf.writeBoolean(retain);
        }

        @Override public void fromBytes(ByteBuf buf) {
            super.fromBytes(buf);
            int value = buf.readUnsignedByte();
            if (value > 1) throw new IllegalArgumentException("Invalid leave answer");
            retain = value == 1;
        }
    }
}
