package top.skyeyefast.mchjong.legacy;

import io.netty.buffer.ByteBuf;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraftforge.fml.common.network.simpleimpl.IMessage;
import net.minecraftforge.fml.common.network.simpleimpl.MessageContext;
import net.minecraftforge.fml.common.network.simpleimpl.SimpleNetworkWrapper;
import net.minecraftforge.fml.relauncher.Side;
import top.skyeyefast.mchjong.engine.BotPosition;
import top.skyeyefast.mchjong.engine.RiichiGame;

/** The client can name an advertised bot but can never supply a hand, seat, endpoint or move. */
public final class BotAdvice {
    private static final Map<UUID, CompletableFuture<HttpResponse<String>>> PENDING = new HashMap<>();
    private static final Map<UUID, Long> LAST_REQUEST = new HashMap<>();
    private static SimpleNetworkWrapper channel;

    private BotAdvice() {}

    static void register(SimpleNetworkWrapper network, int firstId) {
        channel = network;
        network.registerMessage((Request request, MessageContext context) -> {
            var player = context.getServerHandler().player;
            player.getServerWorld().addScheduledTask(() -> handle(player, request));
            return null;
        }, Request.class, firstId, Side.SERVER);
        network.registerMessage((Reply reply, MessageContext _) -> {
            AdvicePanel.receive(reply.window, reply.requestId, reply.index);
            return null;
        }, Reply.class, firstId + 1, Side.CLIENT);
    }

    static void request(int window, TableView view, UUID requestId, String bot) {
        var message = new Request();
        message.window = window;
        message.requestId = requestId;
        message.incarnation = view.incarnation();
        message.table = view.riichi().tableId();
        message.decision = view.riichi().decision();
        message.bot = bot;
        channel.sendToServer(message);
    }

    static void cancel(UUID player) {
        var previous = PENDING.remove(player);
        if (previous != null) previous.cancel(true);
    }

    static void stop() {
        var outstanding = List.copyOf(PENDING.values());
        PENDING.clear();
        LAST_REQUEST.clear();
        for (var future : outstanding) future.cancel(true);
    }

    private static RiichiGame current(EntityPlayerMP player, Request request) {
        if (!(player.openContainer instanceof TableContainer container) || container.windowId != request.window
                || !container.canInteractWith(player)
                || !(container.table().session() instanceof top.skyeyefast.mchjong.engine.RiichiSession session)
                || !session.tableId().equals(request.table) || !session.incarnation().equals(request.incarnation)
                || session.game() == null || session.game().decision() != request.decision) return null;
        return session.game();
    }

    private static void handle(EntityPlayerMP player, Request request) {
        var actor = player.getUniqueID();
        long now = System.nanoTime();
        LAST_REQUEST.values().removeIf(time -> now - time >= 500_000_000L);
        if (LAST_REQUEST.putIfAbsent(actor, now) != null) {
            send(player, request, -1);
            return;
        }
        var game = current(player, request);
        if (game == null) return;
        cancel(actor);
        if (BotServiceClient.adviceError(request.bot, game.rules()) != null) {
            send(player, request, -1);
            return;
        }
        // The pinned engine filters private draws and rejects spectators, manual tables and paused rooms.
        BotPosition position = game.advicePosition(actor);
        if (position == null) {
            send(player, request, -1);
            return;
        }
        var issued = position.forBot(request.bot, position.sessionId());
        var server = player.getServerWorld().getMinecraftServer();
        if (server == null) return;
        var future = BotServiceClient.requestDecision(issued);
        PENDING.put(actor, future);
        future.whenComplete((response, failure) -> server.addScheduledTask(() -> {
            if (!PENDING.remove(actor, future) || server.getPlayerList().getPlayerByUUID(actor) != player
                    || current(player, request) != game) return;
            int index = -1;
            var latest = game.advicePosition(actor);
            if (failure == null && latest != null && latest.seat() == issued.seat()
                    && latest.legalActions().equals(issued.legalActions())) {
                try {
                    index = BotServiceClient.decisionIndex(issued, response);
                } catch (RuntimeException invalid) {
                    // Never expose a remote error body to players or use an unvalidated action index.
                }
            }
            send(player, request, index);
        }));
    }

    private static void send(EntityPlayerMP player, Request request, int index) {
        var reply = new Reply();
        reply.window = request.window;
        reply.requestId = request.requestId;
        reply.index = index;
        channel.sendTo(reply, player);
    }

    private static UUID read(ByteBuf buf) { return new UUID(buf.readLong(), buf.readLong()); }
    private static void write(ByteBuf buf, UUID id) {
        buf.writeLong(id.getMostSignificantBits()).writeLong(id.getLeastSignificantBits());
    }

    public static final class Request implements IMessage {
        int window;
        UUID requestId, table, incarnation;
        long decision;
        String bot;

        @Override public void toBytes(ByteBuf buf) {
            buf.writeInt(window);
            write(buf, requestId);
            write(buf, table);
            write(buf, incarnation);
            buf.writeLong(decision).writeCharSequence(bot, StandardCharsets.US_ASCII);
        }

        @Override public void fromBytes(ByteBuf buf) {
            int bytes = buf.readableBytes();
            if (bytes < 61 || bytes > 124) throw new IllegalArgumentException("Invalid advice request length");
            window = buf.readInt();
            requestId = read(buf);
            table = read(buf);
            incarnation = read(buf);
            decision = buf.readLong();
            bot = buf.readCharSequence(buf.readableBytes(), StandardCharsets.US_ASCII).toString();
            if (!bot.matches("[a-z0-9][a-z0-9_-]{0,63}")) throw new IllegalArgumentException("Invalid bot ID");
        }
    }

    public static final class Reply implements IMessage {
        int window, index;
        UUID requestId;

        @Override public void toBytes(ByteBuf buf) {
            buf.writeInt(window);
            write(buf, requestId);
            buf.writeInt(index);
        }

        @Override public void fromBytes(ByteBuf buf) {
            if (buf.readableBytes() != 24) throw new IllegalArgumentException("Invalid advice reply length");
            window = buf.readInt();
            requestId = read(buf);
            index = buf.readInt();
        }
    }
}
