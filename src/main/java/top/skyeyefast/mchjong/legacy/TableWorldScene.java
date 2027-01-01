package top.skyeyefast.mchjong.legacy;

import java.util.List;
import java.util.function.IntPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import top.skyeyefast.mchjong.config.PresetArchives.Kind;
import top.skyeyefast.mchjong.engine.RiichiView;
import top.skyeyefast.mchjong.engine.Tile;

/** The moving picture of one running table: the same tiles behind an open table screen and in the block renderer. */
final class TableWorldScene {
    /** What an open table screen adds to the tiles while its player aims, selects and drags. */
    interface Overlay {
        Overlay NONE = new Overlay() {};
        /** The tiles follow the pointer, so they change in every frame. */
        default boolean dragging() { return false; }
        default Vec3d offset(TableAnimator.Sample sample) { return Vec3d.ZERO; }
        default double lift(TableAnimator.Sample sample) { return 0; }
        default int outline(TableAnimator.Sample sample) { return 0; }
    }

    private final BlockPos pos;
    final TableAnimator animator = new TableAnimator();
    final TableDice dice = new TableDice();
    private final TableSettings settings = TableSettings.get();
    private TableView view;
    private TableBoard board;
    private TableAppearance appearance = TableAppearance.EMPTY;
    private TileFaces faces;
    private boolean automatic, console, holeWall, tileBag;
    private double bagHeight;
    private IntPredicate glassTile = _ -> false;
    private List<WallOpenings.Rail> openings = List.of();
    private TileMesh mesh;
    private ImmersiveTable indicator;
    private Overlay drawn = Overlay.NONE;
    private float lean;
    private boolean moved, river, differences;

    TableWorldScene(BlockPos pos) { this.pos = pos; }

    boolean live() { return board != null; }
    TableView view() { return view; }
    TableBoard board() { return board; }
    TableAppearance appearance() { return appearance; }
    boolean holeWall() { return holeWall; }
    boolean tileBag() { return tileBag; }
    IntPredicate glassTile() { return glassTile; }
    /** The console shows its panel only where no tiles come out of the middle of the table. */
    boolean panel() { return console && !holeWall && !tileBag; }
    double bagHeight(long now) { return animator.bagHeight(bagHeight, now, settings.animations); }

    void clear() {
        view = null;
        board = null;
        animator.reset();
        rebuild();
    }

    void invalidate() { mesh = null; }

    /** Drops everything built from the settings and the equipment. */
    void rebuild() {
        mesh = null;
        indicator = null;
    }

    void update(TableView next, TableEntity table) {
        if (next.lobby() != null || next.riichi() == null && next.scored() == null && next.freePlay() == null) {
            clear();
            return;
        }
        view = next;
        automatic = table.getBlockType() == MchjongLegacy.AUTOMATIC;
        appearance = table.appearance();
        console = automatic || appearance.scorer();
        var riichi = next.riichi();
        tileBag = riichi != null && RiichiTableScene.bagTable(riichi);
        holeWall = riichi != null && riichi.rules().holeWall() && !tileBag;
        bagHeight = tileBag ? RiichiTableScene.bagHeight(riichi) : 0;
        glassTile = riichi == null || !riichi.rules().holeWall()
            ? _ -> false : tile -> tile >= 0 && riichi.rules().glassTile(tile);
        layOut();
        openings = automatic ? WallOpenings.layout(next, board.state) : List.of();
        dice.update(next, board.state);
        animator.accept(next, board, automatic, holeWall, tileBag, Minecraft.getSystemTime());
    }

    /** The hand keeps the order its player gave it, whether or not the table screen is open. */
    private void layOut() {
        List<Integer> hand = null;
        var scored = view.scored();
        if (scored != null && view.viewer() >= 0 && view.viewer() < scored.seats().size()) {
            var own = scored.seats().get(view.viewer());
            hand = ChineseHandOrder.of(pos).apply(own.hand(), own.drawn(), view.incarnation(), scored.handNumber());
        }
        board = new TableBoard(view, FreePlayHandOrder.of(pos).ordered(view.freePlay(), view.incarnation()), console, hand);
        rebuild();
    }

    void reorder() {
        if (board == null) return;
        layOut();
        animator.notifyReorder(board, Minecraft.getSystemTime());
    }

    /** Equipment and the table's view travel in different packets. */
    boolean refresh(TableEntity table) {
        if (board == null) return false;
        boolean scorer = table.getBlockType() == MchjongLegacy.AUTOMATIC || table.appearance().scorer();
        var preset = TileFaces.of(board.state.seats().getFirst().variant(), table.appearance());
        if (appearance.equals(table.appearance()) && preset == faces && scorer == console) return false;
        appearance = table.appearance();
        faces = preset;
        if (scorer != console) update(view, table);
        rebuild();
        return true;
    }

    /** From the block renderer, whose origin is the middle of the table's floor, back to its state. */
    void drawPlaced(TableEntity table) {
        refresh(table);
        GlStateManager.pushMatrix();
        GlStateManager.translate(0, TableGeometry.FELT_Y + .001, 0);
        draw(Overlay.NONE, view.viewer() < 0 ? 0 : SeatedLean.degrees(pos));
        GlStateManager.popMatrix();
        RenderHelper.enableStandardItemLighting();
        GlStateManager.enableLighting();
    }

    /** Draws with the origin on the cloth. Leaves the lighting off. */
    void draw(Overlay overlay, float ownLean) {
        long now = Minecraft.getSystemTime();
        boolean animated = settings.animations, moving = animator.moving(now, animated);
        boolean difference = TablePointDisplay.active(pos);
        if (indicator == null || moving || moved || difference != differences) {
            differences = difference;
            buildIndicator(now, animated);
        }
        if (mesh == null || moving || moved || overlay != drawn || overlay.dragging()
            || lean != ownLean || river != settings.showRiver) {
            drawn = overlay;
            lean = ownLean;
            river = settings.showRiver;
            // The screen may still move the hovered tile, so a drag also needs one more mesh after it ends.
            mesh = buildTiles(overlay, now, animated);
        }
        moved = moving || overlay.dragging();
        if (holeWall) WallOpenings.drawHole();
        else if (tileBag) TileBagRenderer.render(bagHeight(now));
        else WallOpenings.draw(openings, animated && animator.lifting(now)
            || view.freePlay() != null && view.freePlay().dealWaitTicks() > 0);
        var dimensions = TileDimensions.of(board.state.seats().getFirst().variant());
        if (view.freePlay() != null)
            FreePlayTableScene.renderMarkerSticks(view.freePlay().markers().dealer(),
                view.freePlay().markers().repeatCount(), dimensions);
        GlStateManager.pushMatrix();
        GlStateManager.scale(1.0 / 320, 1.0 / 320, 1.0 / 320);
        indicator.draw(null, true);
        if (panel()) TableIndicator.renderText(view, board.state);
        GlStateManager.popMatrix();
        if (dice.hasDice()) {
            RenderHelper.enableStandardItemLighting();
            dice.render(panel(), board.state.dealer());
            RenderHelper.disableStandardItemLighting();
        }
        // Glass blends with everything behind it.
        mesh.draw();
    }

    private void buildIndicator(long now, boolean animated) {
        var state = board.state;
        var variant = state.seats().getFirst().variant();
        indicator = new ImmersiveTable(TileDimensions.of(variant), TileFaces.of(variant));
        if (panel()) {
            boolean playing = view.riichi() != null
                ? view.riichi().phase() == RiichiView.Phase.TURN || view.riichi().phase() == RiichiView.Phase.REACTION
                : view.scored() != null
                    && ("TURN".equals(view.scored().phase()) || "REACTION".equals(view.scored().phase()));
            TableIndicator.render(indicator, state, playing, differences);
        }
        RiichiDeposits.render(indicator, state, panel(), false, animator, animated, now, this::stick);
    }

    /** A declaration shows the stick of the player who made it. Free Play's centre sticks belong to nobody. */
    ClientPresets.Stick stick(int seat) {
        if (board.state.freePlaySticks() > 0 || seat >= view.members().size()) return ClientPresets.stick(false);
        return seat == view.viewer() ? ClientPresets.stick(true)
            : ClientPresets.stick(ClientVoices.forPlayer(Kind.STICK, view.members().get(seat).name()));
    }

    private TileMesh buildTiles(Overlay overlay, long now, boolean animated) {
        var variant = board.state.seats().getFirst().variant();
        var dimensions = TileDimensions.of(variant);
        faces = TileFaces.of(variant, appearance);
        var result = new TileMesh(dimensions, faces, appearance);
        for (var sample : animator.sample(now, animated)) {
            if (sample.area() == ChineseTableScene.Area.RIVER && !river) continue;
            boolean own = sample.area() == ChineseTableScene.Area.HAND && sample.seat() == view.viewer();
            boolean glass = glassTile.test(sample.tile());
            result.place(sample, overlay.offset(sample), overlay.lift(sample), overlay.outline(sample), own ? lean : 0, glass);
            if (glass && sample.seat() != view.viewer()) result.project(sample);
        }
        if (view.freePlay() != null) {
            var markers = view.freePlay().markers();
            result.place(Tile.id(Tile.EAST + markers.roundWind(), 0, false),
                FreePlayTableScene.markerTilePosition(markers.dealer(), dimensions),
                Math.toRadians(markers.dealer() * 90f), -Math.PI / 2, appearance.material() == Equipment.Material.GLASS);
        }
        return result;
    }
}
