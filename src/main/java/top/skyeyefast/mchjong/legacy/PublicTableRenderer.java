package top.skyeyefast.mchjong.legacy;

import java.util.ArrayList;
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

/** Client-only meshes are scoped to the actual loaded tile, animating via opaque IDs in TableAnimator. */
@Mod.EventBusSubscriber(modid = MchjongLegacy.ID, value = Side.CLIENT)
public final class PublicTableRenderer {
    private static final Map<TableEntity, PublicTableRenderer> BOARDS = new WeakHashMap<>();
    private final long instance;
    private final TableAnimator animator = new TableAnimator();
    private PublicBoard board;
    private long lastAudioSequence;
    private long expires;
    private TileMesh mesh;
    private TableAppearance appearance;
    private TileFaces faces;
    private ImmersiveTable indicator;
    private List<WallOpenings.Rail> openings = List.of();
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
            boolean automatic = world.getBlockState(packet.pos).getBlock() == MchjongLegacy.AUTOMATIC;
            if (!packet.board.equals(cached.board)) {
                cached.board = packet.board;
                cached.animator.acceptPublic(packet.board, automatic, Minecraft.getSystemTime());
                cached.openings = automatic && packet.board.center() == PublicBoard.Center.NORMAL
                    ? buildOpenings(packet.board) : List.of();
                cached.mesh = null;
            }
            if (packet.audioSequence != 0 && packet.audioSequence != cached.lastAudioSequence && !packet.cues.isEmpty()) {
                cached.lastAudioSequence = packet.audioSequence;
                TableAudio.receivePublic(packet.pos, packet.cues);
            }
            cached.expires = world.getTotalWorldTime() + 65;
        });
    }

    private static List<WallOpenings.Rail> buildOpenings(PublicBoard board) {
        int players = board.scores().size();
        var size = TileDimensions.of(board.variant());
        var result = new ArrayList<WallOpenings.Rail>(players);
        boolean riichi = board.variant() == top.skyeyefast.mchjong.engine.MahjongVariant.RIICHI;
        for (int seat = 0; seat < players; seat++) {
            int stacks = board.wallStacks(seat);
            if (stacks <= 0) continue;
            var rail = riichi ? null : TiltedWallLayout.compact(stacks, size.width(), size.height());
            var center = rail == null ? TableGeometry.orient(0, 0, RiichiTableScene.WALL_Z, seat)
                : TableGeometry.orient(rail.centerX(), 0, rail.centerZ(), seat);
            double angle = Math.toRadians(90 * seat + (rail == null ? 0 : rail.yaw()));
            double length = stacks * (rail == null ? RiichiTableScene.WALL_STEP : rail.pitch());
            result.add(new WallOpenings.Rail(center.x, center.z, Math.sin(angle), Math.cos(angle),
                length / 2 + .01, size.height() / 2 + .01));
        }
        return result;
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
        boolean animated = TableSettings.cachedAnimations();
        boolean moving = cached.animator.moving(now, animated);
        if (moving || cached.mesh == null || !appearance.equals(cached.appearance) || faces != cached.faces || console != cached.console) {
            cached.bake(appearance, faces, console, now, animated);
        }
        boolean showConsole = console && cached.board.center() == PublicBoard.Center.NORMAL;
        GlStateManager.pushMatrix();
        GlStateManager.translate(0, TableGeometry.FELT_Y + .001, 0);
        if (cached.board.center() == PublicBoard.Center.HOLE) WallOpenings.drawHole();
        else if (cached.board.center() == PublicBoard.Center.BAG)
            TileBagRenderer.render(cached.animator.bagHeight(cached.board.bagHeight(), now, animated));
        else WallOpenings.draw(cached.openings, animated && cached.animator.lifting(now));
        cached.mesh.draw();
        if (cached.board.hasFreePlayMarker()) {
            FreePlayTableScene.renderMarkerSticks(cached.board.dealer(), cached.board.markerRepeatCount(),
                TileDimensions.of(cached.board.variant()));
        }
        if (cached.board.diceCount() > 0) {
            TableDice.renderWorld(cached.board.diceCount(), cached.board.diceFaces(), showConsole, cached.board.dealer());
        }
        if (cached.indicator != null) {
            GlStateManager.scale(1.0 / 320, 1.0 / 320, 1.0 / 320);
            cached.indicator.draw(null, true);
            if (showConsole) TableIndicator.renderPublicText(cached.board);
        }
        GlStateManager.enableLighting();
        GlStateManager.popMatrix();
        return true;
    }

    private void bake(TableAppearance appearance, TileFaces faces, boolean console, long now, boolean animated) {
        this.appearance = appearance;
        this.faces = faces;
        this.console = console;
        var dimensions = TileDimensions.of(board.variant());
        mesh = new TileMesh(dimensions, faces, appearance);
        for (var sample : animator.sample(now, animated)) {
            boolean glass = board.center() != PublicBoard.Center.NORMAL && sample.tile() >= 0
                && !sample.back() && appearance.material() == Equipment.Material.GLASS;
            mesh.place(sample, Vec3d.ZERO, 0, 0, 0, glass);
        }
        if (board.hasFreePlayMarker()) {
            int windTile = Tile.id(Tile.EAST + board.markerRoundWind(), 0, false);
            var markerPos = FreePlayTableScene.markerTilePosition(board.dealer(), dimensions);
            mesh.place(windTile, markerPos, Math.toRadians(board.dealer() * 90f), -Math.PI / 2.0,
                appearance.material() == Equipment.Material.GLASS, false);
        }
        indicator = null;
        boolean showConsole = console && board.center() == PublicBoard.Center.NORMAL;
        if (showConsole || board.deposits() > 0) {
            var seats = board.scores().stream().map(points -> new TableBoardState.Seat(points, List.of(), Tile.ABSENT,
                List.of(), List.of(), List.of(), false, board.variant())).toList();
            int freePlaySticks = board.depositSeats() == 0 ? board.deposits() : 0;
            var display = new TableBoardState(board.viewerSeat(), seats.size(), board.dealer(), board.round(), board.honba(),
                board.deposits(), board.turn(), board.remaining(), seats, null, false, false, false, board.depositSeats(), freePlaySticks);
            indicator = new ImmersiveTable(dimensions, faces);
            if (showConsole) TableIndicator.render(indicator, display, board.playing(), false);
            RiichiDeposits.render(indicator, display, showConsole, false, animator, animated, now, board.depositSticks());
        }
    }
}
