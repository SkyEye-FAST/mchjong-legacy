package top.skyeyefast.mchjong.legacy;

import com.google.gson.Gson;
import io.netty.buffer.ByteBuf;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ActionResult;
import net.minecraft.util.EnumActionResult;
import net.minecraft.util.EnumHand;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraft.world.World;
import net.minecraftforge.fml.common.network.simpleimpl.IMessage;
import net.minecraftforge.fml.common.network.simpleimpl.MessageContext;
import net.minecraftforge.fml.common.network.simpleimpl.SimpleNetworkWrapper;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import top.skyeyefast.mchjong.engine.CalculatorStandings;
import top.skyeyefast.mchjong.engine.FreePlaySession;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.TableSession;

/** The handheld calculator must wait for the server's table policy, even outside a table GUI. */
final class CalculatorUse {
    private static final Gson JSON = new Gson();
    private static SimpleNetworkWrapper channel;

    private CalculatorUse() {}

    static void register(SimpleNetworkWrapper network, int id) {
        channel = network;
        network.registerMessage((Open packet, MessageContext context) -> {
            receive(packet, context);
            return null;
        }, Open.class, id, Side.CLIENT);
    }

    static boolean closedBook(TableSession room) {
        return room != null && !(room instanceof FreePlaySession) && room.handInPlay() && !room.convenienceHints();
    }

    static ActionResult<ItemStack> open(World world, EntityPlayer player, EnumHand hand) {
        var stack = player.getHeldItem(hand);
        if (!world.isRemote && player instanceof EntityPlayerMP server) {
            var table = server.isSpectator() ? null : TableEntity.memberTable(world.getMinecraftServer(), player.getUniqueID());
            var room = table == null ? null : table.session();
            if (closedBook(room)) {
                player.sendStatusMessage(new TextComponentTranslation("calculator.mchjong.unavailable_in_match"), true);
                MahjongAdvancements.supply(player, "basics/closed_book");
                return new ActionResult<>(EnumActionResult.FAIL, stack);
            }
            var packet = new Open();
            packet.draft = draft(room, player.getUniqueID(), table != null && TableSeats.isSeated(player, table));
            channel.sendTo(packet, server);
        }
        return new ActionResult<>(EnumActionResult.SUCCESS, stack);
    }

    record Draft(LiveHand hand, List<Long> points) {}

    /** Only the requester's authorized import may leave the server, never the full table snapshot. */
    static Draft draft(TableSession room, UUID player, boolean seated) {
        if (room == null || closedBook(room) || room.seatOf(player) < 0) return null;
        // As in the main mod, only Free Play offers its rules and public counters to a player who has left the seat.
        if (!room.lobby() && !(room instanceof FreePlaySession) && room.viewerSeat(player) < 0) return null;
        boolean importsHand = room.lobby() || seated;
        var view = TableView.of(room, player, null, true);
        var points = view.calculatorPoints();
        var free = view.freePlay();
        var game = view.game();
        if (free != null && importsHand && view.freeCalculator()) {
            var input = FreePlayCalculator.load(free);
            if (input != null) return new Draft(LiveHand.current(input).getFirst(), points);
        } else if (game != null && importsHand && !view.settlement() && !game.calculations().isEmpty()) {
            return new Draft(game.calculations().getFirst(), points);
        }

        // A lobby or an incomplete arrangement still has useful room rules and public counters.
        var rules = room instanceof FreePlaySession session
            ? MatchRules.of(session.profile().variant(), FreePlayCalculator.rules(session.profile(), session.tileSet()))
            : MatchRules.current(room);
        int dealer = free != null ? free.markers().dealer() : game != null ? game.dealer() : 0;
        int seat = Math.floorMod(room.seatOf(player) - dealer, room.capacity());
        int round = free != null ? free.markers().roundWind() : view.riichi() != null ? view.riichi().round() / room.capacity()
            : rules.variant() == MahjongVariant.TAIWAN && game != null ? game.roundWind()
            : game != null ? (game.handNumber() - 1) / room.capacity() : 0;
        var fields = new HashMap<String, String>();
        fields.put("seat_wind", CalculatorDraft.WINDS.get(seat));
        fields.put("round_wind", CalculatorDraft.WINDS.get(Math.floorMod(round, 4)));
        if (rules.variant() == MahjongVariant.RIICHI) {
            int honba = free != null ? free.markers().repeatCount() : view.riichi() != null ? view.riichi().honba() : 0;
            int sticks = free != null ? free.centreSticks() : view.riichi() != null ? view.riichi().riichiSticks() : 0;
            fields.put("honba", Integer.toString(honba));
            fields.put("deposits", Integer.toString(sticks));
        } else if (rules.variant() == MahjongVariant.TAIWAN) {
            int repeats = free != null ? free.markers().repeatCount() : game != null ? game.continuation() : 0;
            fields.put("continuation", Integer.toString(repeats));
        }
        if (points == null) points = Collections.nCopies(room.capacity(),
            CalculatorStandings.startingPoints(rules.variant(), rules.calculatorRules()));
        return new Draft(new LiveHand(rules, List.of(), List.of(), null, List.of(), List.of(),
            List.of(), List.of(), fields, List.of()), points);
    }

    @SideOnly(Side.CLIENT)
    private static void receive(Open packet, MessageContext context) {
        Minecraft mc = Minecraft.getMinecraft();
        var connection = context.getClientHandler();
        mc.addScheduledTask(() -> {
            if (mc.player == null || mc.currentScreen != null || mc.getConnection() != connection) return;
            if (packet.draft == null) CalculatorScreen.open();
            else CalculatorScreen.open(packet.draft.hand().input(), packet.draft.points());
        });
    }

    public static final class Open implements IMessage {
        // This is a server-to-client packet: the authorized hand may carry frozen award definitions.
        private static final int MAX_BYTES = 320 * 1024;
        Draft draft;

        @Override public void fromBytes(ByteBuf buffer) {
            if (buffer.readableBytes() > MAX_BYTES) throw new IllegalArgumentException("Oversized calculator draft");
            if (buffer.isReadable())
                draft = JSON.fromJson(buffer.readCharSequence(buffer.readableBytes(), StandardCharsets.UTF_8).toString(), Draft.class);
        }

        @Override public void toBytes(ByteBuf buffer) {
            if (draft == null) return;
            byte[] bytes = JSON.toJson(draft).getBytes(StandardCharsets.UTF_8);
            if (bytes.length <= MAX_BYTES) buffer.writeBytes(bytes);
        }
    }
}
