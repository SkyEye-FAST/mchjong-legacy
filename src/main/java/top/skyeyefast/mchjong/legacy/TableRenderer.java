package top.skyeyefast.mchjong.legacy;

import java.util.List;
import java.util.function.IntPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.resources.I18n;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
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
    final TableAnimator animator = new TableAnimator();
    final TableHandlingDrag handlingDrag = new TableHandlingDrag();
    final TableDice dice = new TableDice();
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
    private boolean console, holeWall, tileBag, pointDifferences;
    private double bagHeight;
    private IntPredicate glassTile = _ -> false;
    private TableAppearance appearance = TableAppearance.EMPTY;

    TableRenderer(TableScreen screen, BlockPos pos) {
        this.screen = screen;
        hud = new TableHud(screen);
        controller = new TableViewController(pos);
    }

    boolean live() { return board != null; }
    TableAppearance appearance() { return appearance; }
    int hovered() { return hovered; }
    TableBoard board() { return board; }
    boolean tileBag() { return tileBag; }
    double currentBagHeight() {
        return animator.bagHeight(bagHeight, Minecraft.getSystemTime(), controller.settings.animations);
    }

    boolean hasDrawers(BlockPos pos) {
        return controller.pos.equals(pos) && view != null && view.drawers() != null;
    }

    void update(TableView next, List<FreePlayView.HandTile> ordered) {
        update(next, ordered, null);
    }

    void update(TableView next, List<FreePlayView.HandTile> ordered, List<Integer> customHand) {
        view = next;
        world = null;
        // Keep projecting the authorized table behind the unified settlement frame for every variant.
        if (next.lobby() != null || next.viewer() < 0) {
            board = null;
            hand = null;
            animator.reset();
            handlingDrag.clearDrag();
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
        board = new TableBoard(next, ordered, console, customHand);
        controller.seat(next.viewer());
        var state = board.state;
        dice.update(next, state);
        handlingDrag.update(next, tileBag);
        openings = automatic ? WallOpenings.layout(next, state) : List.of();
        long now = Minecraft.getSystemTime();
        animator.accept(next, board, automatic, holeWall, tileBag, now);
        rebuildIndicator(now);
        rebuildTiles();
    }

    private void rebuildIndicator(long now) {
        indicator = null;
        if (board == null) return;
        var state = board.state;
        boolean showConsole = console && !holeWall && !tileBag;
        if (showConsole || state.tableDepositCount() > 0) {
            var variant = state.seats().getFirst().variant();
            indicator = new ImmersiveTable(TileDimensions.of(variant), TileFaces.of(variant));
            if (showConsole) {
                pointDifferences = TablePointDisplay.active(controller.pos);
                boolean playing = view.riichi() != null
                    ? (view.riichi().phase() == top.skyeyefast.mchjong.engine.RiichiView.Phase.TURN
                        || view.riichi().phase() == top.skyeyefast.mchjong.engine.RiichiView.Phase.REACTION)
                    : view.scored() != null
                        && ("TURN".equals(view.scored().phase()) || "REACTION".equals(view.scored().phase()));
                TableIndicator.render(indicator, state, playing, pointDifferences);
            } else {
                pointDifferences = false;
            }
            RiichiDeposits.render(indicator, state, showConsole, false, animator, controller.settings.animations, now);
        }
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

    private void buildWorld(long now, boolean animated) {
        var state = board.state;
        var variant = state.seats().getFirst().variant();
        var dims = TileDimensions.of(variant);
        handLean = controller.lean();
        world = new TileMesh(dims, TileFaces.of(variant, appearance), appearance);
        for (var sample : animator.sample(now, animated)) {
            if (sample.area() == ChineseTableScene.Area.RIVER && !controller.settings.showRiver) continue;
            boolean own = sample.area() == ChineseTableScene.Area.HAND && sample.seat() == view.viewer();
            boolean focus = sample.area() == ChineseTableScene.Area.RIVER && state.focus() != null
                && sample.tile() == state.focus().tile();
            boolean match = sample.area() != ChineseTableScene.Area.HAND && !sample.back()
                && controller.settings.matches(sample.tile(), hovered);
            boolean picked = own && selected.test(sample.tile()) || handlingDrag.isSource(sample)
                || (view.freePlay() != null && controller.settings.highlightTiles
                    && screen.isFreePlayPickable(view.freePlay(), sample));
            boolean glass = glassTile.test(sample.tile());
            int outline = (picked || focus) ? MahjongUi.GOLD : match ? MahjongUi.POSITIVE : 0;
            float lean = own ? handLean : 0;
            world.place(sample, handlingDrag.offset(sample), picked ? .035 : own && sample.tile() == hovered ? .017 : 0,
                outline, lean, glass);
            if (sample.area() == ChineseTableScene.Area.HAND && !sample.flat() && !sample.back()
                && sample.seat() != view.viewer() && glass && sample.tile() >= 0 && Math.abs(sample.pitch()) < 1e-3) {
                world.placeProjectedFace(sample);
            }
        }
        if (view.freePlay() != null) {
            int dealer = view.freePlay().markers().dealer();
            int windTile = Tile.id(Tile.EAST + view.freePlay().markers().roundWind(), 0, false);
            var markerPos = FreePlayTableScene.markerTilePosition(dealer, dims);
            world.place(windTile, markerPos, Math.toRadians(dealer * 90f), -Math.PI / 2.0,
                appearance.material() == Equipment.Material.GLASS, false);
        }
    }

    private void renderWorld(float partial) {
        refreshTiles();
        long now = Minecraft.getSystemTime();
        boolean animated = controller.settings.animations;
        boolean moving = animator.moving(now, animated);
        if (world == null || moving || handlingDrag.dragging() || handLean != controller.lean()) buildWorld(now, animated);
        if (moving || pointDifferences != TablePointDisplay.active(controller.pos)) rebuildIndicator(now);
        dice.updateArea(console && !holeWall && !tileBag, board.state.dealer(),
            p -> controller.project(p, screen.width, screen.height));
        var eye = Minecraft.getMinecraft().getRenderViewEntity();
        if (eye == null) return;
        var pos = controller.pos;
        var mc = Minecraft.getMinecraft();
        int light = mc.world != null ? mc.world.getCombinedLight(pos.up(), 0) : 0x00F000F0;
        mc.entityRenderer.enableLightmap();
        net.minecraft.client.renderer.OpenGlHelper.setLightmapTextureCoords(
            net.minecraft.client.renderer.OpenGlHelper.lightmapTexUnit, light & 0xFFFF, light >>> 16);
        GlStateManager.pushMatrix();
        try {
            GlStateManager.translate(pos.getX() + .5 - eye.lastTickPosX - (eye.posX - eye.lastTickPosX) * partial,
                pos.getY() + TableGeometry.FELT_Y + .001 - eye.lastTickPosY - (eye.posY - eye.lastTickPosY) * partial,
                pos.getZ() + .5 - eye.lastTickPosZ - (eye.posZ - eye.lastTickPosZ) * partial);
            if (holeWall) WallOpenings.drawHole();
            else WallOpenings.draw(openings, animated && animator.lifting(now));
            if (tileBag) TileBagRenderer.render(animator.bagHeight(bagHeight, now, animated));
            world.draw();
            if (view.freePlay() != null) {
                var variant = board.state.seats().getFirst().variant();
                FreePlayTableScene.renderMarkerSticks(view.freePlay().markers().dealer(),
                    view.freePlay().markers().repeatCount(), TileDimensions.of(variant));
            }
            dice.render(console, board.state.dealer());
            if (moving || handlingDrag.dragging()) world = null;
            if (indicator != null) {
                GlStateManager.scale(1.0 / 320, 1.0 / 320, 1.0 / 320);
                indicator.draw(null, true);
                if (console && !holeWall && !tileBag) TableIndicator.renderText(view, board.state);
            }
        } finally {
            GlStateManager.popMatrix();
            mc.entityRenderer.disableLightmap();
        }
    }

    void invalidate() { world = null; }
    void clearHover() { if (hovered != Tile.ABSENT) { hovered = Tile.ABSENT; invalidate(); } }
    int immersiveHandTop() {
        return hand == null ? top() + (int) Math.round(570 * scale()) : top() + (int) Math.round(hand.top() * scale());
    }

    int pickImmersiveMeld(int x, int y) {
        if (!controller.immersive() || hand == null) return -1;
        return hand.pickMeld((x - margin()) / scale(), (y - top()) / scale());
    }

    TableProjection.Point screenPointOfTile(int tile) {
        if (tile < 0) return null;
        if (hand != null && hand.centerX(tile) >= 0) {
            return new TableProjection.Point((float) (margin() + hand.centerX(tile) * scale()),
                (float) (top() + hand.standingTop() * scale()));
        }
        if (immersive != null) {
            var p = immersive.point(tile);
            if (p != null) return new TableProjection.Point((float) (margin() + p.x() * scale()),
                (float) (top() + p.y() * scale()));
        }
        return null;
    }

    TableProjection.Point projectHandTile(int tile) {
        if (board == null || view == null || tile < 0) return null;
        for (var piece : board.pieces) {
            if (piece.area() == ChineseTableScene.Area.HAND && piece.seat() == view.viewer() && piece.tile() == tile) {
                return controller.project(SeatedLean.center(piece, controller.lean()), screen.width, screen.height);
            }
        }
        return null;
    }

    TableProjection.Point projectFocusOrAction(TableView view, TableView.Game game, TableView.Action action) {
        if (board == null) return null;
        if (view.riichi() != null && view.riichi().focus() != null) {
            var focus = view.riichi().focus();
            var area = focus.declaration() ? ChineseTableScene.Area.HAND : ChineseTableScene.Area.RIVER;
            for (var piece : board.pieces) {
                if (piece.area() == area && piece.seat() == focus.seat() && piece.index() == focus.index()) {
                    return controller.project(piece.position(), screen.width, screen.height);
                }
            }
        } else if (view.scored() != null && game.focus() >= 0) {
            var area = game.robKongFocus() ? ChineseTableScene.Area.HAND : ChineseTableScene.Area.RIVER;
            for (var piece : board.pieces) {
                if (piece.area() == area && piece.tile() == game.focus()) {
                    return controller.project(piece.position(), screen.width, screen.height);
                }
            }
        }
        if (!action.tiles().isEmpty()) {
            var pt = projectHandTile(action.tiles().getFirst());
            if (pt != null) return pt;
        }
        if ((action.name().equals("tsumo") || action.name().equals("win")) && view.viewer() >= 0) {
            int drawn = game.seats().get(view.viewer()).drawn();
            var pt = projectHandTile(drawn);
            if (pt != null) return pt;
        }
        if (action.name().equals("abort_nine") && view.viewer() >= 0) {
            return controller.project(TableGeometry.orient(0, TableGeometry.FELT_Y + 0.08,
                RiichiTableScene.HAND_Z, view.viewer()), screen.width, screen.height);
        }
        return controller.project(new Vec3d(0, TableGeometry.FELT_Y + 0.045, 0), screen.width, screen.height);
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
        boolean animated = controller.settings.animations;
        var discard = animator.activeDiscard(now, animated);
        var draw = animator.activeDraw(now, animated);
        TableDeal deal = animated && animator.dealing(now) ? animator : null;
        boolean foregroundHand = hand != null && !screen.showingPointChanges();
        immersive.render(board.state, discard == null ? Tile.ABSENT : discard.tile(), deal, now, foregroundHand,
            controller.settings.showRiver, controller.settings.show(TableSettings.Information.TURN), animator, animated,
            hovered, controller.settings);
        GlStateManager.disableDepth();
        if (!holeWall && !tileBag) ImmersiveConsole.render(view, board.state, controller.settings, TablePointDisplay.active(controller.pos));
        if (foregroundHand) hand.draw(selection, hovered, deal, now, draw == null ? Tile.ABSENT : draw.tile(), controller.settings);
        if (discard != null && controller.settings.showRiver) {
            double progress = Math.clamp((now - discard.started()) / (double) discard.duration(), 0, 1);
            var oldSeat = discard.before().seats().get(discard.seat());
            TableHand.Point source = null;
            int sourceWidth = hand == null ? 0 : hand.tileWidth();
            if (discard.seat() == view.viewer() && hand != null) {
                var oldHand = new TableHand(discard.before(), view.riichi() == null ? 770 : TableHand.LIVE_IMMERSIVE_BOTTOM, appearance);
                source = oldHand.point(discard.tile());
                sourceWidth = oldHand.tileWidth();
            }
            double opponentX = TableImmersiveTable.discardSourceX(oldSeat, discard.seat(), view.viewer(),
                board.state.players(), discard.tile(), discard.tsumogiri());
            immersive.discard(discard.tile(), source, sourceWidth, opponentX, discard.tsumogiri(), discard.riichi(), progress);
        }
        if (foregroundHand && draw != null) {
            var target = hand.point(draw.tile());
            if (target != null) {
                double fraction = Math.clamp((now - draw.started()) / (double) draw.duration(), 0, 1);
                double smooth = ImmersiveMotion.smooth(fraction);
                int w = Math.max(16, (int) Math.round(20 + (hand.tileWidth() - 20) * smooth));
                int px = (int) Math.round(640 + (target.x() - 640) * smooth);
                int py = (int) Math.round(290 + (target.y() - 290) * smooth - Math.sin(Math.PI * fraction) * 22);
                hand.drawFlyingTile(draw.tile(), px, py, w, glassTile.test(draw.tile()));
            }
        }
        GlStateManager.popMatrix();
        GlStateManager.clear(GL11.GL_DEPTH_BUFFER_BIT);
        GlStateManager.disableDepth();
    }

    void renderStatuses(int width, int height) {
        if (board == null || view == null) return;
        long now = Minecraft.getSystemTime();
        boolean animated = controller.settings.animations;
        var font = Minecraft.getMinecraft().fontRenderer;
        if (animated && animator.dealing(now)) {
            String key = controller.immersive() ? "ui.mchjong.dealing.immersive" : "ui.mchjong.dealing";
            MahjongUi.centered(I18n.format(key), width / 2, controller.immersive() ? top() + (int) (46 * scale()) : 84,
                width - 24, MahjongUi.MUTED);
            return;
        }
        if (!controller.immersive() && handlingDrag.available()) {
            var target = controller.project(handlingDrag.destination(), width, height);
            handlingDrag.renderOverlay(target, width, height, screen.mouseXPosition(), screen.mouseYPosition());
        }
        int statusY = controller.immersive() ? top() + (int) (180 * scale()) : Math.max(88, height / 2 - 20);
        if (view.scored() != null) {
            var game = view.scored();
            if (!view.settlement() && view.exitVote() == null) {
                if (view.paused()) {
                    MahjongUi.centered(I18n.format(view.variant() + ".mchjong.paused"),
                        width / 2, statusY, width - 24, MahjongUi.NEGATIVE);
                    statusY += 13;
                } else if (game.responded()) {
                    MahjongUi.centered(I18n.format(view.variant() + ".mchjong.responded"),
                        width / 2, statusY, width - 24, MahjongUi.MUTED);
                    statusY += 13;
                }
            }
            if ("mcr".equals(view.variant())
                && ("INITIAL_FLOWERS".equals(game.phase()) || "REPLACE_FLOWER".equals(game.phase()))) {
                MahjongUi.centered(I18n.format("mcr.mchjong.flower_replacement", screen.name(game.turn())),
                    width / 2, statusY, width - 24, MahjongUi.GOLD);
                statusY += 13;
            }
            if ("sichuan".equals(view.variant()) && !game.multiWinClaims().isEmpty()) {
                for (var claim : game.multiWinClaims()) {
                    var names = String.join(" / ", claim.winners().stream().map(screen::name).toList());
                    String text = I18n.format("ui.mchjong.annotation",
                        I18n.format("sichuan.mchjong.multiple_winners", names), screen.tileLabel(claim.tile()));
                    MahjongUi.centered(text, width / 2, statusY, width - 24, MahjongUi.POSITIVE);
                    statusY += 13;
                }
            }
        }
        if (!animated) return;
        var cues = animator.cues(now);
        if (cues.isEmpty()) return;
        int y = statusY;
        for (var cue : cues) {
            long elapsed = now - cue.started();
            float enter = Math.clamp(elapsed / 200f, 0f, 1f);
            float easeOut = 1f - (1f - enter) * (1f - enter);
            float leave = Math.clamp((elapsed - 800f) / 300f, 0f, 1f);
            float alpha = easeOut * (1f - leave * leave);
            if (alpha <= 0.03f) continue;
            int a = Math.clamp(Math.round(alpha * 255f), 0, 255);
            int color = (a << 24) | (MahjongUi.GOLD & 0x00ffffff);
            String caption = screen.name(cue.seat()) + "  " + I18n.format(cue.key());
            int slide = Math.round((1f - easeOut) * 24f);
            GlStateManager.enableBlend();
            font.drawStringWithShadow(caption, (width - font.getStringWidth(caption)) / 2f - slide, y, color);
            GlStateManager.disableBlend();
            y += 13;
        }
    }

    RiichiDrawReveal.Rect seatedHandBounds(int seat, int width, int height) {
        if (board == null || view == null) return null;
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE;
        for (var piece : board.pieces) {
            if (piece.seat() != seat || piece.area() != ChineseTableScene.Area.HAND) continue;
            var pos = seat == view.viewer() ? SeatedLean.center(piece, controller.lean()) : piece.position();
            var pt = controller.project(pos, width, height);
            if (pt == null) continue;
            int px = Math.round(pt.x()), py = Math.round(pt.y());
            minX = Math.min(minX, px - 6);
            maxX = Math.max(maxX, px + 6);
            minY = Math.min(minY, py - 10);
            maxY = Math.max(maxY, py + 10);
        }
        return minX == Integer.MAX_VALUE ? null : new RiichiDrawReveal.Rect(minX, minY, maxX - minX, maxY - minY);
    }

    RiichiDrawReveal.Rect immersiveHandBounds(int seat) {
        if (board == null || view == null) return null;
        if (seat == view.viewer() && hand != null) {
            int top = top() + (int) Math.round(hand.top() * scale());
            return new RiichiDrawReveal.Rect(margin(), top, screen.width - 2 * margin(), screen.height - top);
        }
        int side = TableBoard.side(seat, view.viewer(), board.state.players());
        double s = scale();
        int m = margin(), t = top();
        return switch (side) {
            case 1 -> new RiichiDrawReveal.Rect(m + (int) Math.round(980 * s), t + (int) Math.round(250 * s),
                (int) Math.round(140 * s), (int) Math.round(220 * s));
            case 2 -> new RiichiDrawReveal.Rect(m + (int) Math.round(420 * s), t + (int) Math.round(52 * s),
                (int) Math.round(440 * s), (int) Math.round(64 * s));
            case 3 -> new RiichiDrawReveal.Rect(m + (int) Math.round(160 * s), t + (int) Math.round(250 * s),
                (int) Math.round(140 * s), (int) Math.round(220 * s));
            default -> null;
        };
    }

    void hud(int toolbarLeft) {
        hud.render(view, board.state, toolbarLeft);
    }
}
