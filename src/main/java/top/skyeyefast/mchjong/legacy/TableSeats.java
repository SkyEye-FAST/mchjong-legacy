package top.skyeyefast.mchjong.legacy;

import io.netty.buffer.ByteBuf;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.passive.EntityTameable;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraftforge.fml.common.network.simpleimpl.IMessage;
import net.minecraftforge.fml.common.network.simpleimpl.MessageContext;
import net.minecraftforge.fml.common.network.simpleimpl.SimpleNetworkWrapper;

/** Physical sides are south, east, north, west, independent of the current seat winds. */
public final class TableSeats {
    private static final EnumFacing[] SIDES = {EnumFacing.SOUTH, EnumFacing.EAST, EnumFacing.NORTH, EnumFacing.WEST};
    private static final String[] WINDS = {"east", "south", "west", "north"};
    private static SimpleNetworkWrapper channel;

    private TableSeats() {}

    static EnumFacing side(int seat) { return SIDES[seat]; }
    static float yaw(int seat) { return TableGeometry.yaw(seat); }

    public static BlockPos stool(BlockPos center, int seat) {
        return center.offset(side(seat), (int) TableGeometry.STOOL_DISTANCE);
    }

    static BlockPos center(BlockPos stool, int seat) {
        return stool.offset(side(seat).getOpposite(), (int) TableGeometry.STOOL_DISTANCE);
    }

    static int nearest(EntityPlayer player, BlockPos center) {
        return nearest(player.posX - center.getX() - .5, player.posZ - center.getZ() - .5);
    }

    static int nearest(double x, double z) {
        return Math.abs(x) > Math.abs(z) ? x > 0 ? 1 : 3 : z >= 0 ? 0 : 2;
    }

    static boolean placed(TableEntity table, int seat) {
        var pos = stool(table.getPos(), seat);
        var world = table.getWorld();
        return world.isBlockLoaded(pos) && world.getBlockState(pos).getBlock() == StoolBlock.BLOCK;
    }

    /** Old worlds have one-block tables without stools. Keep their container-backed seats usable. */
    public static boolean physical(TableEntity table) {
        for (int i = 0; i < 4; i++) if (placed(table, i)) return true;
        return false;
    }

    public static boolean available(TableEntity table, int seat) {
        var room = table.session();
        if (seat < 0 || seat >= (room == null ? 4 : room.capacity()) || room != null && room.occupied(seat)) return false;
        return !physical(table) || placed(table, seat) && !occupied(table, seat, false);
    }

    private static boolean occupied(TableEntity table, int seat, boolean reassigning) {
        var box = new AxisAlignedBB(stool(table.getPos(), seat)).grow(.1);
        for (var other : table.getWorld().getEntitiesWithinAABB(SeatEntity.class, box)) {
            if (!other.isDead && other.isBeingRidden() && (!reassigning || !other.tablePos().equals(table.getPos())))
                return true;
        }
        return false;
    }

    static boolean mounted(Entity rider, TableEntity table) {
        return rider.world == table.getWorld() && rider.getRidingEntity() instanceof SeatEntity mount
            && !mount.isDead && mount.tablePos().equals(table.getPos()) && mount.hasRider(rider)
            && table.session() != null && table.session().seatOf(rider.getUniqueID()) == mount.seat()
            && placed(table, mount.seat());
    }

    static boolean isSeated(EntityPlayer player, TableEntity table) {
        if (player.world != table.getWorld() || !player.isEntityAlive() || player.isSpectator() || table.isInvalid()) return false;
        if (mounted(player, table)) return true;
        boolean open = player.openContainer instanceof TableContainer container && container.belongsTo(table) && !container.physical()
            || player.openContainer instanceof PointStickContainer sticks && sticks.belongsTo(table) && sticks.holdsSeat();
        return open && !physical(table) && player.getDistanceSqToCenter(table.getPos()) <= 64;
    }

    static void open(EntityPlayer player, TableEntity table) {
        open(player, table, TableNetwork.PLAY_TABLE);
    }

    static void viewLobby(EntityPlayer player, TableEntity table) {
        var world = table.getWorld();
        var pos = table.getPos();
        if (world.isRemote || player.world != world || !player.isEntityAlive() || player.isSpectator()
            || table.isInvalid() || !world.isBlockLoaded(pos) || world.getTileEntity(pos) != table
            || player.getDistanceSqToCenter(pos) > 64) return;
        if (table.corrupt()) {
            player.sendMessage(new TextComponentTranslation("message.mchjong.corrupt"));
            return;
        }
        table.ensureLobbySession();
        if (table.session() != null && table.session().lobby()) {
            player.openGui(MchjongLegacy.INSTANCE, TableNetwork.VIEW_LOBBY, world, pos.getX(), pos.getY(), pos.getZ());
        }
    }

    private static void open(EntityPlayer player, TableEntity table, int guiId) {
        if (table.corrupt()) {
            player.sendMessage(new TextComponentTranslation("message.mchjong.corrupt"));
            return;
        }
        if (!physical(table)) {
            sit(player, table, -1, guiId);
            return;
        }
        int assigned = table.session() == null ? -1 : table.session().seatOf(player.getUniqueID());
        if (assigned >= 0) {
            sit(player, table, assigned, guiId);
            return;
        }
        if (table.session() != null && table.session().removedPlayer(player.getUniqueID())) {
            fail(player, "room_removed");
            return;
        }
        int nearest = nearest(player, table.getPos());
        for (int i = 0; i < 4; i++) {
            int seat = (nearest + i) % 4;
            if (available(table, seat)) {
                sit(player, table, seat, guiId);
                return;
            }
        }
        fail(player, "occupied");
    }

    static boolean sit(EntityPlayer player, TableEntity table, int seat) {
        return sit(player, table, seat, TableNetwork.PLAY_TABLE);
    }

    private static boolean sit(EntityPlayer player, TableEntity table, int seat, int guiId) {
        var world = table.getWorld();
        var pos = table.getPos();
        if (world.isRemote || player.world != world || !player.isEntityAlive() || player.isSpectator()
                || table.isInvalid() || !world.isBlockLoaded(pos) || world.getTileEntity(pos) != table
                || player.getDistanceSqToCenter(pos) > 64) return false;
        if (table.corrupt()) {
            player.sendMessage(new TextComponentTranslation("message.mchjong.corrupt"));
            return false;
        }
        var room = table.session();
        if (player.isRiding() && !mounted(player, table)) return false;
        if (seat >= (room == null ? 4 : room.capacity()) || seat < -1) return fail(player, "inactive_seat");
        int assigned = room == null ? -1 : room.seatOf(player.getUniqueID());
        if (seat >= 0 && (assigned >= 0 && assigned != seat || assigned < 0 && room != null && room.occupied(seat)))
            return fail(player, "occupied");
        SeatEntity mount = null;
        if (physical(table) && !mounted(player, table)) {
            if (seat < 0 || !placed(table, seat)) return fail(player, "missing_stool");
            if (occupied(table, seat, false)) return fail(player, "occupied");
            mount = SeatEntity.mount(player, table, seat);
            if (mount == null) return false;
        }
        if (!table.join(player, seat)) {
            if (mount != null) mount.retire();
            return false;
        }
        if (!(player.openContainer instanceof TableContainer container && container.belongsTo(table)))
            player.openGui(MchjongLegacy.INSTANCE, guiId, world, pos.getX(), pos.getY(), pos.getZ());
        return true;
    }

    private static boolean fail(EntityPlayer player, String key) {
        player.sendStatusMessage(new TextComponentTranslation("message.mchjong." + key), true);
        return false;
    }

    public static boolean joinCompanion(EntityTameable maid, TableEntity table, int seat) {
        var room = table.session();
        if (room == null || maid.world != table.getWorld() || maid.isRiding() || !maid.isEntityAlive()
                || !room.canAddCompanion(maid.getOwnerId(), maid.getUniqueID()) || !available(table, seat)) return false;
        SeatEntity mount = null;
        if (physical(table)) {
            mount = SeatEntity.mount(maid, table, seat);
            if (mount == null) return false;
        }
        String maidName = maid.hasCustomName() ? maid.getCustomNameTag()
            : "entity." + net.minecraft.entity.EntityList.getEntityString(maid) + ".name";
        if (room.joinEntityBot(maid.getOwnerId(), maid.getUniqueID(), maidName, seat)) {
            table.markDirty();
            return true;
        }
        if (mount != null) mount.retire();
        return false;
    }

    /** Move vehicles in place so a wind-draw permutation does not count as leaving the room. */
    static void reassign(TableEntity table) {
        var bounds = new AxisAlignedBB(table.getPos()).grow(4);
        for (var mount : table.getWorld().getEntitiesWithinAABB(SeatEntity.class, bounds)) {
            if (mount.isDead || !mount.tablePos().equals(table.getPos()) || !mount.isBeingRidden()) continue;
            if (!(mount.getPassengers().getFirst() instanceof EntityLivingBase rider) || !mount.hasRider(rider)) continue;
            int assigned = table.session().seatOf(rider.getUniqueID());
            if (assigned == mount.seat()) continue;
            if (assigned >= 0 && mount.autoSeat && placed(table, assigned) && !occupied(table, assigned, true)) {
                mount.position(table.getPos(), assigned, rider);
            } else {
                mount.retire();
                if (assigned >= 0 && rider instanceof EntityPlayer player) {
                    var target = stool(table.getPos(), assigned);
                    player.sendMessage(new TextComponentTranslation("message.mchjong.assigned_seat",
                        new TextComponentTranslation("wind.mchjong." + WINDS[assigned]),
                        target.getX(), target.getY(), target.getZ()));
                }
            }
        }
    }

    static void register(SimpleNetworkWrapper network, int id) {
        channel = network;
        network.registerMessage((Preference message, MessageContext context) -> {
            EntityPlayerMP sender = context.getServerHandler().player;
            sender.getServerWorld().addScheduledTask(() -> {
                if (sender.getRidingEntity() instanceof SeatEntity seat && seat.getEntityId() == message.mount
                        && seat.hasRider(sender)) seat.autoSeat = message.automatic;
            });
            return null;
        }, Preference.class, id, net.minecraftforge.fml.relauncher.Side.SERVER);
    }

    static void preference(SeatEntity mount, boolean automatic) {
        var message = new Preference();
        message.mount = mount.getEntityId();
        message.automatic = automatic;
        channel.sendToServer(message);
    }

    /** A client may opt out only for its current mount. It cannot choose a seat or move anyone. */
    public static final class Preference implements IMessage {
        private int mount;
        private boolean automatic;

        @Override public void fromBytes(ByteBuf buffer) {
            mount = buffer.readInt();
            automatic = buffer.readBoolean();
        }

        @Override public void toBytes(ByteBuf buffer) {
            buffer.writeInt(mount);
            buffer.writeBoolean(automatic);
        }
    }
}
