package top.skyeyefast.mchjong.legacy;

import java.util.ArrayList;
import java.util.List;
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
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.Tile;

@Mod.EventBusSubscriber(modid = MchjongLegacy.ID, value = Side.CLIENT)
public final class TableRenderer {
    private static final double LIFT = .035;

    private final TableScreen screen;
    final TableHud hud;
    private final TableEntity table;
    private final TableWorldScene scene;
    final TableViewController controller;
    final TableAnimator animator;
    final TableHandlingDrag handlingDrag = new TableHandlingDrag();
    final TableDice dice;
    private TableView view;
    private TableImmersiveTable immersive;
    private TableHand hand;
    private int hovered = Tile.ABSENT;
    private HandMarks marks = HandMarks.NONE;
    /** The top tile of the heap to shuffle. */
    private int heap = -1;

    /** Marks the tiles this player points at, selects or drags in the shared picture of the table. */
    private final TableWorldScene.Overlay overlay = new TableWorldScene.Overlay() {
        @Override public boolean dragging() { return handlingDrag.dragging(); }
        @Override public Vec3d offset(TableAnimator.Sample sample) { return handlingDrag.offset(sample); }

        @Override public double lift(TableAnimator.Sample sample) {
            return own(sample) && (marks.raised().contains(sample.tile())
                || view.riichi() != null && sample.tile() == hovered) ? LIFT : 0;
        }

        @Override public int outline(TableAnimator.Sample sample) {
            var focus = board().state.focus();
            if (sample.area() == ChineseTableScene.Area.RIVER && focus != null && sample.tile() == focus.tile())
                return MahjongUi.GOLD;
            if (own(sample) && marks.color(sample.tile()) != 0) return marks.color(sample.tile());
            if (controller.settings.highlightTiles) {
                if (handlingDrag.dragging())
                    return handlingDrag.offset(sample).equals(Vec3d.ZERO) ? 0 : MahjongUi.POSITIVE;
                if (source(sample)) return MahjongUi.GOLD;
                int piece = view.freePlay() == null ? 0 : screen.freePlayMark(sample);
                if (piece != 0) return piece;
            }
            return sample.area() != ChineseTableScene.Area.HAND && !sample.back()
                && controller.settings.matches(sample.tile(), hovered) ? MahjongUi.POSITIVE : 0;
        }

        private boolean own(TableAnimator.Sample sample) {
            return sample.area() == ChineseTableScene.Area.HAND && sample.seat() == view.viewer() && sample.tile() >= 0;
        }

        /** The tiles to take next, for Riichi once they lie still and only the top one of a heap. */
        private boolean source(TableAnimator.Sample sample) {
            if (!handlingDrag.isSource(sample)) return false;
            return view.riichi() == null || !animator.moving(Minecraft.getSystemTime(), controller.settings.animations)
                && (sample.area() != ChineseTableScene.Area.LOOSE || !handlingDrag.type().equals("shuffle") || sample.index() == heap);
        }
    };

    TableRenderer(TableScreen screen, TableEntity table) {
        this.screen = screen;
        this.table = table;
        hud = new TableHud(screen);
        controller = new TableViewController(table.getPos());
        scene = ClientTable.of(table).scene;
        animator = scene.animator;
        dice = scene.dice;
    }

    boolean live() { return view != null && scene.live(); }
    TableAppearance appearance() { return scene.appearance(); }
    TileGui tileGui(MahjongVariant variant) {
        return new TileGui(appearance(), TileFaces.of(variant, appearance()), scene.glassTile());
    }
    int hovered() { return hovered; }
    TableBoard board() { return scene.board(); }
    boolean tileBag() { return scene.tileBag(); }
    double currentBagHeight() { return scene.bagHeight(Minecraft.getSystemTime()); }

    boolean hasDrawers(BlockPos pos) {
        return controller.pos.equals(pos) && view != null && view.drawers() != null;
    }

    /** Follows the shared scene after it took a new view of this table. */
    void update(TableView next) {
        // Keep projecting the authorized table behind the unified settlement frame for every variant.
        if (next.viewer() < 0 || !scene.live()) {
            view = null;
            hand = null;
            handlingDrag.clearDrag();
            controller.seat(-1);
            return;
        }
        view = next;
        controller.seat(next.viewer());
        handlingDrag.update(next, scene.tileBag());
        rebuildHand();
    }

    void refresh() {
        scene.update(view, table);
        update(view);
    }

    void reorder() {
        scene.reorder();
        rebuildHand();
    }

    private void rebuildHand() {
        var state = board().state;
        immersive = new TableImmersiveTable(state, appearance());
        immersive.washizu(scene.holeWall(), scene.tileBag(), scene.glassTile());
        immersive.sticks(scene::stick);
        // At the settlement every hand lies on the table, clear of the buttons.
        hand = view.settlement() || state.seats().get(view.viewer()).hand().isEmpty() ? null
            : new TableHand(state, TableHand.LIVE_IMMERSIVE_BOTTOM, appearance());
        if (hand != null) hand.glassTiles(scene.glassTile());
        heap = board().pieces.stream().filter(piece -> piece.area() == ChineseTableScene.Area.LOOSE)
            .max(java.util.Comparator.comparingDouble(piece -> piece.position().y)).map(ChineseTableScene.Piece::index).orElse(-1);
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

    private void renderWorld(float partial) {
        if (scene.refresh(table)) rebuildHand();
        dice.updateArea(scene.panel(), board().state.dealer(), p -> controller.project(p, screen.width, screen.height));
        var mc = Minecraft.getMinecraft();
        var eye = mc.getRenderViewEntity();
        if (eye == null) return;
        var pos = controller.pos;
        int light = mc.world.getCombinedLight(pos, 0);
        mc.entityRenderer.enableLightmap();
        net.minecraft.client.renderer.OpenGlHelper.setLightmapTextureCoords(
            net.minecraft.client.renderer.OpenGlHelper.lightmapTexUnit, light & 0xFFFF, light >>> 16);
        GlStateManager.pushMatrix();
        try {
            GlStateManager.translate(pos.getX() + .5 - eye.lastTickPosX - (eye.posX - eye.lastTickPosX) * partial,
                pos.getY() + TableGeometry.FELT_Y + .001 - eye.lastTickPosY - (eye.posY - eye.lastTickPosY) * partial,
                pos.getZ() + .5 - eye.lastTickPosZ - (eye.posZ - eye.lastTickPosZ) * partial);
            scene.draw(overlay, controller.lean());
        } finally {
            GlStateManager.popMatrix();
            mc.entityRenderer.disableLightmap();
        }
    }

    void invalidate() { scene.invalidate(); }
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
        if (!live() || tile < 0) return null;
        for (var piece : board().pieces) {
            if (piece.area() == ChineseTableScene.Area.HAND && piece.seat() == view.viewer() && piece.tile() == tile) {
                return controller.project(SeatedLean.center(piece, controller.lean()), screen.width, screen.height);
            }
        }
        return null;
    }

    TableProjection.Point projectFocusOrAction(TableView view, TableView.Game game, TableView.Action action) {
        if (!live()) return null;
        if (view.riichi() != null && view.riichi().focus() != null) {
            var focus = view.riichi().focus();
            var area = focus.declaration() ? ChineseTableScene.Area.HAND : ChineseTableScene.Area.RIVER;
            for (var piece : board().pieces) {
                if (piece.area() == area && piece.seat() == focus.seat() && piece.index() == focus.index()) {
                    return controller.project(piece.position(), screen.width, screen.height);
                }
            }
        } else if (view.scored() != null && game.focus() >= 0) {
            // The declared tile itself is hidden, so the line leads to the declarer's hand.
            boolean kong = game.robbableKong();
            for (var piece : board().pieces) {
                if (kong ? piece.area() == ChineseTableScene.Area.HAND && piece.seat() == game.turn()
                        : piece.area() == ChineseTableScene.Area.RIVER && piece.tile() == game.focus()) {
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
        if (!controller.immersive()) return controller.pick(board(), x, y, screen.width, screen.height);
        return hand == null ? Tile.ABSENT : hand.pick((x - margin()) / scale(), (y - top()) / scale(), marks.raised()::contains);
    }

    /** Marks the own tile under the pointer. */
    void hover(int tile) { if (hovered != tile) { hovered = tile; invalidate(); } }

    /** The width of an own tile on the immersive table in interface pixels. */
    int handTileWidth() { return hand == null ? 28 : Math.max(8, (int) Math.round(hand.tileWidth() * scale())); }

    double handCenter(int id) {
        if (controller.immersive() && hand != null) return margin() + hand.centerX(id) * scale();
        return controller.handCenter(board(), id, screen.width, screen.height);
    }

    /** The table behind a page or a dialog, which nobody points at. */
    void draw() {
        hover(Tile.ABSENT);
        draw(HandMarks.NONE, Tile.ABSENT);
    }

    /** @param dragged a hand tile that follows the pointer instead of standing in the hand */
    void draw(HandMarks marks, int dragged) {
        if (controller.immersive() && scene.refresh(table)) rebuildHand();
        if (!this.marks.equals(marks)) { this.marks = marks; invalidate(); }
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
        boolean foregroundHand = hand != null;
        immersive.render(board().state, discard == null ? Tile.ABSENT : discard.tile(), deal, now, foregroundHand,
            controller.settings.showRiver, controller.settings.show(TableSettings.Information.TURN), animator, animated,
            hovered, controller.settings);
        GlStateManager.disableDepth();
        if (!scene.holeWall() && !scene.tileBag()) ImmersiveConsole.render(view, board().state, controller.settings, TablePointDisplay.active(controller.pos));
        var source = immersive.drawSource();
        if (foregroundHand) hand.draw(marks, hovered, deal, source, now,
            dragged >= 0 ? dragged : draw == null ? Tile.ABSENT : draw.tile(), controller.settings);
        if (discard != null && controller.settings.showRiver) {
            double progress = Math.clamp((now - discard.started()) / (double) discard.duration(), 0, 1);
            var oldSeat = discard.before().seats().get(discard.seat());
            TableHand.Point origin = null;
            int sourceWidth = hand == null ? 0 : hand.tileWidth();
            if (discard.seat() == view.viewer() && hand != null) {
                var oldHand = new TableHand(discard.before(), TableHand.LIVE_IMMERSIVE_BOTTOM, appearance());
                origin = oldHand.point(discard.tile());
                sourceWidth = oldHand.tileWidth();
            }
            double opponentX = TableImmersiveTable.discardSourceX(oldSeat, discard.seat(), view.viewer(),
                board().state.players(), discard.tile(), discard.tsumogiri());
            immersive.discard(discard.tile(), origin, sourceWidth, opponentX, discard.tsumogiri(), discard.riichi(), progress);
        }
        if (foregroundHand && draw != null) {
            var target = hand.point(draw.tile());
            if (target != null) {
                double fraction = Math.clamp((now - draw.started()) / (double) draw.duration(), 0, 1);
                double smooth = ImmersiveMotion.smooth(fraction);
                int w = Math.max(16, (int) Math.round(20 + (hand.tileWidth() - 20) * smooth));
                int px = (int) Math.round(source.x() + (target.x() - source.x()) * smooth);
                int py = (int) Math.round(source.y() + (target.y() - source.y()) * smooth - Math.sin(Math.PI * fraction) * 22);
                hand.drawFlyingTile(draw.tile(), px, py, w, scene.glassTile().test(draw.tile()));
            }
        }
        GlStateManager.popMatrix();
        GlStateManager.clear(GL11.GL_DEPTH_BUFFER_BIT);
        GlStateManager.disableDepth();
    }

    private record Caption(String text, int color, long called) {}

    private List<Caption> captions(long now) {
        var result = new ArrayList<Caption>();
        if (controller.settings.animations && animator.dealing(now)) {
            result.add(new Caption(I18n.format(controller.immersive() ? "ui.mchjong.dealing.immersive" : "ui.mchjong.dealing"),
                MahjongUi.MUTED, -1));
            return result;
        }
        var game = view.scored();
        if (view.freePlay() != null && (view.paused() || view.dealWaitTicks() > 0)) {
            result.add(new Caption(I18n.format(view.paused() ? "legacy.mchjong.paused" : "ui.mchjong.dealing"),
                view.paused() ? MahjongUi.NEGATIVE : MahjongUi.MUTED, -1));
        } else if (game != null) {
            if (view.paused()) result.add(new Caption(I18n.format(view.variant() + ".mchjong.paused"), MahjongUi.NEGATIVE, -1));
            else if (game.responded()) result.add(new Caption(I18n.format(view.variant() + ".mchjong.responded"), MahjongUi.MUTED, -1));
            else if ("mcr".equals(view.variant())
                && ("INITIAL_FLOWERS".equals(game.phase()) || "REPLACE_FLOWER".equals(game.phase())))
                result.add(new Caption(I18n.format("mcr.mchjong.flower_replacement", screen.name(game.turn())), MahjongUi.GOLD, -1));
            if ("sichuan".equals(view.variant())) for (var claim : game.multiWinClaims()) {
                var names = String.join(" / ", claim.winners().stream().map(screen::name).toList());
                result.add(new Caption(I18n.format("ui.mchjong.annotation",
                    I18n.format("sichuan.mchjong.multiple_winners", names), screen.tileLabel(claim.tile())), MahjongUi.POSITIVE, -1));
            }
        }
        if (controller.settings.animations) for (var cue : animator.cues(now))
            result.add(new Caption(screen.name(cue.seat()) + "  " + I18n.format(cue.key()), MahjongUi.GOLD, cue.started()));
        return result;
    }

    /** What the table is doing and the calls, in the widest free part of the middle. */
    void renderStatuses(List<RiichiDrawReveal.Rect> occupied) {
        if (!live()) return;
        long now = Minecraft.getSystemTime();
        var captions = captions(now);
        if (captions.isEmpty()) return;
        var font = Minecraft.getMinecraft().fontRenderer;
        int span = captions.stream().mapToInt(caption -> font.getStringWidth(caption.text())).max().orElse(0);
        var bounds = TableStatusLayout.of(screen.width, screen.height, span, (captions.size() - 1) * 13 + 9, 4, occupied);
        if (bounds == null) return;
        int center = bounds.left() + bounds.width() / 2, y = bounds.top();
        for (var caption : captions) {
            float alpha = 1, slide = 0;
            if (caption.called() >= 0) {
                // A call slides in as brass words on their own, then fades before the cue expires.
                float enter = UiMotion.progress(now, caption.called(), 200);
                float leave = UiMotion.progress(now, caption.called() + 800, 300);
                alpha = UiMotion.alpha(enter) * (1 - leave * leave);
                slide = UiMotion.slideOffset(enter, 24);
            }
            int width = Math.min(bounds.width(), font.getStringWidth(caption.text()));
            MahjongUi.text(caption.text(), center - width / 2 - Math.round(slide), y, bounds.width(),
                MahjongUi.fade(caption.color(), alpha), true);
            y += 13;
        }
    }

    /** Where to take the next tiles, and what to do with them. */
    void renderHandling(int mouseX, int mouseY, boolean clock) {
        if (live() && !controller.immersive() && handlingDrag.available())
            handlingDrag.renderOverlay(controller, screen.width, screen.height, mouseX, mouseY, view.riichi() != null, clock);
    }

    /** Where a hand lies on the screen, or null when none of it can be seen. */
    RiichiDrawReveal.Rect handBounds(int seat) {
        if (!live()) return null;
        return controller.immersive() ? canvas(immersive.exposedHand(seat)) : seatedHandBounds(seat, 0);
    }

    /** Where the controls keep clear of the own hand, a raised tile included, or null while it is out of sight. */
    RiichiDrawReveal.Rect privateHand() {
        if (!live()) return null;
        if (!controller.immersive()) return seatedHandBounds(view.viewer(), LIFT);
        int top = immersiveHandTop();
        return new RiichiDrawReveal.Rect(margin(), top, screen.width - 2 * margin(), screen.height - top);
    }

    /** The middle of the own hand across the screen. */
    int handCenterX() {
        if (controller.immersive()) return hand == null ? screen.width / 2 : margin() + (int) Math.round(hand.centerX() * scale());
        var bounds = privateHand();
        return bounds == null ? screen.width / 2 : bounds.left() + bounds.width() / 2;
    }

    private RiichiDrawReveal.Rect seatedHandBounds(int seat, double lift) {
        var pieces = board().pieces.stream()
            .filter(piece -> piece.seat() == seat && piece.area() == ChineseTableScene.Area.HAND).toList();
        boolean standing = pieces.stream().anyMatch(piece -> !piece.flat());
        float lean = seat == view.viewer() ? controller.lean() : 0;
        double left = Double.POSITIVE_INFINITY, top = Double.POSITIVE_INFINITY, right = 0, bottom = 0;
        for (var piece : pieces) {
            if (standing && piece.flat()) continue;
            var center = SeatedLean.center(piece, lean);
            var size = piece.dimensions();
            double yaw = Math.toRadians(piece.yaw()), pitch = Math.toRadians(SeatedLean.pitch(piece, lean));
            for (int x = -1; x <= 1; x += 2) for (int y = -1; y <= 1; y += 2) for (int z = -1; z <= 1; z += 2) {
                double w = x * size.width() / 2, h = y * size.height() / 2, d = z * size.depth() / 2;
                double depth = h * Math.sin(pitch) + d * Math.cos(pitch);
                var corner = center.add(w * Math.cos(yaw) + depth * Math.sin(yaw),
                    h * Math.cos(pitch) - d * Math.sin(pitch), depth * Math.cos(yaw) - w * Math.sin(yaw));
                for (double raised = 0; ; raised = lift) {
                    var point = controller.project(corner.add(0, raised, 0), screen.width, screen.height);
                    if (point != null) {
                        left = Math.min(left, point.x()); right = Math.max(right, point.x());
                        top = Math.min(top, point.y()); bottom = Math.max(bottom, point.y());
                    }
                    if (raised == lift || piece.flat()) break;
                }
            }
        }
        if (left >= screen.width || right <= 0 || top >= screen.height || bottom <= 0) return null;
        int x = (int) Math.max(0, Math.floor(left)), y = (int) Math.max(0, Math.floor(top));
        return new RiichiDrawReveal.Rect(x, y, (int) Math.min(screen.width, Math.ceil(right)) - x,
            (int) Math.min(screen.height, Math.ceil(bottom)) - y);
    }

    private RiichiDrawReveal.Rect canvas(RiichiDrawReveal.Rect area) {
        if (area == null) return null;
        double scale = scale();
        int x = (int) Math.floor(margin() + area.left() * scale), y = (int) Math.floor(top() + area.top() * scale);
        return new RiichiDrawReveal.Rect(x, y, (int) Math.ceil(area.width() * scale), (int) Math.ceil(area.height() * scale));
    }

    /** The plates and the immersive centre, which nothing should cover, and with {@code rivers} the immersive rivers. */
    List<RiichiDrawReveal.Rect> occupied(boolean rivers) {
        var result = new ArrayList<>(hud.areas);
        if (live() && controller.immersive()) {
            result.add(canvas(immersive.center()));
            if (rivers && controller.settings.showRiver)
                for (int seat = 0; seat < board().state.players(); seat++) result.add(canvas(immersive.riverArea(seat)));
        }
        return result;
    }

    boolean overPlate(int x, int y) {
        return hud.areas.stream().anyMatch(area -> x >= area.left() && x < area.right() && y >= area.top() && y < area.bottom());
    }

    void hud(int toolbarLeft) {
        hud.render(view, board().state, toolbarLeft);
    }
}
