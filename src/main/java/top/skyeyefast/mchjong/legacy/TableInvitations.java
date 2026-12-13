package top.skyeyefast.mchjong.legacy;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.command.CommandException;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.text.ITextComponent;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraft.util.text.TextFormatting;
import net.minecraft.util.text.event.ClickEvent;

/** Server-scoped, short-lived invitations. Accepting never moves the player. */
final class TableInvitations {
    private record Invite(UUID sender, UUID recipient, UUID table, int dimension, BlockPos pos, int created) {}
    private final Map<UUID, Invite> pending = new HashMap<>();
    private final Map<UUID, Integer> sent = new HashMap<>();

    void execute(MinecraftServer server, EntityPlayerMP player, String operation, String argument) throws CommandException {
        UUID id;
        try { id = UUID.fromString(argument); }
        catch (IllegalArgumentException e) { throw new CommandException("message.mchjong.invite_unavailable"); }
        int now = server.getTickCounter();
        pending.values().removeIf(invite -> now - invite.created() >= 1200);
        sent.values().removeIf(tick -> now - tick >= 100);
        if (operation.equals("invite")) {
            invite(player, server.getPlayerList().getPlayerByUUID(id), now);
            return;
        }
        var invite = pending.get(id);
        if (invite == null || !invite.recipient().equals(player.getUniqueID()))
            throw new CommandException("message.mchjong.invite_expired");
        var sender = server.getPlayerList().getPlayerByUUID(invite.sender());
        if (operation.equals("decline")) {
            pending.remove(id);
            if (sender != null) sender.sendMessage(new TextComponentTranslation("message.mchjong.invite_declined", player.getName()));
            player.sendMessage(new TextComponentTranslation("message.mchjong.invite_dismissed"));
            return;
        }
        if (sender == null || !(sender.openContainer instanceof TableContainer container) || !container.inLobby()
                || !container.table().session().tableId().equals(invite.table())) {
            pending.remove(id);
            throw new CommandException("message.mchjong.invite_expired");
        }
        if (player.dimension != invite.dimension() || player.getDistanceSq(invite.pos()) > 36)
            throw new CommandException("message.mchjong.invite_approach");
        var table = container.table();
        if (!player.isEntityAlive() || player.isSpectator() || player.isRiding() || player.openContainer != player.inventoryContainer
                || table.session().full() || table.session().seatOf(player.getUniqueID()) >= 0 || !table.join(player))
            throw new CommandException("message.mchjong.invite_unavailable");
        pending.remove(id);
        var pos = invite.pos();
        player.openGui(MchjongLegacy.INSTANCE, TableNetwork.PLAY_TABLE, player.world, pos.getX(), pos.getY(), pos.getZ());
        sender.sendMessage(new TextComponentTranslation("message.mchjong.invite_joined", player.getName()));
    }

    private void invite(EntityPlayerMP sender, EntityPlayerMP target, int now) throws CommandException {
        if (target == null || target == sender || target.isSpectator()
                || !(sender.openContainer instanceof TableContainer container) || !container.inLobby())
            throw new CommandException("message.mchjong.invite_unavailable");
        var session = container.table().session();
        UUID from = sender.getUniqueID(), to = target.getUniqueID();
        if (session.full() || session.seatOf(to) >= 0) throw new CommandException("message.mchjong.invite_unavailable");
        if (sent.containsKey(from) || pending.size() >= 1024) throw new CommandException("message.mchjong.invite_cooldown");
        pending.values().removeIf(old -> old.sender().equals(from) && old.recipient().equals(to));
        var pos = container.table().getPos();
        UUID token = UUID.randomUUID();
        pending.put(token, new Invite(from, to, session.tableId(), sender.dimension, pos, now));
        sent.put(from, now);
        target.sendMessage(new TextComponentTranslation("message.mchjong.invitation", sender.getName(),
            pos.getX(), pos.getY(), pos.getZ(), sender.world.provider.getDimensionType().getName())
            .appendText(" ").appendSibling(new TextComponentTranslation("message.mchjong.invite_teleport_disabled"))
            .appendText(" ").appendSibling(link(token, true)).appendText(" ").appendSibling(link(token, false)));
        sender.sendMessage(new TextComponentTranslation("message.mchjong.invite_sent", target.getName()));
    }

    private static ITextComponent link(UUID token, boolean accept) {
        var label = new TextComponentTranslation(accept ? "ui.mchjong.invite_accept" : "ui.mchjong.invite_decline");
        label.getStyle().setColor(accept ? TextFormatting.GREEN : TextFormatting.RED).setUnderlined(true)
            .setClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/mchjong " + (accept ? "accept " : "decline ") + token));
        return label;
    }
}
