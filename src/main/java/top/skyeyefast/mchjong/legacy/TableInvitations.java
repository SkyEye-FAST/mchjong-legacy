package top.skyeyefast.mchjong.legacy;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.command.CommandException;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Blocks;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.text.ITextComponent;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraft.util.text.TextFormatting;
import net.minecraft.util.text.event.ClickEvent;
import net.minecraft.world.WorldServer;

/** Short-lived, recipient-bound requests. Travel must be enabled both when offered and when accepted. */
final class TableInvitations {
    private record Invite(UUID sender, UUID recipient, UUID table, int dimension, BlockPos pos, int created,
                          boolean teleportOffered) {}
    private final Map<UUID, Invite> pending = new HashMap<>();
    private final Map<UUID, Integer> sent = new HashMap<>();

    void execute(MinecraftServer server, EntityPlayerMP player, String operation, String argument) throws CommandException {
        var policy = LegacyWorldSettings.of(server).policy();
        if (!policy.invitationsEnabled()) throw new CommandException("message.mchjong.invite_unavailable");
        int now = server.getTickCounter();
        pending.values().removeIf(invite -> now - invite.created() >= 1200);
        sent.values().removeIf(tick -> now - tick >= 100);
        if (operation.equals("invite")) {
            EntityPlayerMP target;
            try { target = server.getPlayerList().getPlayerByUUID(UUID.fromString(argument)); }
            catch (IllegalArgumentException ignored) { target = server.getPlayerList().getPlayerByUsername(argument); }
            invite(player, target, now, policy.invitationTeleport());
            return;
        }
        UUID id;
        try { id = UUID.fromString(argument); }
        catch (IllegalArgumentException e) { throw new CommandException("message.mchjong.invite_expired"); }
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
        if (sender == null || sender.dimension != invite.dimension() || !sender.world.isBlockLoaded(invite.pos())
                || !(sender.world.getTileEntity(invite.pos()) instanceof TableEntity table) || table.isInvalid()
                || !TableSeats.isSeated(sender, table) || table.session() == null || !table.session().lobby()
                || table.session().viewerSeat(sender.getUniqueID()) < 0 || !table.session().tableId().equals(invite.table())) {
            pending.remove(id);
            throw new CommandException("message.mchjong.invite_expired");
        }
        if (!player.isEntityAlive() || player.isSpectator() || player.isRiding() || player.openContainer != player.inventoryContainer
                || table.session().full() || table.session().removedPlayer(player.getUniqueID())
                || TableEntity.memberTable(server, player.getUniqueID()) != null)
            throw new CommandException("message.mchjong.invite_unavailable");
        if (player.dimension != invite.dimension() || player.getDistanceSqToCenter(invite.pos()) > 36) {
            if (!invite.teleportOffered() || !policy.invitationTeleport())
                throw new CommandException("message.mchjong.invite_approach");
            if (!travel(player, table)) throw new CommandException("message.mchjong.invite_unavailable");
            pending.remove(id);
            player.sendMessage(new TextComponentTranslation("message.mchjong.invite_arrived"));
            return;
        }
        int nearest = TableSeats.nearest(player, table.getPos());
        for (int offset = 0; offset < 4; offset++) {
            int seat = (nearest + offset) % 4;
            if (!TableSeats.available(table, seat) || !TableSeats.sit(player, table, seat)) continue;
            pending.remove(id);
            sender.sendMessage(new TextComponentTranslation("message.mchjong.invite_joined", player.getName()));
            return;
        }
        throw new CommandException("message.mchjong.invite_unavailable");
    }

    private void invite(EntityPlayerMP sender, EntityPlayerMP target, int now, boolean teleport) throws CommandException {
        var table = TableCommands.room(sender);
        if (target == null || target == sender || target.isSpectator() || !table.session().lobby())
            throw new CommandException("message.mchjong.invite_unavailable");
        var session = table.session();
        UUID from = sender.getUniqueID(), to = target.getUniqueID();
        if (session.full() || session.seatOf(to) >= 0 || session.removedPlayer(to))
            throw new CommandException("message.mchjong.invite_unavailable");
        if (sent.containsKey(from) || pending.size() >= 1024) throw new CommandException("message.mchjong.invite_cooldown");
        pending.values().removeIf(old -> old.sender().equals(from) && old.recipient().equals(to));
        var pos = table.getPos();
        UUID token = UUID.randomUUID();
        pending.put(token, new Invite(from, to, session.tableId(), sender.dimension, pos, now, teleport));
        sent.put(from, now);
        target.sendMessage(new TextComponentTranslation("message.mchjong.invitation", sender.getName(),
            pos.getX(), pos.getY(), pos.getZ(), sender.world.provider.getDimensionType().getName())
            .appendText(" ").appendSibling(new TextComponentTranslation(teleport
                ? "message.mchjong.invite_teleport_enabled" : "message.mchjong.invite_teleport_disabled"))
            .appendText(" ").appendSibling(link(token, true)).appendText(" ").appendSibling(link(token, false)));
        sender.sendMessage(new TextComponentTranslation("message.mchjong.invite_sent", target.getName()));
    }

    // A remote acceptance only grants travel. The player must still take a seat in person.
    private static boolean travel(EntityPlayerMP player, TableEntity table) {
        var level = (WorldServer) table.getWorld();
        int dimension = level.provider.getDimension();
        int nearest = TableSeats.nearest(player, table.getPos());
        for (int offset = 0; offset < 4; offset++) {
            int seat = (nearest + offset) % 4;
            if (!TableSeats.available(table, seat)) continue;
            var side = TableSeats.side(seat);
            var outward = TableSeats.stool(table.getPos(), seat).offset(side);
            for (var pos : new BlockPos[]{outward, outward.up(), outward.offset(side.rotateY()), outward.offset(side.rotateYCCW())}) {
                if (!safeArrival(level, pos, player)) continue;
                double x = pos.getX() + .5, y = pos.getY(), z = pos.getZ() + .5;
                float yaw = TableSeats.yaw(seat);
                if (player.dimension != dimension) {
                    player.changeDimension(dimension, (target, entity, angle) -> entity.setLocationAndAngles(x, y, z, yaw, 0));
                    if (player.world != level) return false; // Forge travel event was cancelled
                }
                player.connection.setPlayerLocation(x, y, z, yaw, 0);
                player.motionX = player.motionY = player.motionZ = 0;
                player.velocityChanged = true;
                player.fallDistance = 0;
                return true;
            }
        }
        return false;
    }

    private static boolean safeArrival(WorldServer level, BlockPos pos, EntityPlayerMP player) {
        if (pos.getY() < 1 || pos.getY() + 1 >= level.getActualHeight()
                || !level.isAreaLoaded(pos, 1, false) || !level.isSideSolid(pos.down(), EnumFacing.UP)
                || !level.isAirBlock(pos) || !level.isAirBlock(pos.up())) return false;
        var floor = level.getBlockState(pos.down()).getBlock();
        if (floor == Blocks.MAGMA || floor == Blocks.CACTUS) return false;
        var box = player.getEntityBoundingBox().offset(pos.getX() + .5 - player.posX,
            pos.getY() - player.posY, pos.getZ() + .5 - player.posZ);
        var border = level.getWorldBorder();
        return box.minX >= border.minX() && box.maxX <= border.maxX() && box.minZ >= border.minZ()
            && box.maxZ <= border.maxZ() && level.getCollisionBoxes(player, box).isEmpty()
            && level.checkNoEntityCollision(box, player) && !level.containsAnyLiquid(box) && !level.isFlammableWithin(box);
    }

    private static ITextComponent link(UUID token, boolean accept) {
        var label = new TextComponentTranslation(accept ? "ui.mchjong.invite_accept" : "ui.mchjong.invite_decline");
        label.getStyle().setColor(accept ? TextFormatting.GREEN : TextFormatting.RED).setUnderlined(true)
            .setClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/mchjong " + (accept ? "accept " : "decline ") + token));
        return label;
    }
}
