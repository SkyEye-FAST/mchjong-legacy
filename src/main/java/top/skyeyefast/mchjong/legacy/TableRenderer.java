package top.skyeyefast.mchjong.legacy;

import java.util.List;
import java.util.function.IntPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.util.math.BlockPos;
import net.minecraftforge.client.event.*;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.relauncher.Side;
import org.lwjgl.opengl.GL11;
import top.skyeyefast.mchjong.engine.FreePlayView;
import top.skyeyefast.mchjong.engine.Tile;

@Mod.EventBusSubscriber(modid = MchjongLegacy.ID, value = Side.CLIENT)
public final class TableRenderer {
    private final TableScreen screen;
    private final TableHud hud;
    final TableViewController controller;
    private final TableDice dice = new TableDice();
    private TableBoard board;
    private TableView view;
    private TableImmersiveTable immersive;
    private TableHand hand;
    private TileMesh world;
    private List<WallOpenings.Rail> openings = List.of();
    private float handLean;
    private ImmersiveTable indicator;
    private int hovered = Tile.ABSENT;
    private IntPredicate selected = _ -> false;
    private boolean console, holeWall, tileBag;
    private double bagHeight;
    private IntPredicate glassTile = _ -> false;
    private TableAppearance appearance = TableAppearance.EMPTY;
    private long flightStart;
    private int flying = Tile.ABSENT;
    private TableHand.Point source;
    private int sourceWidth;
    private double opponentX;
    private boolean sideways;
    private WallLift deal;

    TableRenderer(TableScreen screen, BlockPos pos) {
        this.screen = screen;
        hud = new TableHud(screen);
        controller = new TableViewController(pos);
    }

    boolean live() { return board != null; }
    TableAppearance appearance() { return appearance; }
    int hovered() { return hovered; }

    boolean hasDrawers(BlockPos pos) {
        return controller.pos.equals(pos) && view != null && view.drawers() != null;
    }

    void update(TableView next, List<FreePlayView.HandTile> ordered) {
        view = next;
        world = null;
        // Riichi keeps projecting the authorized final hand behind the read-only result pages.
        if (next.lobby() != null || next.settlement() && next.riichi() == null || next.viewer() < 0) {
            board = null;
            hand = null;
            deal = null;
            flying = Tile.ABSENT;
            controller.seat(-1);
            return;
        }
        var level = Minecraft.getMinecraft().world;
        boolean automatic = level.getBlockState(controller.pos).getBlock() == MchjongLegacy.AUTOMATIC;
        appearance = level.getTileEntity(controller.pos) instanceof TableEntity table ? table.appearance() : TableAppearance.EMPTY;
        console = automatic || appearance.scorer();
        var riichiRules = next.riichi() == null ? null : next.riichi().rules();
        tileBag = next.riichi() != null && RiichiTableScene.bagTable(next.riichi());
        holeWall = riichiRules != null && riichiRules.holeWall() && !tileBag;
        bagHeight = tileBag ? RiichiTableScene.bagHeight(next.riichi()) : 0;
        glassTile = riichiRules == null || !riichiRules.holeWall()
            ? _ -> false : tile -> tile >= 0 && riichiRules.glassTile(tile);
        var previous = board;
        board = new TableBoard(next, ordered, console);
        controller.seat(next.viewer());
        var state = board.state;
        dice.update(next, state);
        openings = automatic ? WallOpenings.layout(next, state) : List.of();
        indicator = null;
        boolean showConsole = console && !holeWall && !tileBag;
        if (showConsole || state.tableDepositCount() > 0) {
            var variant = state.seats().getFirst().variant();
            indicator = new ImmersiveTable(TileDimensions.of(variant), TileFaces.of(variant));
            if (showConsole) TableIndicator.render(indicator, state);
            RiichiDeposits.render(indicator, state, showConsole, false);
        }
        if (next.dealWaitTicks() == 0 || !controller.settings.animations) deal = null;
        else if (deal == null) deal = new WallLift(state, Minecraft.getSystemTime(), next.dealTicks(), next.dealWaitTicks());
        if (previous != null && controller.immersive() && controller.settings.animations) {
            for (int i = 0; i < state.players(); i++) {
                var player = state.seats().get(i);
                var old = previous.state.seats().get(i);
                if (player.river().size() <= old.river().size()) continue;
                var discard = player.river().getLast();
                flying = discard.tile();
                flightStart = Minecraft.getSystemTime();
                sideways = discard.riichi();
                source = i == next.viewer() && hand != null ? hand.point(flying) : null;
                sourceWidth = hand == null ? 0 : hand.tileWidth();
                opponentX = TableImmersiveTable.discardSourceX(old, i, next.viewer(), state.players(), flying, discard.tsumogiri());
            }
        }
        rebuildTiles();
    }

    private void rebuildTiles() {
        world = null;
        var state = board.state;
        immersive = new TableImmersiveTable(state, appearance);
        immersive.washizu(holeWall, tileBag, glassTile);
        hand = state.seats().get(view.viewer()).hand().isEmpty() ? null
            : new TableHand(state, view.riichi() == null ? 770 : TableHand.LIVE_IMMERSIVE_BOTTOM, appearance);
        if (hand != null) hand.glassTiles(glassTile);
    }

    private void refreshTiles() {
        // Chunk appearance and the private hand snapshot travel on different packet channels.
        if (Minecraft.getMinecraft().world.getTileEntity(controller.pos) instanceof TableEntity table
                && !appearance.equals(table.appearance())) {
            appearance = table.appearance();
            rebuildTiles();
        }
    }

    private static TableRenderer current() {
        return Minecraft.getMinecraft().currentScreen instanceof TableScreen table && table.renderer.live()
            ? table.renderer : null;
    }

    @SubscribeEvent public static void fov(EntityViewRenderEvent.FOVModifier event) {
        var r = current();
        if (r != null && r.controller.active()) event.setFOV(r.controller.fit(event.getFOV()));
    }

    @SubscribeEvent public static void player(RenderPlayerEvent.Pre event) {
        var r = current();
        if (r != null && r.controller.active() && event.getEntityPlayer() == Minecraft.getMinecraft().player)
            event.setCanceled(true);
    }

    @SubscribeEvent public static void hud(RenderGameOverlayEvent.Pre event) {
        if (event.getType() == RenderGameOverlayEvent.ElementType.ALL && current() != null) event.setCanceled(true);
    }

    @SubscribeEvent public static void hand(RenderHandEvent event) {
        if (current() != null) event.setCanceled(true);
    }

    @SubscribeEvent public static void render(RenderWorldLastEvent event) {
        var r = current();
        if (r != null && !r.controller.immersive()) r.renderWorld(event.getPartialTicks());
    }

    private void buildWorld() {
        var state = board.state;
        long now = Minecraft.getSystemTime();
        var variant = state.seats().getFirst().variant();
        handLean = controller.lean();
        world = new TileMesh(TileDimensions.of(variant), TileFaces.of(variant, appearance), appearance);
        for (var piece : board.pieces) {
            if (piece.area() == ChineseTableScene.Area.RIVER && !controller.settings.showRiver) continue;
            boolean own = piece.area() == ChineseTableScene.Area.HAND && piece.seat() == view.viewer();
            boolean focus = piece.area() == ChineseTableScene.Area.RIVER && state.focus() != null
                && piece.tile() == state.focus().tile();
            boolean picked = own && selected.test(piece.tile());
            boolean glass = glassTile.test(piece.tile());
            float lean = own ? handLean : 0;
            if (deal != null && deal.dealing(now) && piece.area() == ChineseTableScene.Area.WALL) {
                world.place(piece, WallLift.offset(deal.started + WallLift.delay(piece.index()), now), false, 0, glass);
            } else if (deal != null && deal.dealing(now) && piece.area() == ChineseTableScene.Area.HAND) {
                double fraction = deal.dealProgress(piece.seat(), piece.index(), now);
                if (view.riichi() != null && fraction < 1)
                    world.deal(view.riichi(), piece, fraction, deal.started, now, lean, holeWall, glass);
                else if (fraction > 0) world.place(piece, Math.sin(Math.PI * fraction) * .16, false, lean, glass);
            } else world.place(piece, picked ? .035 : own && piece.tile() == hovered ? .017 : 0, picked || focus, lean, glass);
        }
    }

    private void renderWorld(float partial) {
        refreshTiles();
        if (world == null || handLean != controller.lean()) buildWorld();
        var eye = Minecraft.getMinecraft().getRenderViewEntity();
        if (eye == null) return;
        var pos = controller.pos;
        GlStateManager.pushMatrix();
        GlStateManager.translate(pos.getX() + .5 - eye.lastTickPosX - (eye.posX - eye.lastTickPosX) * partial,
            pos.getY() + TableGeometry.FELT_Y + .001 - eye.lastTickPosY - (eye.posY - eye.lastTickPosY) * partial,
            pos.getZ() + .5 - eye.lastTickPosZ - (eye.posZ - eye.lastTickPosZ) * partial);
        if (holeWall) WallOpenings.drawHole();
        else WallOpenings.draw(openings, deal != null && Minecraft.getSystemTime() < WallLift.finish(deal.started));
        if (tileBag) TileBagRenderer.render(bagHeight);
        world.draw();
        dice.render(console, board.state.dealer());
        if (deal != null) world = null;
        if (indicator != null) {
            GlStateManager.scale(1.0 / 320, 1.0 / 320, 1.0 / 320);
            indicator.draw(null, true);
            if (console && !holeWall && !tileBag) for (int i = 0; i < board.state.players(); i++) {
                GlStateManager.pushMatrix();
                GlStateManager.rotate(90 * i, 0, 1, 0);
                GlStateManager.translate(-38, 14, 65);
                GlStateManager.rotate(90, 1, 0, 0);
                drawText(TableHud.wind(Math.floorMod(i - board.state.dealer(), board.state.players())), 0, 0, 1.75f);
                GlStateManager.popMatrix();
            }
        }
        GlStateManager.popMatrix();
    }

    private static void drawText(String text, double x, double y, float scale) {
        var font = Minecraft.getMinecraft().fontRenderer;
        GlStateManager.pushMatrix();
        GlStateManager.translate(x, y, 0);
        GlStateManager.scale(scale, scale, scale);
        font.drawString(text, -font.getStringWidth(text) / 2, -4, 0xffb9efcf);
        GlStateManager.popMatrix();
    }

    void invalidate() {
        world = null;
        if (!controller.settings.animations) {
            flying = Tile.ABSENT;
            deal = null;
        }
    }

    double scale() { return Math.min(screen.width / 1280.0, screen.height / 800.0); }
    int margin() { return (int) Math.round(screen.width * .5 - 640 * scale()); }
    int top() { return (int) Math.round(screen.height * .5 - 400 * scale()); }

    int pick(int x, int y) {
        if (!controller.immersive()) return controller.pick(board, x, y, screen.width, screen.height);
        return hand == null ? Tile.ABSENT : hand.pick((x - margin()) / scale(), (y - top()) / scale(), selected);
    }

    double handCenter(int id) {
        if (controller.immersive() && hand != null) return margin() + hand.centerX(id) * scale();
        return controller.handCenter(board, id, screen.width, screen.height);
    }

    void draw(int x, int y, IntPredicate selection) {
        if (controller.immersive()) refreshTiles();
        selected = selection;
        int tile = pick(x, y);
        if (hovered != tile) { hovered = tile; invalidate(); }
        if (!controller.immersive()) return;
        Gui.drawRect(0, 0, screen.width, screen.height, 0xff000000);
        Gui.drawRect(margin(), top(), screen.width - margin(), screen.height - top(), 0xff0e2822);
        double scale = scale();
        GlStateManager.pushMatrix();
        GlStateManager.translate(margin(), top(), 0);
        GlStateManager.scale(scale, scale, 1);
        GlStateManager.depthMask(true);
        GlStateManager.clear(GL11.GL_DEPTH_BUFFER_BIT);
        long now = Minecraft.getSystemTime();
        double progress = (now - flightStart) / (double) ImmersiveMotion.duration(false);
        if (progress >= 1) flying = Tile.ABSENT;
        boolean foregroundHand = hand != null && !screen.showingPointChanges();
        immersive.render(board.state, flying, deal, now, foregroundHand, controller.settings.showRiver,
            controller.settings.show(TableSettings.Information.TURN));
        GlStateManager.disableDepth();
        if (!holeWall && !tileBag) ImmersiveConsole.render(board.state, controller.settings);
        if (foregroundHand) hand.draw(selection, hovered, deal, now);
        if (flying >= 0 && controller.settings.showRiver) immersive.discard(flying, source, sourceWidth, opponentX, false, sideways, progress);
        GlStateManager.popMatrix();
        GlStateManager.clear(GL11.GL_DEPTH_BUFFER_BIT);
        GlStateManager.disableDepth();
    }

    void hud(int toolbarLeft) {
        hud.render(view, board.state, toolbarLeft);
    }
}
