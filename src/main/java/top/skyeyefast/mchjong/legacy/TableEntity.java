package top.skyeyefast.mchjong.legacy;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.HashMap;
import java.util.UUID;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.ITickable;
import net.minecraft.util.text.TextComponentTranslation;
import top.skyeyefast.mchjong.engine.*;

public final class TableEntity extends TileEntity implements ITickable {
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final WorldPolicy POLICY = new WorldPolicy(false, false, false, 0, false, true, false, false, null);
    private TableSession session;

    public TableSession session() { return session; }

    boolean join(EntityPlayer player) {
        if (session == null) {
            session = VariantDefinitions.createDefaultSession(UUID.randomUUID(), RANDOM.nextLong());
            session.configureWorld(POLICY);
            session.configureEquipment(false, session.requiredTiles());
        }
        UUID id = player.getUniqueID();
        int seat = session.seatOf(id);
        if (seat < 0) {
            seat = 0;
            while (seat < session.capacity() && session.occupied(seat)) seat++;
        }
        if (!session.join(id, player.getName(), seat)) {
            player.sendStatusMessage(new TextComponentTranslation("legacy.mchjong.unavailable"), true);
            return false;
        }
        markDirty();
        return true;
    }

    void leave(UUID id) {
        if (session == null) return;
        session.unseat(id, false);
        markDirty();
    }

    @Override
    public void update() {
        if (world.isRemote || session == null) return;
        if (session.lobby() && session.host() < 0) {
            session = null;
            markDirty();
            return;
        }
        long previous = session.revision();
        session.tick();
        if (session.revision() != previous) markDirty();
    }

    void choose(UUID actor, TableNetwork.Choice request) {
        if (session == null || !session.incarnation().equals(request.incarnation)
                || session.viewerSeat(actor) < 0) return;
        var id = session.tableId();
        long token = request.decision;
        int index = request.index;
        switch (request.kind) {
            case ROOM -> {
                if (!session.actRoom(actor, id, request.incarnation, token, index)) return;
                // A wind lottery moves the virtual seats while the same players keep their menus open.
                if (session.lobby() && session.seatingStage() == RoomSeating.Stage.POSITIONING) {
                    var seats = new HashMap<UUID, Integer>();
                    for (var member : session.participants()) {
                        if (member.id() == null || member.bot()) continue;
                        var player = world.getPlayerEntityByUUID(member.id());
                        if (player != null && player.openContainer instanceof TableContainer container
                                && container.belongsTo(this)) seats.put(member.id(), session.seatOf(member.id()));
                    }
                    session.synchronizeSeats(seats);
                }
            }
            case VARIANT -> {
                var variants = MahjongVariant.values();
                if (index < 0 || index >= variants.size()) return;
                var replacement = session.selectVariant(actor, request.incarnation, token, variants.get(index));
                if (replacement == null) return;
                replacement.configureEquipment(false, replacement.requiredTiles());
                session = replacement;
            }
            case PLAY -> {
                if (session.lobby()) return;
                if (session instanceof RiichiSession riichi) {
                    riichi.game().act(actor, token, index);
                } else {
                    session.act(actor, id, request.incarnation, token, index);
                }
            }
            case NEXT -> session.confirmNextHand(actor, id, request.incarnation, token);
            case EXIT -> {
                if (session.decision() == token) session.requestExit(actor);
            }
            case AGREE, DECLINE -> session.answerExit(actor, token, request.kind == TableNetwork.Kind.AGREE);
        }
        markDirty();
    }

    @Override
    public NBTTagCompound writeToNBT(NBTTagCompound tag) {
        super.writeToNBT(tag);
        if (session != null) {
            tag.setByteArray("Session", TableSessionCodec.save(session).getBytes(StandardCharsets.UTF_8));
        }
        return tag;
    }

    @Override
    public void readFromNBT(NBTTagCompound tag) {
        super.readFromNBT(tag);
        session = tag.hasKey("Session", 7)
            ? TableSessionCodec.restore(new String(tag.getByteArray("Session"), StandardCharsets.UTF_8)) : null;
        if (session != null) session.configureWorld(POLICY);
    }

    // Chunk tracking must never send the private session, even to seated players.
    @Override public NBTTagCompound getUpdateTag() { return super.writeToNBT(new NBTTagCompound()); }
    @Override public boolean restrictNBTCopy() { return true; }
}
