package top.skyeyefast.mchjong.legacy;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.inventory.Container;
import net.minecraft.item.ItemStack;

public final class TableContainer extends Container {
    private final TableEntity table;
    private final EntityPlayer player;
    private long revision = -1;
    private boolean calculator;

    TableContainer(TableEntity table, EntityPlayer player) {
        this.table = table;
        this.player = player;
    }

    boolean belongsTo(TableEntity other) { return table == other; }

    boolean inLobby() { return canInteractWith(player) && table.session().lobby(); }
    TableEntity table() { return table; }

    @Override
    public boolean canInteractWith(EntityPlayer user) {
        return player == user && user.isEntityAlive() && !user.isSpectator() && !table.isInvalid()
            && user.world == table.getWorld() && user.getDistanceSq(table.getPos()) <= 64
            && user.world.getTileEntity(table.getPos()) == table
            && (user.world.isRemote || table.session() != null && table.session().viewerSeat(user.getUniqueID()) >= 0);
    }

    @Override
    public void detectAndSendChanges() {
        if (player instanceof EntityPlayerMP server && player.openContainer == this && canInteractWith(player)) {
            var session = table.session();
            boolean carrying = player.inventory.mainInventory.stream().anyMatch(s -> s.getItem() == MchjongLegacy.CALCULATOR)
                || player.getHeldItemOffhand().getItem() == MchjongLegacy.CALCULATOR;
            if (revision == session.revision() && calculator == carrying) return;
            calculator = carrying;
            revision = session.revision();
            TableNetwork.send(server, windowId, table.snapshot(player.getUniqueID(), carrying));
        }
    }

    void choose(EntityPlayerMP sender, TableNetwork.Choice request) {
        if (windowId != request.window || !canInteractWith(sender)) return;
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
        if (!user.world.isRemote) table.leave(user.getUniqueID());
    }

    @Override public ItemStack transferStackInSlot(EntityPlayer user, int index) { return ItemStack.EMPTY; }
}
