package top.skyeyefast.mchjong.legacy;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.command.CommandBase;
import net.minecraft.command.CommandException;
import net.minecraft.command.ICommandSender;
import net.minecraft.command.WrongUsageException;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.text.TextComponentTranslation;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.ReplayCodec;
import top.skyeyefast.mchjong.engine.ReplayMatch;
import top.skyeyefast.mchjong.engine.TableSession;
import top.skyeyefast.mchjong.engine.VariantDefinitions;
import top.skyeyefast.mchjong.engine.stats.ProfileView;
import top.skyeyefast.mchjong.replay.ReplayStore;
import top.skyeyefast.mchjong.stats.LegacyStatistics;

final class ReplayCommand extends CommandBase {
    private static final Logger LOG = LogManager.getLogger("mchjong");
    private final MinecraftServer server;
    private final ReplayStore store;
    private final LegacyStatistics statistics;
    private final Set<UUID> pending = new HashSet<>();
    private final TableInvitations invitations = new TableInvitations();

    ReplayCommand(MinecraftServer server) {
        this.server = server;
        var data = server.getWorld(0).getSaveHandler().getWorldDirectory().toPath().resolve("data/mchjong");
        store = new ReplayStore(data.resolve("replays"));
        statistics = new LegacyStatistics(data, server::addScheduledTask, store);
        statistics.start(replaysEnabled());
    }

    void close() { statistics.stop(); }

    boolean flush(TableSession session) throws IOException {
        return statistics.flush(session, replaysEnabled());
    }

    /** A removed table has no tile save in which to keep failed completed-hand writes. */
    void retainOnRemoval(TableSession session) {
        statistics.retainOnRemoval(session, replaysEnabled());
    }

    private boolean replaysEnabled() {
        return LegacyWorldSettings.of(server).policy().replaysEnabled();
    }

    @Override public String getName() { return "mchjong"; }

    /** Replays stay closed while the player is seated in a match in progress, including a paused one. */
    private static boolean seatedInMatch(EntityPlayerMP player) {
        if (player.getRidingEntity() instanceof SeatEntity seat
                && player.world.isBlockLoaded(seat.tablePos())
                && player.world.getTileEntity(seat.tablePos()) instanceof TableEntity table
                && !table.isInvalid() && table.session() != null && TableSeats.mounted(player, table)
                && table.session().lifecycle() == TableSession.Lifecycle.PLAYING
                && table.session().seatOf(player.getUniqueID()) >= 0) {
            return true;
        }
        return player.openContainer instanceof TableContainer container
            && container.table().session() != null
            && container.table().session().lifecycle() == TableSession.Lifecycle.PLAYING
            && container.table().session().seatOf(player.getUniqueID()) >= 0;
    }

    void profile(EntityPlayerMP player, TableContainer table) {
        UUID id = player.getUniqueID();
        var server = player.getServerWorld().getMinecraftServer();
        String name = player.getName();
        if (server == null || !table.inLobby()) return;
        ProfileView cached = statistics.cachedProfile(id);
        if (cached != null) {
            TableNetwork.sendProfile(player, new TableNetwork.Profile(table.windowId, cached));
            return;
        }
        if (!pending.add(id)) return;
        if (!statistics.execute(() -> {
            ProfileView loaded = null;
            boolean failed = false;
            try { loaded = statistics.loadProfile(id); }
            catch (IOException | RuntimeException failure) {
                failed = true;
                LOG.error("Cannot load statistics for {}", id, failure);
            }
            ProfileView view = loaded;
            boolean error = failed;
            server.addScheduledTask(() -> {
                pending.remove(id);
                if (view != null) statistics.cacheProfile(id, view);
                if (player.openContainer != table || !table.inLobby() || server.getPlayerList().getPlayerByUUID(id) != player) return;
                if (error) player.sendMessage(new TextComponentTranslation("message.mchjong.replay_unavailable"));
                else TableNetwork.sendProfile(player, new TableNetwork.Profile(table.windowId,
                    view != null ? view : new ProfileView(id, name, 0, 0, 0, List.of())));
            });
        })) {
            pending.remove(id);
            player.sendMessage(new TextComponentTranslation("message.mchjong.statistics_unavailable"));
        }
    }

    @Override public String getUsage(ICommandSender sender) {
        return "/mchjong <replays|profile [player]|leaderboard [variant] [players]|invite|accept|decline|world|table|host|clock>";
    }
    @Override public int getRequiredPermissionLevel() { return 0; }
    @Override public boolean checkPermission(MinecraftServer server, ICommandSender sender) {
        return sender instanceof EntityPlayerMP || sender.canUseCommand(2, getName());
    }

    static List<String> profileTargetNames(String[] online, java.util.stream.Stream<String> recorded) {
        var names = new java.util.LinkedHashSet<String>();
        if (online != null) for (String name : online) if (name != null && !name.isEmpty()) names.add(name);
        if (recorded != null) recorded.filter(n -> n != null && !n.isEmpty()).forEach(names::add);
        return List.copyOf(names);
    }

    @Override public List<String> getTabCompletions(MinecraftServer server, ICommandSender sender,
                                                     String[] args, @Nullable BlockPos pos) {
        var results = new ArrayList<String>();
        if (args.length == 1) results.addAll(getListOfStringsMatchingLastWord(args,
            "replays", "profile", "leaderboard", "invite", "accept", "decline"));
        if (args.length == 2 && args[0].equals("profile"))
            results.addAll(getListOfStringsMatchingLastWord(args,
                profileTargetNames(server.getOnlinePlayerNames(), statistics.names())));
        if (args.length == 2 && args[0].equals("leaderboard")) {
            var variants = MahjongVariant.values().stream().filter(VariantDefinitions::keepsRecords)
                .map(MahjongVariant::key).toList();
            results.addAll(getListOfStringsMatchingLastWord(args, variants));
        }
        if (args.length == 3 && args[0].equals("leaderboard")) {
            var variant = recordedVariant(args[1]);
            if (variant != null) results.addAll(getListOfStringsMatchingLastWord(args,
                VariantDefinitions.seatCounts(variant).stream().map(Object::toString).toList()));
        }
        results.addAll(TableCommands.suggest(server, sender, args, pos));
        return results.stream().distinct().toList();
    }

    @Override public void execute(MinecraftServer server, ICommandSender sender, String[] args) throws CommandException {
        if (TableCommands.execute(this, server, sender, args)) {
            replaysEnabled();
            return;
        }
        var player = getCommandSenderAsPlayer(sender);
        if (args.length == 2 && Set.of("invite", "accept", "decline").contains(args[0])) {
            invitations.execute(server, player, args[0], args[1]);
            return;
        }
        UUID owner = player.getUniqueID();
        UUID match;
        ReplayMatch.Index query;
        boolean remove = args.length >= 3 && args[0].equals("replay") && args[2].equals("delete");
        if (args.length >= 1 && args[0].equals("profile")) {
            if (args.length > 2) throw new WrongUsageException(getUsage(sender));
            requestProfile(server, player, args.length == 2 ? args[1] : null);
            return;
        }
        if (args.length >= 1 && args[0].equals("leaderboard")) {
            if (args.length > 3) throw new WrongUsageException(getUsage(sender));
            var variant = args.length >= 2 ? recordedVariant(args[1]) : MahjongVariant.RIICHI;
            if (variant == null) throw new WrongUsageException(getUsage(sender));
            var counts = VariantDefinitions.seatCounts(variant);
            int players = args.length == 3 ? parseInt(args[2], counts.getFirst(), counts.getLast()) : counts.getLast();
            if (!counts.contains(players)) throw new WrongUsageException(getUsage(sender));
            requestLeaderboard(player, variant, players);
            return;
        }
        if (args.length >= 2 && args[0].equals("replay") && (args.length == 2 || remove)) {
            try { match = UUID.fromString(args[1]); }
            catch (IllegalArgumentException invalid) { throw new CommandException("message.mchjong.replay_unavailable"); }
            query = remove ? replayQuery(args, 3, 0, sender) : null;
        } else if (args.length >= 1 && args[0].equals("replays")) {
            match = null;
            int page = args.length == 1 ? 0 : parseInt(args[1], 1, 100001) - 1;
            query = args.length <= 2 ? new ReplayMatch.Index(page, "", false, List.of(), false)
                : replayQuery(args, 2, page, sender);
        } else throw new WrongUsageException(getUsage(sender));

        if (!replaysEnabled()) throw new CommandException("message.mchjong.replays_disabled");
        var origin = player.openContainer;
        if (seatedInMatch(player) || origin instanceof TableContainer table && !table.inLobby())
            throw new CommandException("message.mchjong.replays_in_match");
        if (!pending.add(owner)) throw new CommandException("message.mchjong.replay_busy");
        if (!statistics.execute(() -> {
            var response = read(owner, match, query, remove);
            server.addScheduledTask(() -> {
                pending.remove(owner);
                if (!replaysEnabled() || server.getPlayerList().getPlayerByUUID(owner) != player
                        || player.openContainer != origin || seatedInMatch(player)) return;
                if (origin instanceof TableContainer table) {
                    if (!table.inLobby()) return;
                    if (response != null) response.window = table.windowId;
                } else if (origin != player.inventoryContainer) return;
                if (response == null) player.sendMessage(new TextComponentTranslation("message.mchjong.replay_unavailable"));
                else {
                    TableNetwork.sendReplay(player, response);
                    if (!response.index) MahjongAdvancements.supply(player, "basics/review_replay");
                }
            });
        })) {
            pending.remove(owner);
            throw new CommandException("message.mchjong.replay_unavailable");
        }
    }

    private static MahjongVariant recordedVariant(String key) {
        return MahjongVariant.values().stream()
            .filter(v -> v.key().equals(key) && VariantDefinitions.keepsRecords(v)).findFirst().orElse(null);
    }

    private ReplayMatch.Index replayQuery(String[] args, int from, int page, ICommandSender sender)
            throws CommandException {
        if (args.length < from + 3 || !args[from].equals("oldest") && !args[from].equals("newest"))
            throw new WrongUsageException(getUsage(sender));
        String variant = args[from + 1].equals("all") ? "" : args[from + 1];
        if (!variant.isEmpty() && recordedVariant(variant) == null) throw new WrongUsageException(getUsage(sender));
        try {
            var completion = ReplayMatch.CompletionFilter.valueOf(args[from + 2].toUpperCase(Locale.ROOT));
            String search = args.length > from + 3 ? buildString(args, from + 3) : "";
            return new ReplayMatch.Index(page, search, args[from].equals("oldest"), List.of(), false, variant, completion);
        } catch (IllegalArgumentException invalid) {
            throw new WrongUsageException(getUsage(sender));
        }
    }

    private void requestProfile(MinecraftServer server, EntityPlayerMP viewer, String target) throws CommandException {
        UUID requester = viewer.getUniqueID();
        if (seatedInMatch(viewer))
            throw new CommandException("message.mchjong.replays_in_match");
        EntityPlayerMP online = target == null ? viewer : server.getPlayerList().getPlayerByUsername(target);
        String name = online == null ? target : online.getName();
        UUID uuid = online == null ? statistics.find(target) : online.getUniqueID();
        if (uuid == null && !statistics.ready())
            throw new CommandException("message.mchjong.statistics_loading");
        if (uuid == null)
            throw new CommandException("message.mchjong.statistics_unknown_player", name);
        ProfileView cached = statistics.cachedProfile(uuid);
        if (cached != null) {
            TableNetwork.sendProfile(viewer, new TableNetwork.Profile(0, cached));
            return;
        }
        if (!pending.add(requester)) throw new CommandException("message.mchjong.statistics_busy");
        UUID targetId = uuid;
        boolean targetOnline = online != null;
        if (!statistics.execute(() -> {
            try {
                var loaded = statistics.loadProfile(targetId);
                finishStatistics(server, viewer, () -> {
                    if (loaded != null) statistics.cacheProfile(targetId, loaded);
                    if (loaded != null) TableNetwork.sendProfile(viewer, new TableNetwork.Profile(0, loaded));
                    else if (targetOnline) TableNetwork.sendProfile(viewer,
                        new TableNetwork.Profile(0, new ProfileView(targetId, name, 0, 0, 0, List.of())));
                    else viewer.sendMessage(new TextComponentTranslation("message.mchjong.statistics_unknown_player", name));
                });
            } catch (IOException | RuntimeException failure) {
                LOG.warn("Cannot read statistics for {}", name, failure);
                finishStatistics(server, viewer,
                    () -> viewer.sendMessage(new TextComponentTranslation("message.mchjong.statistics_unavailable")));
            }
        })) {
            pending.remove(requester);
            throw new CommandException("message.mchjong.statistics_unavailable");
        }
    }

    private void requestLeaderboard(EntityPlayerMP viewer, MahjongVariant variant, int players)
            throws CommandException {
        UUID requester = viewer.getUniqueID();
        if (seatedInMatch(viewer))
            throw new CommandException("message.mchjong.replays_in_match");
        if (!statistics.ready()) throw new CommandException("message.mchjong.statistics_loading");
        try {
            TableNetwork.sendLeaderboard(viewer, statistics.leaderboard(variant, players, requester));
        } catch (RuntimeException failure) {
            LOG.warn("Cannot build leaderboard for {}", variant, failure);
            throw new CommandException("message.mchjong.statistics_unavailable");
        }
    }

    private void finishStatistics(MinecraftServer server, EntityPlayerMP viewer, Runnable reply) {
        UUID requester = viewer.getUniqueID();
        server.addScheduledTask(() -> {
            pending.remove(requester);
            if (server.getPlayerList().getPlayerByUUID(requester) == viewer && !seatedInMatch(viewer))
                reply.run();
        });
    }

    private TableNetwork.Replay read(UUID owner, UUID id, ReplayMatch.Index query, boolean remove) {
        try {
            var packet = new TableNetwork.Replay();
            if (remove) synchronized (store) { store.delete(owner, id); }
            packet.index = query != null;
            packet.json = ReplayCodec.encode(query != null ? store.list(owner, query.page(), query.search(),
                query.oldestFirst(), query.variant(), query.completion()) : store.load(owner, id));
            return packet;
        } catch (IOException | RuntimeException failure) {
            LOG.debug("Cannot read replay {} for {}", id, owner, failure);
            return null;
        }
    }
}
