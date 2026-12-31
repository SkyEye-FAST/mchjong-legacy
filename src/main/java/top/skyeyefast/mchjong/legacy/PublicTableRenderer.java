package top.skyeyefast.mchjong.legacy;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.util.math.Vec3d;
import net.minecraftforge.event.world.ChunkEvent;
import net.minecraftforge.event.world.WorldEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.network.FMLNetworkEvent;
import net.minecraftforge.fml.common.network.simpleimpl.MessageContext;
import net.minecraftforge.fml.relauncher.Side;
import top.skyeyefast.mchjong.engine.Tile;

/** Client-only meshes are scoped to the actual loaded tile, not a reusable coordinate. */
@Mod.EventBusSubscriber(modid = MchjongLegacy.ID, value = Side.CLIENT)
public final class PublicTableRenderer {
    private static final long INTERPOLATION_MS = 300;
    private static final Map<TableEntity, PublicTableRenderer> BOARDS = new WeakHashMap<>();
    private final long instance;
    private PublicBoard board;
    private Map<Integer, PublicBoard.Pose> previousPoses = Map.of();
    private long transitionStart = -10000;
    private long expires;
    private TileMesh mesh;
    private TableAppearance appearance;
    private TileFaces faces;
    private ImmersiveTable indicator;
    private boolean console;

    private PublicTableRenderer(long instance) { this.instance = instance; }

    static void receive(PublicTables.Update packet, MessageContext context) {
        var client = Minecraft.getMinecraft();
        var connection = context.getClientHandler();
        client.addScheduledTask(() -> {
            var world = client.world;
            if (world == null || client.getConnection() != connection || world.provider.getDimension() != packet.dimension
                    || !world.isBlockLoaded(packet.pos) || !(world.getTileEntity(packet.pos) instanceof TableEntity table)
                    || table.isInvalid() || table.publicTables.instance != packet.instance) return;
            if (packet.board == null) {
                BOARDS.remove(table);
                return;
            }
            var cached = BOARDS.get(table);
            if (cached == null || cached.instance != packet.instance) {
                cached = new PublicTableRenderer(packet.instance);
                BOARDS.put(table, cached);
            }
            if (!packet.board.equals(cached.board)) {
                if (cached.board != null) {
                    var prev = new HashMap<Integer, PublicBoard.Pose>();
                    for (var pose : cached.board.tiles()) {
                        if (pose.tile() >= 0) prev.put(pose.tile(), pose);
                    }
                    cached.previousPoses = prev;
                    cached.transitionStart = Minecraft.getSystemTime();
                } else {
                    cached.previousPoses = Map.of();
                    cached.transitionStart = -10000;
                }
                cached.board = packet.board;
                cached.mesh = null;
            }
            cached.expires = world.getTotalWorldTime() + 65;
        });
    }

    @SubscribeEvent public static void disconnect(FMLNetworkEvent.ClientDisconnectionFromServerEvent event) {
        Minecraft.getMinecraft().addScheduledTask(BOARDS::clear);
    }

    @SubscribeEvent public static void unload(WorldEvent.Unload event) {
        if (event.getWorld().isRemote) BOARDS.clear();
    }

    @SubscribeEvent public static void unload(ChunkEvent.Unload event) {
        if (!event.getWorld().isRemote) return;
        var chunk = event.getChunk();
        BOARDS.keySet().removeIf(table -> table.getWorld() == event.getWorld()
            && table.getPos().getX() >> 4 == chunk.x && table.getPos().getZ() >> 4 == chunk.z);
    }

    static boolean draw(TableEntity table, boolean console) {
        var cached = BOARDS.get(table);
        if (cached == null) return false;
        var client = Minecraft.getMinecraft();
        if (table.getWorld() != client.world || table.isInvalid() || client.player == null
                || client.world.getTotalWorldTime() > cached.expires || table.publicTables.instance != cached.instance
                || client.player.getDistanceSqToCenter(table.getPos()) > PublicTables.RANGE * PublicTables.RANGE) {
            BOARDS.remove(table);
            return false;
        }
        var appearance = table.appearance();
        var faces = TileFaces.of(cached.board.variant(), appearance);
        long now = Minecraft.getSystemTime();
        boolean animating = !cached.previousPoses.isEmpty() && now < cached.transitionStart + INTERPOLATION_MS;
        if (animating || cached.mesh == null || !appearance.equals(cached.appearance) || faces != cached.faces || console != cached.console) {
            cached.bake(appearance, faces, console, animating ? (now - cached.transitionStart) / (double) INTERPOLATION_MS : 1.0);
        }
        GlStateManager.pushMatrix();
        GlStateManager.translate(0, TableGeometry.FELT_Y + .001, 0);
        if (cached.board.center() == PublicBoard.Center.HOLE) WallOpenings.drawHole();
        else if (cached.board.center() == PublicBoard.Center.BAG)
            TileBagRenderer.render(Math.max(.04, .04 + .16 * cached.board.remaining() / 136.0));
        cached.mesh.draw();
        if (cached.indicator != null) {
            GlStateManager.scale(1.0 / 320, 1.0 / 320, 1.0 / 320);
            cached.indicator.draw(null, true);
        }
        GlStateManager.enableLighting();
        GlStateManager.popMatrix();
        return true;
    }

    private void bake(TableAppearance appearance, TileFaces faces, boolean console, double fraction) {
        this.appearance = appearance;
        this.faces = faces;
        this.console = console;
        var dimensions = TileDimensions.of(board.variant());
        mesh = new TileMesh(dimensions, faces, appearance);
        double progress = ImmersiveMotion.smooth(Math.clamp(fraction, 0, 1));
        for (var pose : board.tiles()) {
            var prev = fraction < 1.0 && pose.tile() >= 0 ? previousPoses.get(pose.tile()) : null;
            if (prev != null && prev.position().squareDistanceTo(pose.position()) > 0.0004) {
                Vec3d pos = prev.position().add(pose.position().subtract(prev.position()).scale(progress))
                    .add(0, Math.sin(Math.PI * fraction) * 0.08, 0);
                double dy = pose.yaw() - prev.yaw();
                dy -= Math.floor((dy + Math.PI) / (2 * Math.PI)) * 2 * Math.PI;
                double yaw = prev.yaw() + dy * progress;
                int tilt = fraction < 0.5 ? prev.tilt() : pose.tilt();
                mesh.place(pose.tile(), pos, yaw, tilt * Math.PI / 2, pose.glass());
            } else {
                mesh.place(pose);
            }
        }
        indicator = null;
        boolean showConsole = console && board.center() == PublicBoard.Center.NORMAL;
        if (showConsole || board.deposits() > 0) {
            var seats = board.scores().stream().map(points -> new TableBoardState.Seat(points, List.of(), Tile.ABSENT,
                List.of(), List.of(), List.of(), false, board.variant())).toList();
            int freePlaySticks = board.depositSeats() == 0 ? board.deposits() : 0;
            var display = new TableBoardState(-1, seats.size(), board.dealer(), board.round(), board.honba(),
                0, board.turn(), board.remaining(), seats, null, false, false, false, board.depositSeats(), freePlaySticks);
            indicator = new ImmersiveTable(dimensions, faces);
            if (showConsole) TableIndicator.render(indicator, display);
            RiichiDeposits.render(indicator, display, showConsole, false);
        }
    }
}
