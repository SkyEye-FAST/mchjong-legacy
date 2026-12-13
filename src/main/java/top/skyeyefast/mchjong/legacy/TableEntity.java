package top.skyeyefast.mchjong.legacy;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.HashMap;
import java.util.UUID;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.ITickable;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraft.world.WorldServer;
import net.minecraftforge.fml.common.Loader;
import net.minecraftforge.items.ItemStackHandler;
import top.skyeyefast.mchjong.engine.*;
import top.skyeyefast.mchjong.legacy.compat.MaidSeats;

public final class TableEntity extends TileEntity implements ITickable {
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final WorldPolicy POLICY = new WorldPolicy(true, false, false, 0, true, true,
        Loader.isModLoaded("touhou_little_maid"), true, null);
    private TableSession session;
    private PaymentDrawers drawers;
    private long retryArchive;
    final ItemStackHandler equipment = new ItemStackHandler(4) {
        @Override public int getSlotLimit(int slot) { return 1; }
        @Override public boolean isItemValid(int slot, ItemStack stack) {
            return stack.getItem() == (slot == 0 ? MchjongLegacy.BOX : MchjongLegacy.DICE);
        }
        @Override protected void onContentsChanged(int slot) {
            if (world != null && !world.isRemote) markDirty();
        }
    };

    public boolean canEquip() { return getBlockType() == MchjongLegacy.MANUAL && session == null; }

    public boolean hasSupplies(int dice) {
        if (equipment.getStackInSlot(0).getItem() != MchjongLegacy.BOX) return false;
        for (int slot = 1; slot < equipment.getSlots(); slot++) {
            if (equipment.getStackInSlot(slot).getItem() == MchjongLegacy.DICE) dice--;
        }
        return dice <= 0;
    }

    public TableSession session() { return session; }

    @Override public net.minecraft.util.math.AxisAlignedBB getRenderBoundingBox() {
        return new net.minecraft.util.math.AxisAlignedBB(getPos()).grow(1, .25, 1);
    }

    TableView snapshot(UUID actor, boolean calculator) {
        return TableView.of(session, actor, drawers == null ? null : drawers.view(), calculator);
    }

    private void syncDrawers() {
        if (session instanceof FreePlaySession free && !free.lobby()) {
            if (drawers == null) drawers = new PaymentDrawers(free, new int[0]);
        } else drawers = null;
    }

    boolean join(EntityPlayer player) {
        if (session == null) {
            if (getBlockType() == MchjongLegacy.MANUAL && !hasSupplies(2)) return false;
            session = VariantDefinitions.createDefaultSession(UUID.randomUUID(), RANDOM.nextLong());
            session.configureWorld(POLICY);
            session.configureEquipment(getBlockType() == MchjongLegacy.MANUAL, session.requiredTiles());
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
        if (world.getTotalWorldTime() >= retryArchive) flushReplays();
        if (session.lobby() && session.host() < 0 && session.pendingReplays().isEmpty()) {
            session = null;
            markDirty();
            return;
        }
        long previous = session.revision();
        if (world.getTotalWorldTime() % 20 == 0) {
            for (var member : session.participants()) {
                if (!member.entityBot()) continue;
                var maid = ((WorldServer) world).getEntityFromUuid(member.id());
                if (!MaidSeats.present(maid, pos)) session.leaveEntityBot(member.id());
                else if (session.viewerSeat(member.id()) < 0) session.join(member.id(), member.name(), session.seatOf(member.id()));
            }
        }
        var before = session.seatingStage();
        session.tick();
        syncDrawers();
        if (before == RoomSeating.Stage.DRAWING && session.seatingStage() == RoomSeating.Stage.POSITIONING)
            synchronizeSeats();
        if (session.revision() != previous) markDirty();
    }

    void flushReplays() {
        if (session == null) return;
        for (var match : session.pendingReplays()) {
            if (!MchjongLegacy.replays.archive(match)) {
                retryArchive = world.getTotalWorldTime() + 1200;
                markDirty();
                return;
            }
            session.acknowledgeReplay(match.id());
            markDirty();
        }
    }

    // The engine reassigns seats after the lottery and resets live presence when the variant changes.
    private void synchronizeSeats() {
        var seats = new HashMap<UUID, Integer>();
        for (var member : session.participants()) {
            if (member.entityBot()) {
                if (MaidSeats.present(((WorldServer) world).getEntityFromUuid(member.id()), pos))
                    seats.put(member.id(), session.seatOf(member.id()));
                continue;
            }
            if (member.id() == null || member.bot()) continue;
            var player = world.getPlayerEntityByUUID(member.id());
            if (player != null && player.openContainer instanceof TableContainer container
                    && container.belongsTo(this)) seats.put(member.id(), session.seatOf(member.id()));
        }
        session.synchronizeSeats(seats);
    }

    void choose(UUID actor, TableNetwork.Choice request) {
        if (session == null || !session.incarnation().equals(request.incarnation)
                || session.viewerSeat(actor) < 0) return;
        var id = session.tableId();
        long token = request.decision;
        int index = request.index;
        switch (request.kind) {
            case ROOM -> {
                var before = session.seatingStage();
                if (!session.actRoom(actor, id, request.incarnation, token, index)) return;
                if (before != RoomSeating.Stage.POSITIONING && session.seatingStage() == RoomSeating.Stage.POSITIONING)
                    synchronizeSeats();
            }
            case VARIANT -> {
                if (!session.pendingReplays().isEmpty()) return;
                var variants = MahjongVariant.values();
                if (index < 0 || index >= variants.size()) return;
                var replacement = session.selectVariant(actor, request.incarnation, token, variants.get(index));
                if (replacement == null) return;
                if (session.manual() && !hasSupplies(replacement.diceCount())) {
                    var player = world.getPlayerEntityByUUID(actor);
                    if (player != null) player.sendStatusMessage(new TextComponentTranslation("legacy.mchjong.need_dice",
                        replacement.diceCount()), false);
                    return;
                }
                replacement.configureEquipment(session.manual(), replacement.requiredTiles());
                session = replacement;
                synchronizeSeats();
            }
            case INVITE -> {
                if (!session.allowsCompanionPlayers() || session.decision() != token || !session.lobby()
                        || session.seatingStage() != RoomSeating.Stage.GATHERING) return;
                if (!MaidSeats.invite((WorldServer) world, pos, session, actor)) {
                    var player = world.getPlayerEntityByUUID(actor);
                    if (player != null) player.sendMessage(new TextComponentTranslation("legacy.mchjong.no_maid"));
                }
            }
            case CLOCK -> {
                if (session.decision() != token || index < 0 || index > 600 || request.arguments.size() != 1) return;
                int move = request.arguments.getFirst();
                if (move < 1 || move > 120 || !session.configureClock(actor, new TimeControl(index, move))) return;
            }
            case MANUAL_TIMEOUT -> {
                if (index < 0 || index > 1 || !session.configureManualTimeout(actor, token, index == 1)) return;
            }
            case VISIBILITY -> {
                var values = PlayerHandVisibility.values();
                if (!(session instanceof RiichiSession s) || index < 0 || index >= values.length
                        || !s.configureHandVisibility(actor, token, values[index])) return;
            }
            case OPEN_HANDS -> {
                if (!(session instanceof RiichiSession s) || index < 0 || index > 1
                        || !s.configureOpenHands(actor, token, index == 1)) return;
            }
            case HINTS -> {
                if (index < 0 || index > 1 || !session.configureConvenienceHints(actor, token, index == 1)) return;
            }
            case RULES -> {
                if (!new MatchRules(session.variant(), index, request.arguments).apply(session, actor, token)) return;
            }
            case PROFILE -> {
                if (!(session instanceof FreePlaySession free)) return;
                var profiles = VariantDefinitions.freePlayProfiles();
                if (index < 0 || index >= profiles.size()) return;
                var profile = profiles.get(index);
                if (free.manual() && !hasSupplies(profile.dice())) return;
                if (!free.configureRules(actor, token, new FreePlayRules(profile.id()))) return;
                free.configureEquipment(free.manual(), free.requiredTiles());
            }
            case FREE_PLAY -> {
                if (!(session instanceof FreePlaySession free)) return;
                var actions = FreePlayAction.Type.values();
                if (index < 0 || index >= actions.length) return;
                if (!free.act(actor, id, request.incarnation, token, new FreePlayAction(actions[index], request.arguments)))
                    return;
            }
            case PAYMENT -> {
                if (!(session instanceof FreePlaySession free) || drawers == null || free.lobby()
                        || request.arguments.size() != 2) return;
                var view = free.view(actor);
                if (view.paused() || view.table().dealWaitTicks() != 0 || view.table().proposal() != null) return;
                if (!drawers.transfer(free, free.viewerSeat(actor), token, index,
                        request.arguments.get(0), request.arguments.get(1))) return;
            }
            case PLAY -> {
                if (session.lobby() || session instanceof FreePlaySession) return;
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
        syncDrawers();
        markDirty();
    }

    @Override
    public NBTTagCompound writeToNBT(NBTTagCompound tag) {
        super.writeToNBT(tag);
        tag.setTag("Equipment", equipment.serializeNBT());
        if (drawers != null) tag.setIntArray("Drawers", drawers.save());
        if (session != null) {
            tag.setByteArray("Session", TableSessionCodec.save(session).getBytes(StandardCharsets.UTF_8));
        }
        return tag;
    }

    @Override
    public void readFromNBT(NBTTagCompound tag) {
        super.readFromNBT(tag);
        if (tag.hasKey("Equipment", 10)) equipment.deserializeNBT(tag.getCompoundTag("Equipment"));
        session = tag.hasKey("Session", 7)
            ? TableSessionCodec.restore(new String(tag.getByteArray("Session"), StandardCharsets.UTF_8)) : null;
        if (session != null) session.configureWorld(POLICY);
        drawers = session instanceof FreePlaySession free && !free.lobby()
            ? new PaymentDrawers(free, tag.getIntArray("Drawers")) : null;
    }

    // Chunk tracking must never send the private session, even to seated players.
    @Override public NBTTagCompound getUpdateTag() { return super.writeToNBT(new NBTTagCompound()); }
    @Override public boolean restrictNBTCopy() { return true; }
}
