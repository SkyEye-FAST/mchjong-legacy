package top.skyeyefast.mchjong.legacy;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.NetworkManager;
import net.minecraft.network.play.server.SPacketUpdateTileEntity;
import net.minecraft.server.MinecraftServer;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumParticleTypes;
import net.minecraft.util.ITickable;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraft.world.WorldServer;
import net.minecraftforge.fml.common.Loader;
import top.skyeyefast.mchjong.engine.*;
import top.skyeyefast.mchjong.legacy.compat.MaidSeats;

public final class TableEntity extends TileEntity implements ITickable {
    private static final SecureRandom RANDOM = new SecureRandom();
    private TableSession session;
    final PublicTables publicTables = new PublicTables();
    private byte[] unreadableSession;
    private int[] unreadableDrawers;
    private String queuedDebugRig;
    private TableLeave.Pending leavePrompt;
    private TableSession preparedSession;
    private LegacyWorldSettings.Policy preparedPolicy;
    private long preparedRevision;
    private boolean preparedLobby;
    private PaymentDrawers drawers;
    private List<PreparationProblem> equipmentProblems = List.of();
    private int hintTicks;
    private final HashMap<UUID, Integer> hintedSeats = new HashMap<>();
    private final HashMap<UUID, Integer> seatHintEnds = new HashMap<>();
    private boolean observedHand, observedDeal;
    private UUID observedMatch;
    private boolean physicalMatch, verifyStock;

    long drawerRevision() { return drawers == null ? -1 : drawers.revision(); }
    private long retryArchive;
    final LegacyBots bots = new LegacyBots();
    final TableEquipment equipment = new TableEquipment(this);

    private long equipmentRevision;

    boolean corrupt() { return unreadableSession != null; }

    public boolean canEquip() { return unreadableSession == null && (session == null || session.lobby()); }

    boolean canEquip(EntityPlayer player) {
        return !player.isSpectator() && player.isEntityAlive() && canEquip()
            && (session == null || session.host() < 0 || session.seatOf(player.getUniqueID()) >= 0);
    }

    long equipmentRevision() { return equipmentRevision; }

    void equipmentChanged() {
        preparedRevision = -1;
        equipmentRevision++;
        markDirty();
    }

    private boolean paymentDrawersEnabled() {
        return session instanceof FreePlaySession || physicalMatch && (session.manual() || equipment.manualPayments());
    }

    boolean manualPayments() {
        return getBlockType() == MchjongLegacy.MANUAL || equipment.manualPayments() || session instanceof FreePlaySession;
    }

    public boolean equipmentReady() {
        if (session != null) {
            return equipmentProblems.isEmpty() && equipment.hasCloth() && equipment.activeBox() >= 0
                && (getBlockType() == MchjongLegacy.AUTOMATIC || !session.requiresGlassSet() || equipment.hasTileBag());
        }
        return equipment.readyForDefault();
    }

    void openStorage(EntityPlayer player) {
        if (world.isRemote || player.isSpectator()) return;
        if (unreadableSession != null) {
            player.sendMessage(new TextComponentTranslation("message.mchjong.corrupt"));
            return;
        }
        if (!canEquip()) {
            player.sendStatusMessage(new TextComponentTranslation("message.mchjong.equipment_locked"), true);
            return;
        }
        if (!canEquip(player)) {
            player.sendStatusMessage(new TextComponentTranslation("message.mchjong.equipment_members_only"), true);
            return;
        }
        for (var stack : equipment.drainLegacyDice()) give(player, stack);
        if (session != null && session.lobby()) configureEquipment(session);
        else equipment.refreshSelectionForGui();
        player.openGui(MchjongLegacy.INSTANCE, TableNetwork.EQUIPMENT, world, pos.getX(), pos.getY(), pos.getZ());
    }

    boolean useCloth(EntityPlayer player, net.minecraft.item.ItemStack stack) {
        if (stack.getItem() != Equipment.CLOTH) return false;
        if (world.isRemote || player.isSpectator()) return true;
        if (unreadableSession != null) {
            player.sendMessage(new TextComponentTranslation("message.mchjong.corrupt"));
            return true;
        }
        if (!canEquip()) {
            player.sendStatusMessage(new TextComponentTranslation("message.mchjong.equipment_locked"), true);
            return true;
        }
        if (!canEquip(player)) {
            player.sendStatusMessage(new TextComponentTranslation("message.mchjong.equipment_members_only"), true);
            return true;
        }
        var previous = equipment.installCloth(stack);
        if (!player.capabilities.isCreativeMode) stack.shrink(1);
        give(player, previous);
        if (session != null && session.lobby()) configureEquipment(session);
        return true;
    }

    boolean removeCloth(EntityPlayer player, net.minecraft.util.EnumFacing side) {
        if (!player.isSneaking() || !player.getHeldItemMainhand().isEmpty() || !player.getHeldItemOffhand().isEmpty()
            || player.isSpectator() || !canEquip() || side != net.minecraft.util.EnumFacing.UP) return false;
        if (world.isRemote) return true;
        if (!canEquip(player)) {
            player.sendStatusMessage(new TextComponentTranslation("message.mchjong.equipment_members_only"), true);
            return true;
        }
        var removed = equipment.removeCloth();
        if (removed.isEmpty()) return false;
        give(player, removed);
        if (session != null && session.lobby()) configureEquipment(session);
        return true;
    }

    private static void give(EntityPlayer player, net.minecraft.item.ItemStack stack) {
        if (!stack.isEmpty() && !player.inventory.addItemStackToInventory(stack)) player.dropItem(stack, false);
    }

    TableAppearance appearance() { return equipment.appearance(); }

    boolean configureEquipment(TableSession candidate) {
        boolean automatic = getBlockType() == MchjongLegacy.AUTOMATIC;
        var problems = equipment.prepareAll(candidate, automatic);
        if (candidate == session) equipmentProblems = problems;
        // Some rulesets report false for unchanged stock; check the resulting state, not the change flag.
        candidate.configureEquipment(!automatic, problems.isEmpty() ? candidate.requiredTiles() : List.of());
        return problems.isEmpty() && candidate.manual() == !automatic && candidate.equipped();
    }

    public int requiredDice() {
        return session != null ? session.diceCount() : equipment.hasTileBag() ? 0 : 2;
    }

    public boolean hasSupplies(int dice) {
        return equipmentReady();
    }

    public TableSession session() { return session; }

    // A player may still belong to a scored hand while away from its table.
    static TableEntity memberTable(MinecraftServer server, UUID id) {
        for (var level : server.worlds) {
            if (level == null) continue;
            for (var entity : level.loadedTileEntityList) {
                if (entity instanceof TableEntity table && !table.isInvalid() && table.session != null
                        && table.session.seatOf(id) >= 0 && level.isBlockLoaded(table.pos)
                        && level.getTileEntity(table.pos) == table) return table;
            }
        }
        return null;
    }

    private void applyWorldPolicy() {
        var level = (WorldServer) world;
        var policy = LegacyWorldSettings.of(level.getMinecraftServer()).policy();
        long previous = session.revision();
        session.configureDebug(TableDebugCommands.settings(level.getMinecraftServer()));
        bots.prepare(session);
        if (session.revision() != previous) markDirty();
        if (preparedSession == session && preparedPolicy == policy && preparedLobby == session.lobby()
                && (!preparedLobby || preparedRevision == session.revision())) return;
        if (preparedSession != session) MahjongAdvancements.observe(level, session);
        session.configureWorld(gamePolicy(policy));
        // A forced preset can change the number of seats and the required tile set.
        if (session.lobby()) configureEquipment(session);
        preparedSession = session;
        preparedPolicy = policy;
        preparedRevision = session.revision();
        preparedLobby = session.lobby();
        if (preparedRevision != previous) markDirty();
    }

    private static WorldPolicy gamePolicy(LegacyWorldSettings.Policy policy) {
        var rules = policy.gamePolicy();
        if (rules.allowCompanionPlayers() && !Loader.isModLoaded("touhou_little_maid"))
            rules = new WorldPolicy(rules.allowConvenienceHints(), rules.allowExperienceRewards(),
                rules.deductNegativeExperience(), rules.maxExperienceChange(), rules.replaysEnabled(),
                rules.allowBots(), false, rules.allowCustomRules(), rules.forcedPreset());
        return rules;
    }

    boolean queueDebugRig(String scenario) {
        if (unreadableSession != null) return false;
        if (session != null) return session.queueDebugRig(scenario);
        // An unused table has no room to retain the rig until a later start command.
        var empty = VariantDefinitions.createDefaultSession(UUID.randomUUID(), RANDOM.nextLong());
        empty.configureWorld(gamePolicy(LegacyWorldSettings.of(world.getMinecraftServer()).policy()));
        if (!empty.queueDebugRig(scenario)) return false;
        queuedDebugRig = scenario;
        return true;
    }

    void startDebugMatch(MahjongVariant variant, String preset, boolean botsOnly) throws net.minecraft.command.CommandException {
        if (unreadableSession != null) throw new net.minecraft.command.CommandException("message.mchjong.table_unavailable");
        if (session != null && !session.lobby() && !botsOnly) throw TableDebugCommands.error("start_lobby");
        var previous = session != null ? session
            : VariantDefinitions.createDefaultSession(UUID.randomUUID(), RANDOM.nextLong());
        if (session != null) {
            applyWorldPolicy();
            synchronizeSeats();
            flushExperience();
            flushReplays();
            if (session.hasPendingSideEffects()) throw TableDebugCommands.error("pending");
        }
        var server = world.getMinecraftServer();
        var policy = gamePolicy(LegacyWorldSettings.of(server).policy());
        var next = VariantDefinitions.createDebugSession(previous.tableId(), RANDOM.nextLong(), variant, preset);
        String unavailable = botsOnly ? "botmatch_unavailable" : "start_unavailable";
        if (!next.permitsDebugPreset(policy)) throw TableDebugCommands.error(unavailable);
        next.configureDebug(TableDebugCommands.settings(server));
        next.configureWorld(policy);
        next.inheritDebugRig(previous);
        if (queuedDebugRig != null && !next.queueDebugRig(queuedDebugRig)) throw TableDebugCommands.error("rig_rules");
        boolean started = false;
        try {
            if (!configureEquipment(next)) throw TableDebugCommands.error(unavailable);
            if (botsOnly) {
                if (!next.canStartBotMatch()) throw TableDebugCommands.error(unavailable);
                if (session != null && !session.lobby()) {
                    closeRoomMatch();
                    if (session.hasPendingSideEffects()) throw TableDebugCommands.error("pending");
                }
                next.followRoom(previous);
                started = next.startBotMatch();
            } else started = next.startSeatedMatch(previous);
            if (!started) throw TableDebugCommands.error(unavailable);
        } finally {
            if (!started && session != null && session.lobby()) configureEquipment(session);
        }
        queuedDebugRig = null;
        session = next;
        equipmentProblems = List.of();
        applyWorldPolicy();
        syncDrawers();
        markDirty();
    }

    boolean closeRoomMatch() {
        if (session == null || session.lobby()) return false;
        applyWorldPolicy();
        session.closeMatch();
        syncDrawers();
        flushReplays();
        markDirty();
        return true;
    }

    boolean removeLobbyPlayer(UUID player) {
        if (session == null || !session.lobby()) return false;
        applyWorldPolicy();
        if (!session.removeLobbyPlayer(player)) return false;
        markDirty();
        return true;
    }

    @Override public net.minecraft.util.math.AxisAlignedBB getRenderBoundingBox() {
        return new net.minecraft.util.math.AxisAlignedBB(getPos()).grow(1, .25, 1);
    }

    TableView snapshot(UUID actor, boolean calculator, LegacyWorldSettings.Policy policy, boolean canEditWorld) {
        return TableView.ofProblems(session, actor, drawers == null ? null : drawers.view(session.viewerSeat(actor)), calculator,
            equipmentProblems, bots.state(session), policy, canEditWorld, equipment.redOptions());
    }

    private void syncDrawers() {
        if (session.lobby()) {
            observedMatch = null;
            drawers = null;
            physicalMatch = verifyStock = false;
            return;
        }
        if (verifyStock) {
            verifyStock = false;
            if (!equipment.hasCloth()
                    || equipment.prepare(session, getBlockType() == MchjongLegacy.AUTOMATIC) != null) {
                // A restored physical match must not resume using virtual stock or fabricate its missing items.
                session.closeMatch();
                drawers = null;
                physicalMatch = false;
                markDirty();
                return;
            }
        }
        if (!session.incarnation().equals(observedMatch)) physicalMatch = true;
        boolean playing = session.handInPlay();
        boolean dealing = session.dealing();
        if (session.incarnation().equals(observedMatch) && getBlockType() == MchjongLegacy.AUTOMATIC
                && (session instanceof FreePlaySession ? dealing && !observedDeal : playing && !observedHand)
                && equipment.rotate(session) && session instanceof FreePlaySession free) free.clearUndo();
        observedMatch = session.incarnation();
        observedHand = playing;
        observedDeal = dealing;
        if (paymentDrawersEnabled()) {
            if (drawers == null) drawers = new PaymentDrawers(session, new int[0]);
        } else drawers = null;
    }

    boolean join(EntityPlayer player, int preferredSeat) {
        UUID id = player.getUniqueID();
        var existing = memberTable(((WorldServer) world).getMinecraftServer(), id);
        if (existing != null && existing != this) {
            player.sendStatusMessage(new TextComponentTranslation("legacy.mchjong.unavailable"), true);
            return false;
        }
        if (session == null) {
            if (unreadableSession != null) {
                player.sendMessage(new TextComponentTranslation("message.mchjong.corrupt"));
                return false;
            }
            session = VariantDefinitions.createDefaultSession(UUID.randomUUID(), RANDOM.nextLong());
            if (queuedDebugRig != null) {
                session.queueDebugRig(queuedDebugRig);
                queuedDebugRig = null;
            }
        }
        applyWorldPolicy();
        int seat = preferredSeat >= 0 ? preferredSeat : session.seatOf(id);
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

    void stoodUp(UUID id, boolean voluntary) {
        if (session == null) return;
        session.unseat(id, voluntary);
        leavePrompt = null;
        if (voluntary && session.leaveDecision(id)
                && world.getPlayerEntityByUUID(id) instanceof net.minecraft.entity.player.EntityPlayerMP player)
            leavePrompt = TableLeave.ask(player, this);
        markDirty();
    }

    void answerLeave(UUID actor, UUID token, boolean retain) {
        if (leavePrompt == null || !leavePrompt.accepts(session, actor, token, world.getTotalWorldTime())) return;
        leavePrompt = null;
        if (!session.resolveLeave(actor, retain)) return;
        syncDrawers();
        flushReplays();
        markDirty();
    }

    @Override
    public void update() {
        if (world.isRemote) return;
        if (session == null) {
            publicTables.clear(this);
            return;
        }
        boolean restored = preparedSession != session;
        applyWorldPolicy();
        flushExperience();
        flushReplays();
        boolean emptyLobby = session.lobby() && session.host() < 0;
        long previous = session.revision();
        if (restored || (!emptyLobby && world.getTotalWorldTime() % 20 == 0)) {
            for (var member : session.participants()) {
                if (!member.entityBot()) continue;
                var maid = ((WorldServer) world).getEntityFromUuid(member.id());
                if (!MaidSeats.present(maid, pos)) session.leaveEntityBot(member.id());
            }
            synchronizeSeats();
        }
        var before = session.seatingStage();
        session.tick();
        bots.tick(session);
        hintTicks++;
        tickSeatHints();
        discardDebugEffects();
        syncDrawers();
        if (before == RoomSeating.Stage.DRAWING && session.seatingStage() == RoomSeating.Stage.POSITIONING)
            synchronizeSeats();
        if (session.revision() != previous) markDirty();
        publicTables.sync(this);
    }

    private void tickSeatHints() {
        if (!session.lobby() || session.seatingStage() != RoomSeating.Stage.POSITIONING) {
            hintedSeats.clear();
            seatHintEnds.clear();
            return;
        }
        var serverLevel = (WorldServer) world;
        for (var entity : serverLevel.playerEntities) {
            if (!(entity instanceof EntityPlayerMP player)) continue;
            int seat = session.seatOf(player.getUniqueID());
            if (seat < 0) {
                hintedSeats.remove(player.getUniqueID());
                seatHintEnds.remove(player.getUniqueID());
                continue;
            }
            if (!java.util.Objects.equals(hintedSeats.put(player.getUniqueID(), seat), seat))
                seatHintEnds.put(player.getUniqueID(), hintTicks + 60);
            if (hintTicks >= seatHintEnds.getOrDefault(player.getUniqueID(), 0) || hintTicks % 5 != 0) continue;
            if (!TableSeats.placed(this, seat) || TableSeats.mounted(player, this)) continue;
            var stool = TableSeats.stool(pos, seat);
            for (int corner = 0; corner < 4; corner++) {
                double px = stool.getX() + (corner % 2 == 0 ? 0.18 : 0.82);
                double pz = stool.getZ() + (corner / 2 == 0 ? 0.18 : 0.82);
                serverLevel.spawnParticle(player, EnumParticleTypes.REDSTONE, false,
                    px, stool.getY() + 1.05, pz, 0, 0.89, 0.75, 0.51, 1.0);
            }
        }
    }

    // Consume results while the per-match debug flag still belongs to this hand. It clears on lobby return.
    private void discardDebugEffects() {
        if (!LegacyDebug.tainted(session) || !session.hasPendingSideEffects()) return;
        for (var match : session.pendingReplays()) session.acknowledgeReplay(match.id());
        for (var id : session.pendingExperience().keySet()) session.takeExperience(id);
        markDirty();
    }

    private void flushExperience() {
        var server = ((WorldServer) world).getMinecraftServer();
        if (server == null) return;
        var players = server.getPlayerList();
        for (var id : session.pendingExperience().keySet()) {
            var player = players.getPlayerByUUID(id);
            if (LegacyDebug.tainted(session)) {
                session.takeExperience(id);
                markDirty();
                continue;
            }
            if (player == null) continue;
            int amount = session.takeExperience(id);
            if (amount > 0) player.addExperience(amount);
            if (amount < 0) deductExperience(player, -amount);
            markDirty();
        }
    }

    // 1.12 addExperience cannot borrow from previous levels. The total counter can also be
    // stale after enchanting, so use the displayed level and bar as the spendable balance.
    static void deductExperience(EntityPlayer player, int cost) {
        int points = Math.round(player.experience * player.xpBarCap()) - cost;
        while (points < 0 && player.experienceLevel > 0) {
            player.addExperienceLevel(-1);
            points += player.xpBarCap();
        }
        player.experience = Math.max(0, points) / (float) player.xpBarCap();
        player.experienceTotal = Math.max(0, player.experienceTotal - cost);
        player.addExperienceLevel(0); // invalidate the multiplayer XP cache even if the counter was already zero
    }

    void flushReplays() {
        if (session == null || session.pendingReplays().isEmpty()) return;
        if (LegacyDebug.tainted(session)) {
            for (var match : session.pendingReplays()) session.acknowledgeReplay(match.id());
            markDirty();
            return;
        }
        if (world.getTotalWorldTime() < retryArchive || MchjongLegacy.replays == null) return;
        try {
            if (MchjongLegacy.replays.flush(session)) markDirty();
        } catch (java.io.IOException | RuntimeException failure) {
            retryArchive = world.getTotalWorldTime() + 1200;
            org.apache.logging.log4j.LogManager.getLogger("mchjong")
                .error("Cannot archive completed mahjong hands at {}; they remain in the table save", pos, failure);
            markDirty();
        }
    }

    // The engine reassigns seats after the lottery and resets live presence when the variant changes.
    private void synchronizeSeats() {
        TableSeats.reassign(this);
        var seats = new HashMap<UUID, Integer>();
        var connected = new HashSet<UUID>();
        var server = ((WorldServer) world).getMinecraftServer();
        if (server == null) return;
        var players = server.getPlayerList();
        for (var member : session.participants()) {
            if (member.entityBot()) {
                var maid = ((WorldServer) world).getEntityFromUuid(member.id());
                if (MaidSeats.present(maid, pos) && (!TableSeats.physical(this) || TableSeats.mounted(maid, this)))
                    seats.put(member.id(), session.seatOf(member.id()));
                continue;
            }
            if (member.id() == null || member.bot()) continue;
            var player = players.getPlayerByUUID(member.id());
            if (player == null) continue;
            connected.add(member.id());
            if (TableSeats.isSeated(player, this)) seats.put(member.id(), session.seatOf(member.id()));
        }
        session.synchronizeSeats(seats, connected);
    }

    private boolean canSupplyRules(TableRules rules) {
        // A Washizu mahjong set never fits in one box; lobby preparation pairs its glass and opaque boxes.
        return !(rules instanceof RiichiRules riichi)
            || riichi.preset() == RiichiPreset.WASHIZU
            || equipment.canSupplyReds(riichi.sanma(), riichi.redFives());
    }

    void proposeRules(UUID actor, AwardNetwork.Proposal request) {
        if (session == null || !session.lobby() || !session.incarnation().equals(request.incarnation)
                || session.viewerSeat(actor) < 0) return;
        applyWorldPolicy();
        if (!request.apply(session, actor, LegacyAwards.current(), this::canSupplyRules)) return;
        configureEquipment(session);
        markDirty();
    }

    void choose(UUID actor, TableNetwork.Choice request) {
        if (session == null || !session.incarnation().equals(request.incarnation)
                || session.viewerSeat(actor) < 0) return;
        applyWorldPolicy();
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
                if (session.hasPendingSideEffects()) return;
                var variants = MahjongVariant.values();
                if (index < 0 || index >= variants.size()) return;
                var replacement = session.selectVariant(actor, request.incarnation, token, variants.get(index));
                if (replacement == null) return;
                session = replacement;
                applyWorldPolicy();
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
                if (!new MatchRules(session.variant(), index, request.arguments).apply(session, actor, token, this::canSupplyRules)) return;
                configureEquipment(session);
            }
            case PROFILE -> {
                if (!(session instanceof FreePlaySession free)) return;
                var profiles = VariantDefinitions.freePlayProfiles();
                if (index < 0 || index >= profiles.size()) return;
                var profile = profiles.get(index);
                if (!free.configureRules(actor, token, new FreePlayRules(profile.id()))) return;
                configureEquipment(free);
            }
            case FREE_PLAY -> {
                if (!(session instanceof FreePlaySession free)) return;
                var actions = FreePlayAction.Type.values();
                if (index < 0 || index >= actions.length) return;
                if (!free.act(actor, id, request.incarnation, token, new FreePlayAction(actions[index], request.arguments)))
                    return;
            }
            case PAYMENT -> {
                if (drawers == null || session.lifecycle() != TableSession.Lifecycle.PLAYING || session.dealing()
                        || session.paused() || request.arguments.size() != 2) return;
                var room = session.roomView(actor);
                if (room.viewerSeat() < 0 || room.exitVote() != null || room.settlement() != null) return;
                if (session instanceof FreePlaySession free) {
                    var table = free.view(actor).table();
                    if (table.dealWaitTicks() != 0 || table.proposal() != null) return;
                } else if (!paymentDrawersEnabled() || !session.handInPlay()) return;
                int col = request.arguments.get(0);
                int amount = request.arguments.get(1);
                boolean paid = col == -1
                    ? drawers.payExact(room.viewerSeat(), token, index, amount)
                    : drawers.transfer(room.viewerSeat(), token, index, col, amount);
                if (!paid) return;
                drawers.publish(session);
            }
            case PLAY -> {
                if (session.lobby() || session instanceof FreePlaySession) return;
                if (session instanceof RiichiSession riichi) {
                    riichi.game().act(actor, token, index);
                } else {
                    session.act(actor, id, request.incarnation, token, index);
                }
            }
            case AUTOMATION -> {
                var options = MatchAutomation.Option.values();
                if (session instanceof FreePlaySession || index < 0 || index >= options.length
                        || request.arguments.size() != 1) return;
                int value = request.arguments.getFirst();
                if (value < 0 || value > 1 || !session.configureAutomation(actor, id, request.incarnation,
                        token, options[index], value == 1)) return;
            }
            case RIICHI_CONTROL, RIICHI_REORDER -> {
                if (!(session instanceof RiichiSession riichi) || session.manual() || session.lobby()
                        || session.paused() || riichi.game() == null) return;
                if (request.kind == TableNetwork.Kind.RIICHI_CONTROL) {
                    var options = RiichiAutoPlay.Option.values();
                    if (index < 0 || index >= options.length || request.arguments.size() != 1) return;
                    int value = request.arguments.getFirst();
                    if (value < 0 || value > 1 || !riichi.game().configureAutoPlay(actor, token, options[index], value == 1))
                        return;
                } else {
                    if (index != 0 || request.arguments.size() != 3) return;
                    int after = request.arguments.get(2);
                    if (after < 0 || after > 1 || !riichi.game().reorderHand(actor, token, request.arguments.get(0),
                            request.arguments.get(1), after == 1)) return;
                }
            }
            case NEXT -> {
                if (index < 0 || index > 1) return;
                // Legacy draws the result directly. Clicking Next also acknowledges its presentation.
                session.acknowledgeSettlement(actor, id, request.incarnation, token);
                if (index == 0) session.confirmNextHand(actor, id, request.incarnation, token);
            }
            case EXIT -> {
                if (session.decision() != token || !session.requestExit(actor)) {
                    var player = world.getPlayerEntityByUUID(actor);
                    if (player != null) player.sendMessage(new TextComponentTranslation("message.mchjong.exit_unavailable"));
                    return;
                }
            }
            case AGREE, DECLINE -> session.answerExit(actor, token, request.kind == TableNetwork.Kind.AGREE);
            case STATISTICS -> { return; }
        }
        discardDebugEffects();
        syncDrawers();
        markDirty();
    }

    @Override
    public NBTTagCompound writeToNBT(NBTTagCompound tag) {
        super.writeToNBT(tag);
        tag.setTag("Equipment", equipment.serializeNBT());
        if (physicalMatch) tag.setBoolean("PhysicalEquipment", true);
        if (drawers != null) tag.setIntArray("Drawers", drawers.save());
        if (unreadableSession != null) {
            tag.setByteArray("Session", unreadableSession);
            if (unreadableDrawers != null) tag.setIntArray("Drawers", unreadableDrawers);
        } else if (session != null) {
            tag.setByteArray("Session", TableSessionCodec.save(session).getBytes(StandardCharsets.UTF_8));
        }
        return tag;
    }

    @Override
    public void readFromNBT(NBTTagCompound tag) {
        super.readFromNBT(tag);
        if (tag.hasKey("Equipment", 10)) equipment.deserializeNBT(tag.getCompoundTag("Equipment"));
        session = null;
        unreadableSession = null;
        unreadableDrawers = null;
        queuedDebugRig = null;
        leavePrompt = null;
        if (tag.hasKey("Session", 7)) {
            byte[] bytes = tag.getByteArray("Session");
            try { session = TableSessionCodec.restore(new String(bytes, StandardCharsets.UTF_8)); }
            catch (RuntimeException invalid) {
                unreadableSession = bytes;
                if (tag.hasKey("Drawers", 11)) unreadableDrawers = tag.getIntArray("Drawers");
                org.apache.logging.log4j.LogManager.getLogger("mchjong").error(
                    "Cannot read mahjong session at {}; preserving the original save", pos, invalid);
            }
        }
        preparedSession = null; // the server world may not yet be assigned during NBT loading
        physicalMatch = tag.getBoolean("PhysicalEquipment");
        observedMatch = null;
        verifyStock = session != null && !session.lobby();
        drawers = null;
        if (verifyStock && paymentDrawersEnabled()) {
            try {
                drawers = new PaymentDrawers(session, tag.getIntArray("Drawers"));
            } catch (IllegalArgumentException invalidCounts) {
                // Never trust an imbalanced ledger. Rebuild from untouched original kits after stock verification.
                drawers = null;
            }
        }
    }

    // Chunk tracking must never send the private session, even to seated players.
    @Override public NBTTagCompound getUpdateTag() {
        var tag = super.writeToNBT(new NBTTagCompound());
        tag.setLong("PublicInstance", publicTables.instance);
        tag.setTag("Appearance", appearance().write());
        return tag;
    }

    @Override public void handleUpdateTag(NBTTagCompound tag) {
        super.readFromNBT(tag);
        publicTables.instance = tag.getLong("PublicInstance");
        equipment.acceptAppearance(tag.getCompoundTag("Appearance"));
    }

    @Override public SPacketUpdateTileEntity getUpdatePacket() {
        return new SPacketUpdateTileEntity(pos, 0, getUpdateTag());
    }

    @Override public void onDataPacket(NetworkManager network, SPacketUpdateTileEntity packet) {
        publicTables.instance = packet.getNbtCompound().getLong("PublicInstance");
        equipment.acceptAppearance(packet.getNbtCompound().getCompoundTag("Appearance"));
    }
    @Override public boolean restrictNBTCopy() { return true; }
}
