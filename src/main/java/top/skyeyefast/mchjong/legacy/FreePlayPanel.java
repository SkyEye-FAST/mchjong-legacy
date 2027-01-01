package top.skyeyefast.mchjong.legacy;

import static top.skyeyefast.mchjong.legacy.MahjongUi.*;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.resources.I18n;
import org.lwjgl.input.Keyboard;
import top.skyeyefast.mchjong.engine.*;

import static top.skyeyefast.mchjong.engine.FreePlayAction.Type.*;

/** Selection is local. All tile movement is confirmed by the server's projected table. */
final class FreePlayPanel extends Gui {
    private static final String ACTION = "free_play.mchjong.action.";
    private final TableScreen screen;
    /** The selected own tiles by their index at the table, in the order they were chosen. */
    private final List<Integer> selected = new ArrayList<>();
    private final List<Control> controls = new ArrayList<>();
    private UUID incarnation;
    private FreePlayView table;
    private int cursor = -1;
    private boolean showWall;
    private boolean flipMode;
    private TableView view;
    /** The piece of the seated table or the own immersive set under the pointer. */
    private ChineseTableScene.Piece hovered;
    private int hoveredMeld = -1;
    private int lastClick = -1;
    private long lastClickAt;
    /** One action waits for its answer; a lost or refused one releases the buttons after a moment. */
    private long pendingUntil;
    /** The markers of a seated player, which the calculator button makes way for. */
    private RiichiDrawReveal.Rect markerArea;

    private record Control(String title, List<Integer> tiles, boolean primary, boolean enabled, Runnable run) {
        Control(String title, Runnable run) { this(title, List.of(), false, true, run); }
    }

    FreePlayPanel(TableScreen screen) {
        this.screen = screen;
    }

    static String profileName(FreePlayProfile profile) {
        String name = I18n.format("variant.mchjong." + profile.variant().key());
        String preset = profile.id().split("/")[1];
        String prefix = switch (profile.variant().key()) {
            case "riichi" -> "rule.mchjong.";
            case "taiwan" -> "taiwan.mchjong.preset.";
            case "sichuan" -> "sichuan.mchjong.rules.preset.";
            default -> null;
        };
        return prefix == null ? name : I18n.format("free_play.mchjong.profile_name", name, I18n.format(prefix + preset));
    }

    MahjongVariant variant() { return VariantDefinitions.freePlayProfile(table.profileId()).orElseThrow().variant(); }
    void clearFlip() { flipMode = false; }

    /** Takes the view the next frame shows. The selection stays with the tiles that are still in the hand. */
    void sync(TableView next) {
        if (!next.incarnation().equals(incarnation) || next.freePlay().dealWaitTicks() > 0) {
            selected.clear();
            cursor = lastClick = -1;
            flipMode = showWall = false;
        }
        view = next;
        incarnation = next.incarnation();
        table = next.freePlay();
        pendingUntil = 0;
        hovered = null;
        hoveredMeld = -1;
        selected.removeIf(index -> tile(index) == Tile.ABSENT);
        if (tile(cursor) == Tile.ABSENT) cursor = -1;
        if (!table.opened()) showWall = false;
        if (wallRemaining(table) == 0) flipMode = showWall = false;
    }

    private boolean busy() { return Minecraft.getSystemTime() < pendingUntil; }

    private void send(FreePlayAction action) { send(table.sequence(), action); }

    private void send(long sequence, FreePlayAction action) {
        if (busy() || view.paused() || view.exitVote() != null) return;
        pendingUntil = Minecraft.getSystemTime() + 1500;
        TableNetwork.choose(screen.inventorySlots.windowId, incarnation, TableNetwork.Kind.FREE_PLAY,
            sequence, action.type().ordinal(), action.arguments());
    }

    void discard(int index, boolean sideways, long sequence) {
        selected.remove(Integer.valueOf(index));
        if (cursor == index) cursor = -1;
        send(sequence, new FreePlayAction(DISCARD, index, sideways ? 1 : 0));
    }

    /** Sends an action that uses up the selected tiles. */
    private void useSelection(FreePlayAction action) {
        clearSelection();
        send(action);
    }

    private void clearSelection() {
        selected.clear();
        cursor = lastClick = -1;
        screen.renderer.invalidate();
    }

    private void option(String key, FreePlayAction.Type type, boolean primary, List<Integer> tiles, int... args) {
        var action = new FreePlayAction(type, args);
        controls.add(new Control(I18n.format(key), tiles, primary, true, () -> send(action)));
    }

    private boolean active() { return view.exitVote() == null && !view.paused() && table.dealWaitTicks() == 0; }

    private static boolean rolled(FreePlayView view) { return !view.dice().isEmpty() && view.dice().getFirst() > 0; }

    private boolean opening() { return !table.opened() && rolled(table) && !table.diceHeld(); }

    private boolean immersive() { return screen.renderer.controller.immersive(); }

    /** Draws the tools, the markers and the actions. Returns the grid of the actions, or null while there are none. */
    ActionGrid draw(int automationWidth, int automationBottom, int leftClearance) {
        if (!active()) return null;
        var self = table.seats().get(table.viewerSeat());
        var renderer = screen.renderer;
        boolean immersive = immersive();
        int width = screen.width, margin = renderer.margin();
        controls.clear();
        if (modal()) controls.add(new Control(I18n.format("gui.back"), () -> showWall = false));
        choices(self, VariantDefinitions.freePlayProfile(table.profileId()).orElseThrow(), opening(), immersive);
        var grid = immersive ? ActionGrid.immersive(controls.size(), renderer, width, leftClearance, 0, false)
            : ActionGrid.seated(controls.size(), width, screen.height, automationWidth, false);
        int left = margin + 4, right = width - margin - 4;
        if (!modal()) {
            int top = TableHud.contentTop(renderer.controller.settings);
            boolean cards = renderer.controller.settings.show(TableSettings.Information.SEAT_CARDS);
            left = immersive ? Math.max(margin + 70, column(tools(self), left, Math.max(automationBottom, renderer.top() + 52) + 6,
                    renderer.top() + (int) (626 * renderer.scale()) - 18, false))
                : column(tools(self), 8, top, screen.height, false);
            right = immersive ? Math.min(right - 66, column(markers(), right,
                    Math.max(renderer.hud.rightBottom(), renderer.top() + 24) + 6, grid.top() - 4, true))
                : column(markers(), width - 8, cards ? top : 32, screen.height, true);
            int bottom = (cards ? top : 32) + markers().size() * 18;
            markerArea = immersive ? null : new RiichiDrawReveal.Rect(right, 0, width - right, bottom);
        }
        // The seated view opens and flips walls on the table itself; the flat wall panel is for the immersive view.
        if (immersive && (modal() || opening())) wall(left + 4, renderer.top() + 26, right - 4, grid.top() - 4);
        else if (immersive && rolled(table) && !table.diceHeld()) dice(width / 2, renderer.top() + 81);
        buttons(grid);
        return grid;
    }

    /** Where a button of the calculator's size stands beside the markers, or {@code x} if it is clear of them. */
    int clearOfMarkers(int x, int y) {
        return markerArea != null && y < markerArea.bottom() ? Math.min(x, markerArea.left() - 24) : x;
    }

    private void dice(int center, int y) {
        int count = (int) table.dice().stream().filter(value -> value > 0).count();
        int x = center - count * 8;
        groove(x - 4, y, 8 + 16 * count, 22, false, false);
        screen.cover(x - 4, y, 8 + 16 * count, 22);
        for (int value : table.dice()) {
            if (value <= 0) continue;
            TableScreen.die(value, x + 1, y + 4);
            x += 16;
        }
    }

    private List<Control> tools(FreePlayView.Seat self) {
        var tools = new ArrayList<Control>();
        if (self.revealed()) tools.add(new Control(I18n.format(ACTION + "hide_hand"), () -> send(new FreePlayAction(REVEAL, 0))));
        else if (self.handCount() > 0)
            tools.add(new Control(I18n.format(ACTION + "reveal_hand"), () -> send(new FreePlayAction(REVEAL, 1))));
        if (!immersive() && wallRemaining(table) > 0 && !opening()) tools.add(new Control(I18n.format(ACTION + "flip"),
            List.of(), flipMode, true, () -> {
                flipMode = !flipMode;
                screen.renderer.invalidate();
            }));
        if (table.proposal() == null && table.canUndo()) tools.add(new Control(I18n.format(ACTION + "undo"),
            () -> send(new FreePlayAction(PROPOSE, FreePlayAction.ProposalType.UNDO.ordinal()))));
        if (table.proposal() == null && table.looseCount() < table.wall().size()) tools.add(new Control(I18n.format(ACTION + "collect"),
            () -> send(new FreePlayAction(PROPOSE, FreePlayAction.ProposalType.COLLECT.ordinal()))));
        return tools;
    }

    private List<Control> markers() {
        var markers = new ArrayList<Control>();
        var variant = variant();
        int dealer = table.markers().dealer(), repeat = table.markers().repeatCount();
        boolean riichi = variant == MahjongVariant.RIICHI;
        markers.add(new Control(I18n.format(ACTION + "next_dealer"),
            () -> send(new FreePlayAction(SET_DEALER, (dealer + 1) % table.seatCount()))));
        if (variant != MahjongVariant.SICHUAN && !variant.key().equals("zung_jung"))
            markers.add(new Control(I18n.format(ACTION + (riichi ? "next_round_wind.riichi" : "next_round_wind")),
                () -> send(new FreePlayAction(NEXT_ROUND_WIND))));
        markers.add(new Control(I18n.format(ACTION + (riichi ? "add_honba" : "add_repeat")), List.of(), false, repeat < 99,
            () -> send(new FreePlayAction(REPEAT_COUNT, 1))));
        markers.add(new Control(I18n.format(ACTION + (riichi ? "remove_honba" : "remove_repeat")), List.of(), false, repeat > 0,
            () -> send(new FreePlayAction(REPEAT_COUNT, -1))));
        // The immersive view shows no walls; a flat one opens for the choice. The left column has no room for a fourth tool.
        if (immersive() && wallRemaining(table) > 0 && !opening()) markers.add(new Control(I18n.format(ACTION + "flip"), () -> {
            showWall = true;
            screen.renderer.invalidate();
        }));
        return markers;
    }

    /** Stacks the buttons at one width from {@code edge}, the right edge if {@code right}. Returns the opposite edge. */
    private int column(List<Control> items, int edge, int top, int bottom, boolean right) {
        if (items.isEmpty()) return edge;
        var font = Minecraft.getMinecraft().fontRenderer;
        int w = 48;
        for (var c : items) w = Math.max(w, font.getStringWidth(c.title()) + 12);
        w = Math.min(w, Math.max(48, screen.width / 4));
        int x = right ? edge - w : edge, step = Math.clamp((bottom - top) / items.size(), 13, 18);
        for (int i = 0; i < items.size(); i++) {
            var c = items.get(i);
            int y = top + i * step;
            Style style = !c.enabled() || busy() ? Style.DISABLED : c.primary() ? Style.SELECTED : Style.TILE;
            boolean hover = place(x, y, w, step - 2, style, c.run());
            MahjongUi.button(x, y, w, step - 2, c.title(), style, hover && style != Style.DISABLED);
            if (hover && font.getStringWidth(c.title()) > w - 8) screen.hint(c.title());
        }
        return right ? x : x + w;
    }

    private boolean place(int x, int y, int w, int h, Style style, Runnable run) {
        int top = style == Style.SELECTED ? y - 2 : y;
        return style == Style.DISABLED ? screen.cover(x, top, w, h) : screen.target(x, top, w, h, run);
    }

    boolean handVisible() { return active() && !(immersive() && (showWall || opening())); }

    /** The flat wall lies over the table. */
    boolean modal() { return immersive() && showWall; }

    /** Points at a piece of the seated table, or at an own set of the immersive one, that a click would use. */
    void hover(ChineseTableScene.Piece piece, int meld) {
        if (hovered != piece) screen.renderer.invalidate();
        hovered = piece;
        hoveredMeld = meld;
    }

    boolean pickable(ChineseTableScene.Piece piece) {
        return piece.area() == ChineseTableScene.Area.HAND && piece.seat() == table.viewerSeat() && !flipMode && active()
            || usable(piece.area(), piece.seat(), piece.index());
    }

    /** Whether a piece other than an own tile answers a click now. */
    private boolean usable(ChineseTableScene.Area area, int seat, int index) {
        if (table == null || !active()) return false;
        if (flipMode) return area == ChineseTableScene.Area.WALL;
        return switch (area) {
            case WALL -> table.opened() ? index == table.headSlot() || index == table.tailSlot() : rolled(table);
            case RIVER -> table.lastDiscard() >= 0 && seat != table.viewerSeat() && index == table.lastDiscard();
            case MELD -> seat == table.viewerSeat() && canAddTo(index / 4);
            default -> false;
        };
    }

    private boolean canAddTo(int meld) {
        var melds = table.seats().get(table.viewerSeat()).melds();
        return selected.size() == 1 && meld >= 0 && meld < melds.size() && melds.get(meld).tiles().size() < 4;
    }

    /** The own immersive set at a place, if the selected tile can join it, or else -1. */
    int ownMeld(int x, int y) {
        if (!handVisible() || selected.size() != 1) return -1;
        int meld = screen.renderer.pickImmersiveMeld(x, y);
        return canAddTo(meld) ? meld : -1;
    }

    /** The outline of a piece a click would use, or 0. */
    int mark(TableAnimator.Sample sample) {
        if (!usable(sample.area(), sample.seat(), sample.index())) return 0;
        return hovered != null && hovered.area() == sample.area() && hovered.seat() == sample.seat()
            && hovered.index() == sample.index() ? POSITIVE : GOLD;
    }

    /** The selected tiles stand up; outlines also show the pointer and the keyboard cursor. */
    HandMarks marks(int pointed) {
        var raised = selected.stream().map(this::tile).filter(id -> id >= 0).collect(Collectors.toUnmodifiableSet());
        if (!immersive() && (flipMode || !screen.renderer.controller.settings.highlightTiles))
            return new HandMarks(raised, Set.of(), Set.of());
        var green = new HashSet<Integer>();
        if (pointed >= 0) green.add(pointed);
        if (tile(cursor) >= 0) green.add(tile(cursor));
        return new HandMarks(raised, raised, green);
    }

    /** The own tile at an index, which is hidden if negative, or {@link Tile#ABSENT} once it has left the hand. */
    private int tile(int index) {
        for (var tile : table.seats().get(table.viewerSeat()).hand()) if (tile.index() == index) return tile.tile();
        return Tile.ABSENT;
    }

    boolean holds(int index, int tile) { return table != null && tile(index) == tile; }

    int handIndexOfTile(int tileId) {
        if (table == null || tileId < 0) return -1;
        for (var t : table.seats().get(table.viewerSeat()).hand())
            if (t.tile() == tileId) return t.index();
        return -1;
    }

    /** A click on an own tile selects it or puts it back; the second one in quick succession discards it. */
    void click(int index, long sequence) {
        if (!active()) return;
        long now = Minecraft.getSystemTime();
        if (lastClick == index && now - lastClickAt <= 450) {
            lastClick = -1;
            discard(index, false, sequence);
            return;
        }
        lastClick = cursor = index;
        lastClickAt = now;
        toggle(index);
    }

    void addToMeld(int meld) {
        if (selected.size() == 1) useSelection(new FreePlayAction(ADD_TO_MELD, selected.getFirst(), meld));
    }

    /** A click on any other piece {@link #pickable} accepts. */
    void use(ChineseTableScene.Piece piece) {
        switch (piece.area()) {
            case WALL -> {
                if (flipMode) {
                    flipMode = false;
                    send(new FreePlayAction(FLIP, piece.index()));
                } else if (!table.opened()) {
                    int seats = table.seatCount(), count = table.wall().size();
                    send(new FreePlayAction(OPEN_WALL, FreePlayWallLayout.sideOfSlot(seats, count, piece.index()),
                        FreePlayWallLayout.stackOfSlot(seats, count, piece.index())));
                } else send(new FreePlayAction(piece.index() == table.headSlot() ? DRAW : DRAW_TAIL));
            }
            case RIVER -> send(new FreePlayAction(TAKE_DISCARD, table.lastDiscard()));
            case MELD -> addToMeld(piece.index() / 4);
            default -> { }
        }
    }

    boolean canPickUpDice() {
        return active() && !busy() && !table.diceHeld() && table.builtSides() == (1 << table.seatCount()) - 1;
    }

    void pickUpDice() { send(new FreePlayAction(PICK_UP_DICE)); }

    String tooltip() {
        if (hoveredMeld >= 0) return I18n.format(ACTION + "add_to_meld");
        return hovered == null ? null : switch (hovered.area()) {
            case WALL -> flipMode ? I18n.format(ACTION + "flip") + (hovered.tile() >= 0 ? " " + screen.tileLabel(hovered.tile()) : "")
                : !table.opened() ? I18n.format(ACTION + "open_wall")
                : I18n.format(hovered.index() == table.headSlot() ? "action.mchjong.draw" : ACTION + "draw_replacement");
            case RIVER -> I18n.format(ACTION + "take_discard") + (hovered.tile() >= 0 ? " " + screen.tileLabel(hovered.tile()) : "");
            case MELD -> I18n.format(ACTION + "add_to_meld");
            default -> null;
        };
    }

    /** Every stack of the wall as flat tiles, one row a side, to choose where to open it or which tile to flip. */
    private void wall(int left, int top, int right, int bottom) {
        var font = Minecraft.getMinecraft().fontRenderer;
        var variant = variant();
        boolean opening = opening();
        int panelTop = top;
        panel(left, top, right - left, bottom - top);
        if (opening) {
            dice((left + right) / 2, top + 3);
            top += 24;
        }
        int seats = table.seatCount(), count = table.wall().size(), row = (bottom - top - 6) / seats;
        int names = Math.clamp((right - left) / 6, 30, 66);
        for (int side = 0; side < seats; side++) {
            int y = top + 4 + side * row;
            int stacks = FreePlayWallLayout.stacks(seats, count, side);
            int size = Math.min((right - left - names - 18) / stacks, (row - 2) / 3);
            int first = FreePlayWallLayout.sideOffset(seats, count, side);
            text(screen.name(side), left + 6, y + row / 2 - 4, names, IVORY, true);
            for (int n = 0; n < 2 * stacks; n++) {
                int slot = first + n;
                int face = table.wall().get(slot);
                if (face == Tile.ABSENT) continue;
                int x = left + names + 12 + n / 2 * size, tileTop = y + n % 2 * (size * 3 / 2);
                int owner = side, stack = n / 2;
                boolean hover = screen.target(x, tileTop, size, size * 3 / 2, () ->
                    send(opening ? new FreePlayAction(OPEN_WALL, owner, stack) : new FreePlayAction(FLIP, slot)));
                TableScreen.tile(face, x, tileTop, size, variant);
                if (hover || slot == table.headSlot() || slot == table.tailSlot())
                    drawRect(x, tileTop, x + size - 1, tileTop + 2, hover ? IVORY : slot == table.headSlot() ? GOLD : 0xffe76b59);
            }
        }
        // The first control under the pointer takes the click, so the panel itself comes after its tiles.
        screen.backdropTarget(left, panelTop, right - left, bottom - panelTop, () -> { });
    }

    private void toggle(int index) {
        if (!selected.remove(Integer.valueOf(index))) selected.add(index);
        screen.renderer.invalidate();
    }

    /** Leaves the choice of a wall tile, or else clears the selection. Returns whether there was either. */
    boolean cancel() {
        if (table == null) return false;
        if (flipMode || showWall) flipMode = showWall = false;
        else if (!selected.isEmpty()) clearSelection();
        else return false;
        screen.renderer.invalidate();
        return true;
    }

    boolean keyTyped(int key) {
        if (!handVisible()) return false;
        var indices = screen.freePlayOrder.ordered(table, incarnation).stream().map(FreePlayView.HandTile::index).toList();
        if (indices.isEmpty()) return false;
        if (key == Keyboard.KEY_LEFT || key == Keyboard.KEY_RIGHT) {
            cursor = TableScreen.cycle(indices, cursor, key);
        } else if (key == Keyboard.KEY_SPACE && indices.contains(cursor)) {
            toggle(cursor);
        } else if ((key == Keyboard.KEY_RETURN || key == Keyboard.KEY_NUMPADENTER) && selected.size() == 1) {
            discard(selected.getFirst(), false, table.sequence());
        } else return false;
        screen.clearFocus();
        screen.renderer.invalidate();
        return true;
    }

    private static int wallRemaining(FreePlayView view) {
        int remaining = 0;
        for (int t : view.wall()) if (t != Tile.ABSENT) remaining++;
        return remaining;
    }

    private static boolean matchesSelectedMeld(FreePlayView.Meld meld, int selectedKind) {
        if (meld.tiles().size() >= 4) return false;
        boolean anyFaceUp = false;
        for (var t : meld.tiles()) {
            if (!t.faceUp()) continue;
            if (t.tile() < 0 || Tile.isFlower(t.tile()) || Tile.kind(t.tile()) != selectedKind) return false;
            anyFaceUp = true;
        }
        return anyFaceUp;
    }

    private void choices(FreePlayView.Seat self, FreePlayProfile profile, boolean opening, boolean immersive) {
        int left = wallRemaining(table);
        int allSides = (1 << table.seatCount()) - 1;
        boolean allBuilt = table.builtSides() == allSides;
        boolean seatAreasEmpty = table.seats().stream().allMatch(s -> s.handCount() == 0
            && s.river().isEmpty() && s.melds().isEmpty() && s.flowers().isEmpty());
        boolean dealing = table.seats().stream().allMatch(s -> s.river().isEmpty()
            && s.melds().isEmpty() && s.flowers().isEmpty());

        if (table.looseCount() == table.wall().size()) option("action.mchjong.shuffle", SHUFFLE, true, List.of());
        if (table.shuffled() && !allBuilt) {
            int side = (table.builtSides() & (1 << table.viewerSeat())) == 0 ? table.viewerSeat() : firstUnbuiltSide(table);
            option("action.mchjong.build_wall", BUILD_WALL, true, List.of(), side);
        }
        if (table.diceHeld()) option("action.mchjong.roll_dice", ROLL_DICE, true, List.of());
        else if (allBuilt && immersive) option("action.mchjong.pick_up_dice", PICK_UP_DICE, !rolled(table), List.of());
        if (opening) {
            controls.add(new Control(I18n.format(ACTION + "open_wall"), List.of(), true, true, () -> openWallFromDice(table)));
        }
        if (table.opened() && seatAreasEmpty && left >= table.seatCount() * table.handSize())
            option(ACTION + "deal", DEAL, true, List.of());

        if (selected.isEmpty()) {
            if (table.opened() && table.headSlot() >= 0) option("action.mchjong.draw", DRAW, true, List.of());
            if (table.opened() && table.tailSlot() >= 0) option(ACTION + "draw_replacement", DRAW_TAIL, false, List.of());
            if (table.opened() && dealing && left >= 4) option(ACTION + "take_block", TAKE_BLOCK, false, List.of());
        } else if (selected.size() == 1) {
            int index = selected.getFirst(), id = tile(index);
            controls.add(new Control(I18n.format("action.mchjong.discard"), List.of(id), true, true,
                () -> discard(index, false, table.sequence())));
            controls.add(new Control(I18n.format(ACTION + "discard_sideways"), List.of(id), false, true,
                () -> discard(index, true, table.sequence())));
            boolean nuki = profile.variant() == MahjongVariant.RIICHI && profile.seats() == 3;
            if (nuki ? !Tile.isFlower(id) && Tile.kind(id) == Tile.NORTH : Tile.isFlower(id)) {
                controls.add(new Control(I18n.format(nuki ? "action.mchjong.nuki" : ACTION + "flower"), List.of(id), false, true,
                    () -> useSelection(new FreePlayAction(FLOWER, index))));
            }
            if (id >= 0 && !Tile.isFlower(id)) {
                int selectedKind = Tile.kind(id);
                for (int i = 0; i < self.melds().size(); i++) {
                    var meld = self.melds().get(i);
                    if (!matchesSelectedMeld(meld, selectedKind)) continue;
                    int meldIndex = i;
                    var icons = meld.tiles().stream().map(FreePlayView.MeldTile::tile).filter(t -> t >= 0).toList();
                    controls.add(new Control(I18n.format(ACTION + "add_to_meld"), icons, false, true,
                        () -> addToMeld(meldIndex)));
                }
            }
        } else if (selected.size() <= 4) {
            int[] args = selected.stream().mapToInt(Integer::intValue).toArray();
            var icons = selected.stream().map(this::tile).toList();
            controls.add(new Control(I18n.format(ACTION + "meld"), icons, true, true, () -> useSelection(new FreePlayAction(MELD, args))));
            if (args.length == 4) controls.add(new Control(
                I18n.format(ACTION + (profile.variant() == MahjongVariant.RIICHI ? "concealed_kan" : "concealed_kong")), icons, false, true,
                () -> useSelection(new FreePlayAction(CONCEALED_KAN, args))));
        }

        int discardSeat = lastDiscardSeat(table);
        if (discardSeat >= 0 && discardSeat != table.viewerSeat()) {
            int discardTile = table.seats().get(discardSeat).river().getLast().tile();
            option(ACTION + "take_discard", TAKE_DISCARD, false, List.of(discardTile), table.lastDiscard());
        }

        // Only the first primary action keeps the brass fill.
        boolean foundPrimary = false;
        for (int i = 0; i < controls.size(); i++) {
            var c = controls.get(i);
            if (c.primary() && foundPrimary) controls.set(i, new Control(c.title(), c.tiles(), false, true, c.run()));
            foundPrimary |= c.primary();
        }
    }

    private void openWallFromDice(FreePlayView view) {
        int sum = view.dice().stream().mapToInt(Integer::intValue).sum();
        int seats = view.seatCount();
        int tileCount = view.wall().size();
        int side = Math.floorMod(view.markers().dealer() + sum - 1, seats);
        int stack = sum;
        for (int stacks = FreePlayWallLayout.stacks(seats, tileCount, side);
             stack >= stacks;
             stacks = FreePlayWallLayout.stacks(seats, tileCount, side)) {
            stack -= stacks;
            side = Math.floorMod(side - 1, seats);
        }
        send(new FreePlayAction(OPEN_WALL, side, stack));
    }

    private static int firstUnbuiltSide(FreePlayView view) {
        for (int side = 0; side < view.seatCount(); side++) {
            if ((view.builtSides() & (1 << side)) == 0) return side;
        }
        return 0;
    }

    private static int lastDiscardSeat(FreePlayView view) {
        int target = view.lastDiscard();
        if (target < 0) return -1;
        for (int seat = 0; seat < view.seatCount(); seat++) {
            var river = view.seats().get(seat).river();
            if (!river.isEmpty() && river.getLast().index() == target) return seat;
        }
        return -1;
    }

    private void buttons(ActionGrid grid) {
        var font = Minecraft.getMinecraft().fontRenderer;
        var tiles = screen.renderer.tileGui(variant());
        var size = TileDimensions.of(variant());
        int bw = grid.width(), bh = grid.height();
        for (int i = 0; i < controls.size(); i++) {
            var c = controls.get(i);
            int bx = grid.x(i), by = grid.y(i);
            Style style = busy() ? Style.DISABLED : c.primary() ? Style.PRIMARY : Style.TILE;
            boolean hover = place(bx, by, bw, bh, style, c.run());
            MahjongUi.button(bx, by, bw, bh, "", style, hover && style != Style.DISABLED);
            int icons = screen.renderer.controller.settings.actionTiles ? c.tiles().size() * 10 : 0;
            int caption = Math.max(8, bw - icons - 8), center = faceCenter(by, bh, style);
            centered(c.title(), bx + (bw - icons) / 2, center, caption, style.caption);
            for (int n = 0; icons > 0 && n < c.tiles().size(); n++)
                tiles.tile(c.tiles().get(n), bx + bw - icons - 3 + 10 * n, center + 4 - Math.round(9 * size.ratio()) / 2, 9, 0, false, size);
            if (hover && (font.getStringWidth(c.title()) > caption || icons == 0 && !c.tiles().isEmpty())) {
                var sb = new StringBuilder(c.title());
                for (int id : c.tiles()) sb.append('\n').append(screen.tileLabel(id));
                screen.hint(sb.toString());
            }
        }
    }

    /** The proposal in front of the table, which it does not stop: any other action withdraws it. */
    void drawProposal() {
        if (active() && table.proposal() != null) screen.onTop(() -> proposal(table.proposal()));
    }

    private void proposal(FreePlayView.Proposal proposal) {
        String key = proposal.type() == FreePlayAction.ProposalType.UNDO ? "undo" : "collect";
        int mid = screen.width / 2;
        int top = screen.height / 2 - 58;
        int span = Math.min(280, screen.width - 24);
        int left = mid - span / 2;
        var font = Minecraft.getMinecraft().fontRenderer;
        drawRect(left - 6, top, left + span + 6, screen.height / 2 + 50, 0xf21a2a2e);
        outline(left - 6, top, span + 12, 108, GOLD);
        drawCenteredString(font, I18n.format("free_play.mchjong.proposal." + key), mid, top + 9, GOLD);
        drawCenteredString(font, I18n.format("free_play.mchjong.proposal.proposer", screen.name(proposal.proposer())),
            mid, top + 24, IVORY);
        String statusKey = proposal.secondsLeft() == 1 ? "ui.mchjong.exit_status.one" : "ui.mchjong.exit_status.other";
        drawCenteredString(font, I18n.format(statusKey,
            proposal.agreedVoters().size(), proposal.requiredVoters().size(), proposal.secondsLeft()),
            mid, top + 40, GOLD);
        if (!proposal.agreedVoters().isEmpty()) {
            String names = proposal.agreedVoters().stream().map(screen::name).collect(Collectors.joining(", "));
            centered(I18n.format("free_play.mchjong.proposal.agreed", names), mid, top + 56, span - 8, MUTED);
        }
        if (proposal.requiredVoters().contains(table.viewerSeat()) && !proposal.agreedVoters().contains(table.viewerSeat())) {
            int btnY = screen.height / 2 + 24;
            int half = (span - 4) / 2;
            screen.button(left, btnY, half, I18n.format("free_play.mchjong.proposal.agree"), busy() ? Style.DISABLED : Style.PRIMARY,
                () -> send(new FreePlayAction(ANSWER, proposal.id(), 1)));
            screen.button(left + (span + 4) / 2, btnY, half, I18n.format("free_play.mchjong.proposal.refuse"),
                busy() ? Style.DISABLED : Style.DANGER, () -> send(new FreePlayAction(ANSWER, proposal.id(), 0)));
        }
        screen.cover(left - 6, top, span + 12, 108);
    }
}
