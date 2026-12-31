package top.skyeyefast.mchjong.legacy;

import static net.minecraft.command.CommandBase.*;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.command.CommandException;
import net.minecraft.command.ICommand;
import net.minecraft.command.ICommandSender;
import net.minecraft.command.WrongUsageException;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.text.TextComponentTranslation;
import org.apache.logging.log4j.LogManager;
import top.skyeyefast.mchjong.engine.RiichiPreset;
import top.skyeyefast.mchjong.engine.SpectatorHandVisibility;
import top.skyeyefast.mchjong.engine.TimeControl;
import top.skyeyefast.mchjong.engine.WorldPolicy;

/** Legacy command dispatcher for host actions and level-two world administration. */
final class TableCommands {
    private static final List<String> SWITCHES = List.of("invitationTeleport", "invitationsEnabled",
        "allowConvenienceHints", "allowExperienceRewards", "deductNegativeExperience", "replaysEnabled",
        "allowBots", "allowCompanionPlayers", "allowCustomRules");
    private static final String WORLD_USAGE = "/mchjong world [reload|<setting> <value>]";
    private static final String TABLE_USAGE = "/mchjong table <close <x> <y> <z>|kick <player>>";

    private TableCommands() {}

    static boolean execute(ICommand command, MinecraftServer server, ICommandSender sender, String[] args) throws CommandException {
        if (args.length == 0) return false;
        switch (args[0]) {
            case "debug" -> TableDebugCommands.execute(server, sender, args);
            case "bot" -> {
                if (!sender.canUseCommand(2, "mchjong")) throw new CommandException("commands.generic.permission");
                if (args.length != 2 || !"reload".equals(args[1])) throw new WrongUsageException("/mchjong bot reload");
                reloadBots(command, sender);
            }
            case "world", "table" -> {
                if (!sender.canUseCommand(2, "mchjong")) throw new CommandException("commands.generic.permission");
                if (args[0].equals("world")) world(command, server, sender, args);
                else table(command, server, sender, args);
            }
            case "host" -> {
                if (args.length != 2) throw new WrongUsageException("/mchjong host <player>");
                var player = getCommandSenderAsPlayer(sender);
                var table = room(player);
                var next = getPlayer(server, sender, args[1]);
                if (!TableSeats.isSeated(next, table)
                        || !table.session().transferHost(player.getUniqueID(), next.getUniqueID()))
                    throw new CommandException("message.mchjong.host_transfer_failed");
                table.markDirty();
                player.sendMessage(new TextComponentTranslation("message.mchjong.host_transferred", next.getDisplayName()));
                next.sendMessage(new TextComponentTranslation("message.mchjong.host_transferred", next.getDisplayName()));
                if (!(player.openContainer instanceof TableContainer c && c.belongsTo(table))) TableSeats.open(player, table);
            }
            case "clock" -> {
                if (args.length != 3) throw new WrongUsageException("/mchjong clock <reserve> <move>");
                var player = getCommandSenderAsPlayer(sender);
                var table = room(player);
                var control = new TimeControl(parseInt(args[1], 0, 600), parseInt(args[2], 1, 120));
                if (!table.session().configureClock(player.getUniqueID(), control))
                    throw new CommandException("message.mchjong.host_lobby");
                table.markDirty();
                if (!(player.openContainer instanceof TableContainer c && c.belongsTo(table))) TableSeats.open(player, table);
            }
            default -> { return false; }
        }
        return true;
    }

    static TableEntity room(EntityPlayerMP player) throws CommandException {
        var table = TableEntity.memberTable(player.getServerWorld().getMinecraftServer(), player.getUniqueID());
        if (table != null && TableSeats.isSeated(player, table) && table.session().viewerSeat(player.getUniqueID()) >= 0)
            return table;
        throw new CommandException("message.mchjong.seat_required");
    }

    private static void table(ICommand command, MinecraftServer server, ICommandSender sender, String[] args) throws CommandException {
        var log = LogManager.getLogger("mchjong");
        if (args.length == 5 && args[1].equals("close")) {
            var pos = parseBlockPos(sender, args, 2, false);
            var world = sender.getEntityWorld();
            if (!world.isBlockLoaded(pos) || !(world.getTileEntity(pos) instanceof TableEntity table) || table.isInvalid())
                throw new CommandException("message.mchjong.table_unavailable");
            if (!table.closeRoomMatch()) throw new CommandException("message.mchjong.table_no_match");
            log.info("{} closed mahjong table at {} in {}", sender.getName(), pos, world.provider.getDimension());
            notifyCommandListener(sender, command, "message.mchjong.table_closed", pos.getX(), pos.getY(), pos.getZ());
        } else if (args.length == 3 && args[1].equals("kick")) {
            var player = getPlayer(server, sender, args[2]);
            var table = TableEntity.memberTable(server, player.getUniqueID());
            if (table == null) throw new CommandException("message.mchjong.table_no_room");
            if (!table.session().lobby()) throw new CommandException("message.mchjong.table_kick_lobby");
            if (!table.removeLobbyPlayer(player.getUniqueID())) throw new CommandException("message.mchjong.table_no_room");
            log.info("{} removed {} ({}) from mahjong table at {} in {}", sender.getName(), player.getName(),
                player.getUniqueID(), table.getPos(), table.getWorld().provider.getDimension());
            notifyCommandListener(sender, command, "message.mchjong.table_player_removed", player.getDisplayName());
        } else throw new WrongUsageException(TABLE_USAGE);
    }

    private static void reloadBots(ICommand command, ICommandSender sender) {
        LegacyBots.reload();
        notifyCommandListener(sender, command, "message.mchjong.bot_service_reloading");
    }

    private static void world(ICommand command, MinecraftServer server, ICommandSender sender, String[] args) throws CommandException {
        LegacyWorldSettings settings;
        try {
            settings = LegacyWorldSettings.of(server);
            if (args.length == 2 && args[1].equals("reload")) {
                settings.reload();
                LegacyAwards.reload(server);
                reloadBots(command, sender);
            }
            else if (args.length == 3) {
                switch (args[1]) {
                    case "spectatorHandVisibility" -> settings.setSpectatorHandVisibility(
                        SpectatorHandVisibility.valueOf(args[2].toUpperCase(Locale.ROOT)));
                    case "maxExperienceChange" -> settings.setMaxExperienceChange(
                        parseInt(args[2], 0, WorldPolicy.MAX_EXPERIENCE_LIMIT));
                    case "forcedPreset" -> settings.setForcedPreset("none".equalsIgnoreCase(args[2]) ? null
                        : RiichiPreset.valueOf(args[2].toUpperCase(Locale.ROOT)));
                    default -> {
                        if (!SWITCHES.contains(args[1]) || !("true".equals(args[2]) || "false".equals(args[2])))
                            throw new WrongUsageException(WORLD_USAGE);
                        settings.set(args[1], Boolean.parseBoolean(args[2]));
                    }
                }
            } else if (args.length != 1) throw new WrongUsageException(WORLD_USAGE);
        } catch (IOException | IllegalArgumentException | IllegalStateException | ArithmeticException failure) {
            throw new CommandException("message.mchjong.world_settings_failed");
        }
        var policy = settings.policy();
        sender.sendMessage(new TextComponentTranslation("message.mchjong.world_settings"));
        show(sender, "invitations_enabled", policy.invitationsEnabled());
        show(sender, "invitation_teleport", policy.invitationTeleport());
        sender.sendMessage(new TextComponentTranslation("settings.mchjong.spectator_hand_visibility",
            new TextComponentTranslation("settings.mchjong.spectator_hand_visibility."
                + policy.spectatorHandVisibility().name().toLowerCase(Locale.ROOT))));
        show(sender, "allow_convenience_hints", policy.allowConvenienceHints());
        show(sender, "allow_experience_rewards", policy.allowExperienceRewards());
        show(sender, "deduct_negative_experience", policy.deductNegativeExperience());
        sender.sendMessage(new TextComponentTranslation("settings.mchjong.max_experience_change", policy.maxExperienceChange()));
        show(sender, "replays_enabled", policy.replaysEnabled());
        show(sender, "allow_bots", policy.allowBots());
        show(sender, "allow_companion_players", policy.allowCompanionPlayers());
        show(sender, "allow_custom_rules", policy.allowCustomRules());
        sender.sendMessage(new TextComponentTranslation("settings.mchjong.forced_preset", new TextComponentTranslation(
            policy.forcedPreset() == null ? "settings.mchjong.none" : policy.forcedPreset().translationKey())));
    }

    private static void show(ICommandSender sender, String name, boolean value) {
        sender.sendMessage(new TextComponentTranslation("settings.mchjong.toggle",
            new TextComponentTranslation("settings.mchjong." + name),
            new TextComponentTranslation(value ? "options.on" : "options.off")));
    }

    static List<String> suggest(MinecraftServer server, ICommandSender sender, String[] args, BlockPos pos) {
        boolean admin = sender.canUseCommand(2, "mchjong");
        if (args.length == 1) {
            var commands = new ArrayList<String>();
            if (admin) commands.addAll(List.of("world", "table", "debug", "bot"));
            if (sender instanceof EntityPlayerMP) commands.addAll(List.of("host", "clock"));
            return getListOfStringsMatchingLastWord(args, commands);
        }
        if (args.length < 2) return List.of();
        if (args.length == 2 && (args[0].equals("host") || args[0].equals("invite")))
            return getListOfStringsMatchingLastWord(args, server.getOnlinePlayerNames());
        if (!admin) return List.of();
        if (args[0].equals("debug")) return TableDebugCommands.suggest(server, args, pos);
        if (args[0].equals("bot") && args.length == 2) return getListOfStringsMatchingLastWord(args, "reload");
        if (args[0].equals("table")) {
            if (args.length == 2) return getListOfStringsMatchingLastWord(args, "close", "kick");
            if (args[1].equals("close") && args.length <= 5) return getTabCompletionCoordinate(args, 2, pos);
            if (args[1].equals("kick") && args.length == 3)
                return getListOfStringsMatchingLastWord(args, server.getOnlinePlayerNames());
        }
        if (args[0].equals("world")) {
            var values = new ArrayList<String>();
            if (args.length == 2) {
                values.addAll(SWITCHES);
                values.addAll(List.of("reload", "spectatorHandVisibility", "maxExperienceChange", "forcedPreset"));
            } else if (args.length == 3) {
                if (SWITCHES.contains(args[1])) values.addAll(List.of("true", "false"));
                if (args[1].equals("spectatorHandVisibility"))
                    for (var mode : SpectatorHandVisibility.values()) values.add(mode.name().toLowerCase(Locale.ROOT));
                if (args[1].equals("forcedPreset")) {
                    values.add("none");
                    for (var preset : RiichiPreset.values()) values.add(preset.name().toLowerCase(Locale.ROOT));
                }
            }
            return getListOfStringsMatchingLastWord(args, values);
        }
        return List.of();
    }
}
