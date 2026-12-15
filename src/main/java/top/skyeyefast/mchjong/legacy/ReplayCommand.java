package top.skyeyefast.mchjong.legacy;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import javax.annotation.Nullable;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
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
import top.skyeyefast.mchjong.engine.VariantDefinitions;
import top.skyeyefast.mchjong.replay.ReplayStore;
import top.skyeyefast.mchjong.stats.PlayerProfiles;

final class ReplayCommand extends CommandBase {
    private static final Logger LOG = LogManager.getLogger("mchjong");
    private final MinecraftServer server;
    private final ReplayStore store;
    private final Path recovery;
    private volatile boolean replayAllowed;
    private final Set<Path> unreadableRecovery = new HashSet<>();
    private final PlayerProfiles profiles;
    private final ScheduledExecutorService reader = Executors.newSingleThreadScheduledExecutor(
        task -> new Thread(task, "mchjong-archive"));
    private final Set<UUID> pending = new HashSet<>();
    private final TableInvitations invitations = new TableInvitations();

    ReplayCommand(MinecraftServer server) {
        this.server = server;
        var root = server.getWorld(0).getSaveHandler().getWorldDirectory().toPath();
        store = new ReplayStore(root.resolve("data/mchjong/replays"));
        profiles = new PlayerProfiles(root.resolve("data/mchjong/statistics"));
        recovery = root.resolve("data/mchjong/replays-pending");
        replaysEnabled();
        reader.scheduleWithFixedDelay(this::drainRecovery, 0, 60, TimeUnit.SECONDS);
    }

    void close() { reader.shutdown(); }

    boolean archive(ReplayMatch match) {
        try {
            if (replaysEnabled()) synchronized (store) { store.save(match); }
        } catch (ReplayStore.Oversized oversized) {
            LOG.warn("Skipping oversized replay {}", match.id());
        } catch (IOException | RuntimeException failure) {
            LOG.error("Cannot archive replay {}", match.id(), failure);
            return false;
        }
        reader.execute(() -> {
            try { profiles.record(match); }
            catch (IOException | RuntimeException failure) {
                LOG.error("Cannot update statistics for {}", match.id(), failure);
            }
        });
        return true;
    }

    /** A removed table has no tile save in which to keep failed completed-hand writes. */
    void retainOnRemoval(List<ReplayMatch> pending) {
        if (!replaysEnabled()) return; // Don't write concealed hands when the world disables replays.
        for (var match : pending) {
            try {
                byte[] bytes = ReplayCodec.encode(match).getBytes(StandardCharsets.UTF_8);
                if (bytes.length > ReplayStore.MAX_BYTES) continue;
                String name = match.id() + "-" + match.handCount() + "-" + match.updatedAt()
                    + "-" + (match.complete() ? "complete" : "ongoing") + ".json";
                ReplayStore.atomicWrite(recovery.resolve(name), bytes);
            } catch (RuntimeException | IOException failure) {
                LOG.error("Could not journal completed hands from removed table {}", match.tableId(), failure);
            }
        }
    }

    private void drainRecovery() {
        if (!replayAllowed || !Files.isDirectory(recovery)) return;
        try (var files = Files.list(recovery)) {
            for (Path file : files.filter(p -> p.getFileName().toString().endsWith(".json"))
                    .filter(p -> Files.isRegularFile(p, LinkOption.NOFOLLOW_LINKS)).sorted().toList()) {
                ReplayMatch match;
                try (var input = Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS)) {
                    byte[] bytes = input.readNBytes(ReplayStore.MAX_BYTES + 1);
                    if (bytes.length > ReplayStore.MAX_BYTES) throw new IOException("Replay journal entry exceeds limit");
                    match = ReplayCodec.decode(new String(bytes, StandardCharsets.UTF_8), ReplayMatch.class);
                    if (!file.getFileName().toString().startsWith(match.id().toString() + "-"))
                        throw new IOException("Replay journal identity mismatch");
                    ReplayCodec.validate(match);
                } catch (IOException | RuntimeException failure) {
                    if (unreadableRecovery.add(file)) LOG.warn("Cannot read replay journal entry {}", file.getFileName(), failure);
                    continue;
                }
                try {
                    synchronized (store) {
                        if (!replayAllowed) return;
                        store.save(match);
                    }
                    profiles.record(match);
                    Files.deleteIfExists(file);
                    unreadableRecovery.remove(file);
                } catch (IOException | RuntimeException failure) {
                    LOG.warn("Will retry replay journal entry {}", file.getFileName(), failure);
                }
            }
        } catch (IOException | RuntimeException failure) {
            LOG.warn("Cannot scan the replay recovery queue", failure);
        }
    }

    private boolean replaysEnabled() {
        replayAllowed = LegacyWorldSettings.of(server).policy().replaysEnabled();
        return replayAllowed;
    }

    @Override public String getName() { return "mchjong"; }

    void profile(EntityPlayerMP player, TableContainer table) {
        UUID id = player.getUniqueID();
        var server = player.getServerWorld().getMinecraftServer();
        String name = player.getName();
        if (server == null || !table.inLobby() || !pending.add(id)) return;
        reader.execute(() -> {
            TableNetwork.Profile result = null;
            try { result = new TableNetwork.Profile(table.windowId, profiles.load(id, name, store)); }
            catch (IOException | RuntimeException failure) { LOG.error("Cannot load statistics for {}", id, failure); }
            var response = result;
            server.addScheduledTask(() -> {
                pending.remove(id);
                if (player.openContainer != table || !table.inLobby() || server.getPlayerList().getPlayerByUUID(id) != player) return;
                if (response != null) TableNetwork.sendProfile(player, response);
                else player.sendMessage(new TextComponentTranslation("message.mchjong.replay_unavailable"));
            });
        });
    }
    @Override public String getUsage(ICommandSender sender) {
        return "/mchjong <replays|profile [player]|leaderboard [variant] [players]|invite|accept|decline|world|table|host|clock>";
    }
    @Override public int getRequiredPermissionLevel() { return 0; }
    @Override public boolean checkPermission(MinecraftServer server, ICommandSender sender) {
        return sender instanceof EntityPlayerMP || sender.canUseCommand(2, getName());
    }

    @Override public List<String> getTabCompletions(MinecraftServer server, ICommandSender sender,
                                                     String[] args, @Nullable BlockPos pos) {
        var results = new ArrayList<String>();
        if (args.length == 1) results.addAll(getListOfStringsMatchingLastWord(args,
            "replays", "profile", "leaderboard", "invite", "accept", "decline"));
        if (args.length == 2 && args[0].equals("profile"))
            results.addAll(getListOfStringsMatchingLastWord(args, server.getOnlinePlayerNames()));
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
        if (TableCommands.execute(server, sender, args)) {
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
            requestLeaderboard(server, player, variant, players);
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

        if (!replaysEnabled()) throw new CommandException("message.mchjong.replay_unavailable");
        var origin = player.openContainer;
        if (origin instanceof TableContainer table && !table.inLobby())
            throw new CommandException("message.mchjong.replays_in_match");
        if (!pending.add(owner)) throw new CommandException("message.mchjong.replay_busy");
        reader.execute(() -> {
            var response = read(owner, match, query, remove);
            server.addScheduledTask(() -> {
                pending.remove(owner);
                if (!replaysEnabled() || server.getPlayerList().getPlayerByUUID(owner) != player || player.openContainer != origin) return;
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
        });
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
        if (viewer.openContainer != viewer.inventoryContainer)
            throw new CommandException("message.mchjong.replays_in_match");
        if (!pending.add(requester)) throw new CommandException("message.mchjong.statistics_busy");
        EntityPlayerMP online = target == null ? viewer : server.getPlayerList().getPlayerByUsername(target);
        String name = online == null ? target : online.getName();
        UUID onlineId = online == null ? null : online.getUniqueID();
        reader.execute(() -> {
            try {
                UUID id = onlineId == null ? profiles.find(name) : onlineId;
                if (id == null) finishStatistics(server, viewer,
                    () -> viewer.sendMessage(new TextComponentTranslation("message.mchjong.statistics_unknown_player", name)));
                else {
                    var profile = profiles.load(id, name, store);
                    finishStatistics(server, viewer, () -> TableNetwork.sendProfile(viewer, new TableNetwork.Profile(0, profile)));
                }
            } catch (IOException | RuntimeException failure) {
                LOG.warn("Cannot read statistics for {}", name, failure);
                finishStatistics(server, viewer,
                    () -> viewer.sendMessage(new TextComponentTranslation("message.mchjong.statistics_unavailable")));
            }
        });
    }

    private void requestLeaderboard(MinecraftServer server, EntityPlayerMP viewer, MahjongVariant variant, int players)
            throws CommandException {
        UUID requester = viewer.getUniqueID();
        if (viewer.openContainer != viewer.inventoryContainer)
            throw new CommandException("message.mchjong.replays_in_match");
        if (!pending.add(requester)) throw new CommandException("message.mchjong.statistics_busy");
        reader.execute(() -> {
            try {
                var leaderboard = profiles.leaderboard(variant, players, requester);
                finishStatistics(server, viewer, () -> TableNetwork.sendLeaderboard(viewer, leaderboard));
            } catch (IOException | RuntimeException failure) {
                LOG.warn("Cannot read leaderboard for {}", variant, failure);
                finishStatistics(server, viewer,
                    () -> viewer.sendMessage(new TextComponentTranslation("message.mchjong.statistics_unavailable")));
            }
        });
    }

    private void finishStatistics(MinecraftServer server, EntityPlayerMP viewer, Runnable reply) {
        UUID requester = viewer.getUniqueID();
        server.addScheduledTask(() -> {
            pending.remove(requester);
            if (server.getPlayerList().getPlayerByUUID(requester) == viewer && viewer.openContainer == viewer.inventoryContainer)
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
