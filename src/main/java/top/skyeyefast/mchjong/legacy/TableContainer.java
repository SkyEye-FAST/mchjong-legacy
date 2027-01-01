package top.skyeyefast.mchjong.legacy;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.inventory.Container;
import net.minecraft.item.ItemStack;

public final class TableContainer extends Container {
    private final TableEntity table;
    private final EntityPlayer player;
    private final boolean physical;
    private final boolean readOnly;
    private boolean seatHandedOver;
    private long revision = -1;
    private long paymentRevision = -1;
    private long equipmentRevision = -1;
    private boolean calculator;
    private BotServiceState lastBotState;
    private LegacyWorldSettings.Policy lastPolicy;
    private boolean lastCanEditWorld;

    TableContainer(TableEntity table, EntityPlayer player) {
        this(table, player, false);
    }

    TableContainer(TableEntity table, EntityPlayer player, boolean readOnly) {
        this.table = table;
        this.player = player;
        this.readOnly = readOnly;
        physical = !readOnly && !player.world.isRemote && TableSeats.mounted(player, table);
    }

    boolean belongsTo(TableEntity other) { return table == other; }
    boolean physical() { return physical; }
    boolean readOnly() { return readOnly; }

    /** Passes a seat that exists only through this open container to the drawer screen replacing it. */
    boolean handOverSeat() { return seatHandedOver = !physical && !readOnly; }

    boolean inLobby() { return canInteractWith(player) && table.session().lobby(); }
    TableEntity table() { return table; }

    @Override
    public boolean canInteractWith(EntityPlayer user) {
        if (player != user || !user.isEntityAlive() || user.isSpectator() || table.isInvalid()
            || user.world != table.getWorld() || user.getDistanceSq(table.getPos()) > 64
            || user.world.getTileEntity(table.getPos()) != table) return false;
        if (user.world.isRemote) return true;
        if (readOnly) return table.session() != null && table.session().lobby();
        return table.session() != null && table.session().viewerSeat(user.getUniqueID()) >= 0
            && TableSeats.isSeated(user, table);
    }

    @Override
    public void detectAndSendChanges() {
        if (player instanceof EntityPlayerMP server && player.openContainer == this && canInteractWith(player)) {
            var session = table.session();
            LegacyAwards.sendIfChanged(server);
            boolean carrying = player.inventory.mainInventory.stream().anyMatch(s -> s.getItem() == MchjongLegacy.CALCULATOR)
                || player.getHeldItemOffhand().getItem() == MchjongLegacy.CALCULATOR;
            var bots = table.bots.state(session);
            var policy = LegacyWorldSettings.of(server.getServerWorld().getMinecraftServer()).policy();
            boolean canEditWorld = server.canUseCommand(2, "mchjong");
            if (revision == session.revision() && paymentRevision == table.drawerRevision()
                    && equipmentRevision == table.equipmentRevision()
                    && calculator == carrying && java.util.Objects.equals(lastBotState, bots)
                    && policy == lastPolicy && canEditWorld == lastCanEditWorld) return;
            lastPolicy = policy;
            lastCanEditWorld = canEditWorld;
            paymentRevision = table.drawerRevision();
            equipmentRevision = table.equipmentRevision();
            lastBotState = bots;
            calculator = carrying;
            revision = session.revision();
            TableNetwork.send(server, windowId, table.snapshot(player.getUniqueID(), carrying, policy, canEditWorld));
        }
    }

    void submitAwards(EntityPlayerMP sender, AwardNetwork.Proposal request) {
        if (readOnly || windowId != request.window || !canInteractWith(sender)) return;
        table.proposeRules(sender.getUniqueID(), request);
        revision = -1; // Acknowledge rejected and stale requests, too.
    }

    void choose(EntityPlayerMP sender, TableNetwork.Choice request) {
        if (readOnly || windowId != request.window || !canInteractWith(sender)) return;
        if (request.kind == TableNetwork.Kind.STATISTICS) {
            if (table.session().incarnation().equals(request.incarnation)) MchjongLegacy.replays.profile(sender, this);
            return;
        }
        table.choose(sender.getUniqueID(), request);
        // Also acknowledge rejected drafts, which leave the engine revision unchanged.
        if (request.kind == TableNetwork.Kind.RULES) revision = -1;
    }

    @Override
    public void onContainerClosed(EntityPlayer user) {
        super.onContainerClosed(user);
        if (!user.world.isRemote) BotAdvice.cancel(user.getUniqueID());
        // Closing the GUI is not standing up. A real mount owns the seated presence until dismount.
        if (!user.world.isRemote && !physical && !readOnly && !seatHandedOver) table.stoodUp(user.getUniqueID(), false);
    }

    @Override public ItemStack transferStackInSlot(EntityPlayer user, int index) { return ItemStack.EMPTY; }
}
