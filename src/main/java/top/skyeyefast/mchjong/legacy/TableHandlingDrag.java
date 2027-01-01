package top.skyeyefast.mchjong.legacy;

import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.resources.I18n;
import net.minecraft.util.math.Vec3d;
import top.skyeyefast.mchjong.engine.ManualHandlingView;

/** Physical drag gesture handling for manual tables (shuffle, build wall, take packet/draw, collect). */
final class TableHandlingDrag extends Gui {
    private String type = "";
    private int actionIndex = -1;
    private long decision = -1;
    private int viewer = -1;
    private double wallZ = RiichiTableScene.WALL_Z;
    private double handZ = RiichiTableScene.HAND_Z;
    private boolean bag;
    private String phase = "";
    private List<Integer> sources = List.of();
    private boolean active;
    private Vec3d start;
    private Vec3d pointer;

    boolean available() { return actionIndex >= 0 && viewer >= 0; }
    boolean dragging() { return active && start != null && pointer != null; }
    int actionIndex() { return actionIndex; }
    long decision() { return decision; }
    String type() { return type; }

    void update(TableView view, boolean tileBag) {
        if (view == null || view.game() == null || view.game().handling() == null || view.viewer() < 0
            || view.exitVote() != null || view.paused()) {
            clearState();
            return;
        }
        var game = view.game();
        ManualHandlingView handling = game.handling();
        if (active && game.decision() != decision) clearDrag();
        viewer = view.viewer();
        decision = game.decision();
        phase = game.phase();
        bag = tileBag;
        var dims = TileDimensions.of(top.skyeyefast.mchjong.engine.MahjongVariant.valueOf(
            view.variant().toUpperCase(java.util.Locale.ROOT)));
        int stacks = game.wall().size() / 8;
        wallZ = view.riichi() != null ? RiichiTableScene.WALL_Z
            // The walls of 108 tiles differ in length; the longer ones have fourteen stacks.
            : view.variant().equals("sichuan") ? ChineseTableLayout.wallZ(dims, 14, 7)
            : ChineseTableLayout.wallZ(dims, stacks, view.variant().equals("mcr") ? 8 : stacks / 2);
        handZ = view.riichi() != null ? RiichiTableScene.HAND_Z : ChineseTableLayout.handZ(dims);
        sources = view.riichi() == null ? game.handlingSources()
            : java.util.stream.IntStream.range(handling.sourceSlot(), handling.sourceSlot() + handling.packetSize()).boxed().toList();
        actionIndex = -1;
        type = "";
        for (int i = 0; i < game.actions().size(); i++) {
            String name = game.actions().get(i).name();
            if (isPhysical(name)) {
                actionIndex = i;
                type = name;
                break;
            }
        }
        if (actionIndex < 0) clearDrag();
    }

    private static boolean isPhysical(String name) {
        return switch (name) {
            case "shuffle", "build_wall", "take_packet", "draw", "next" -> true;
            default -> false;
        };
    }

    private void clearState() {
        actionIndex = -1;
        type = "";
        decision = -1;
        viewer = -1;
        phase = "";
        sources = List.of();
        clearDrag();
    }

    void clearDrag() {
        active = false;
        start = null;
        pointer = null;
    }

    boolean isSource(ChineseTableScene.Piece piece) {
        if (!available() || piece == null) return false;
        return switch (type) {
            case "shuffle" -> piece.area() == ChineseTableScene.Area.LOOSE;
            case "build_wall" -> piece.area() == ChineseTableScene.Area.LOOSE && piece.seat() == viewer;
            case "take_packet", "draw" -> piece.area() == ChineseTableScene.Area.WALL
                && sources.contains(piece.index()) && piece.tile() < 0;
            case "next" -> piece.seat() == viewer && piece.area() != ChineseTableScene.Area.WALL;
            default -> false;
        };
    }

    boolean isSource(TableAnimator.Sample sample) {
        if (!available() || sample == null) return false;
        return switch (type) {
            case "shuffle" -> sample.area() == ChineseTableScene.Area.LOOSE;
            case "build_wall" -> sample.area() == ChineseTableScene.Area.LOOSE && sample.seat() == viewer;
            case "take_packet", "draw" -> sample.area() == ChineseTableScene.Area.WALL
                && sources.contains(sample.index()) && sample.tile() < 0;
            case "next" -> sample.seat() == viewer && sample.area() != ChineseTableScene.Area.WALL;
            default -> false;
        };
    }

    void begin(Vec3d feltPoint) {
        if (!available() || feltPoint == null) return;
        active = true;
        start = pointer = feltPoint;
    }

    void move(Vec3d feltPoint) {
        if (active && feltPoint != null) pointer = feltPoint;
    }

    int release(Vec3d end) {
        int result = active && completes(type, viewer, bag, wallZ, handZ, start, end) ? actionIndex : -1;
        clearDrag();
        return result;
    }

    Vec3d offset(TableAnimator.Sample sample) {
        if (!dragging() || sample == null) return Vec3d.ZERO;
        boolean held = type.equals("shuffle")
            ? sample.area() == ChineseTableScene.Area.LOOSE && sample.position().squareDistanceTo(start) < 0.2
            : isSource(sample);
        return held ? pointer.subtract(start).add(0, 0.05, 0) : Vec3d.ZERO;
    }

    Vec3d destination() {
        double z = type.equals("build_wall") ? wallZ
            : (type.equals("take_packet") || type.equals("draw")) ? handZ : 0;
        return TableGeometry.orient(0, TableGeometry.FELT_Y, z, Math.max(0, viewer));
    }

    static boolean completes(String type, int viewer, boolean bag, double wallZ, double handZ,
                             Vec3d start, Vec3d end) {
        if (type == null || type.isEmpty() || start == null || end == null
            || !Double.isFinite(start.x) || !Double.isFinite(start.z)
            || !Double.isFinite(end.x) || !Double.isFinite(end.z)
            || start.squareDistanceTo(end) < 0.0144) return false;
        if (type.equals("shuffle") && bag) return Math.abs(end.x) <= 0.3 && Math.abs(end.z) <= 0.3;
        if (type.equals("shuffle")) return Math.abs(end.x) < 0.8 && Math.abs(end.z) < 0.8 && start.squareDistanceTo(end) >= 0.09;
        if (type.equals("next")) return Math.abs(end.x) < 0.65 && Math.abs(end.z) < 0.65;
        Vec3d local = TableGeometry.orient(end.x, end.y, end.z, (4 - viewer) % 4);
        double destZ = type.equals("build_wall") ? wallZ : handZ;
        return Math.abs(local.x) <= 1.05 && Math.abs(local.z - destZ) <= 0.30;
    }

    String helpKey() {
        return switch (phase) {
            case "SHUFFLE" -> bag ? "handling.mchjong.bag" : "handling.mchjong.shuffle";
            case "BUILD_WALL" -> "handling.mchjong.wall";
            case "DEAL", "DRAW", "INITIAL_FLOWERS", "REPLACE_FLOWER" -> bag ? "handling.mchjong.take_bag" : "handling.mchjong.take";
            case "HAND_END", "MATCH_END" -> "handling.mchjong.collect";
            // Sichuan mahjong has no phase of its own for a draw.
            default -> type.equals("draw") ? "handling.mchjong.take" : "handling.mchjong.wait";
        };
    }

    /** Draws the help, and while tiles are held the place to drop them. */
    void renderOverlay(TableViewController controller, int width, int height, int mouseX, int mouseY, boolean riichi, boolean clock) {
        var target = dragging() ? controller.project(destination(), width, height) : null;
        if (target != null) {
            double scale = controller.scale(destination(), height);
            int hw = Math.clamp(Math.round(scale * .45), 36, Math.max(36, Math.min(120, width / 4)));
            int hh = Math.clamp(Math.round(scale * .12), 12, 28);
            int tx = Math.round(target.x()), ty = Math.round(target.y());
            drawRect(tx - hw, ty - hh, tx + hw, ty + hh, 0x443c8c68);
            MahjongUi.outline(tx - hw, ty - hh, hw * 2, hh * 2, MahjongUi.POSITIVE);
            drawHorizontalLine(Math.min(mouseX, tx), Math.max(mouseX, tx), mouseY, MahjongUi.POSITIVE);
            drawVerticalLine(tx, Math.min(mouseY, ty), Math.max(mouseY, ty), MahjongUi.POSITIVE);
        }
        String help = I18n.format(helpKey());
        if (!riichi) {
            if (!clock) MahjongUi.text(help, 8, height - 11, width - 16, MahjongUi.MUTED, false);
            return;
        }
        var font = Minecraft.getMinecraft().fontRenderer;
        var lines = font.listFormattedStringToWidth(help, width - 24);
        int y = height - 29 - lines.size() * 10;
        for (String line : lines) {
            drawCenteredString(font, line, width / 2, y, MahjongUi.GOLD);
            y += 10;
        }
    }
}
