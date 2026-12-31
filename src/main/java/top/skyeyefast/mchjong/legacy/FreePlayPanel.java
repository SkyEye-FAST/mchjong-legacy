package top.skyeyefast.mchjong.legacy;

import static top.skyeyefast.mchjong.legacy.MahjongUi.*;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.resources.I18n;
import org.lwjgl.input.Keyboard;
import top.skyeyefast.mchjong.engine.*;

import static top.skyeyefast.mchjong.engine.FreePlayAction.Type.*;
import static top.skyeyefast.mchjong.legacy.TableScreen.tile;

/** Selection is local. All tile movement is confirmed by the server's projected table. */
final class FreePlayPanel extends Gui {
    private static final String ACTION = "free_play.mchjong.action.";
    private final TableScreen screen;
    private final List<Integer> selected = new ArrayList<>();
    private final List<Control> controls = new ArrayList<>();
    private UUID incarnation;
    private FreePlayView table;
    private int page;
    private int cursor = -1;
    private boolean showWall;
    private boolean flipMode;
    private boolean showDrawers;
    private final DrawerPanel drawers;
    private boolean active;
    private int actionTop;

    private record Control(String title, List<Integer> tiles, boolean primary, Runnable run) {}

    FreePlayPanel(TableScreen screen) {
        this.screen = screen;
        drawers = new DrawerPanel(screen);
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

    int actionTop() { return actionTop; }
    boolean flipMode() { return flipMode; }
    void clearFlip() { flipMode = false; }
    List<Integer> selectedIndices() { return selected; }

    private void send(FreePlayAction action) {
        TableNetwork.choose(screen.inventorySlots.windowId, incarnation, TableNetwork.Kind.FREE_PLAY,
            table.sequence(), action.type().ordinal(), action.arguments());
    }

    void sendDiscard(int index, boolean sideways) {
        selected.remove(Integer.valueOf(index));
        if (cursor == index) cursor = -1;
        send(new FreePlayAction(DISCARD, index, sideways ? 1 : 0));
    }

    void sendOpenWall(int side, int stack) {
        send(new FreePlayAction(OPEN_WALL, side, stack));
    }

    void sendFlip(int slot) {
        flipMode = false;
        send(new FreePlayAction(FLIP, slot));
    }

    void sendDraw() { send(new FreePlayAction(DRAW)); }
    void sendDrawTail() { send(new FreePlayAction(DRAW_TAIL)); }
    void sendTakeDiscard(int discardIndex) { send(new FreePlayAction(TAKE_DISCARD, discardIndex)); }

    void sendAddToMeld(int meldIndex) {
        if (selected.size() != 1) return;
        int tileIndex = selected.removeFirst();
        cursor = -1;
        send(new FreePlayAction(ADD_TO_MELD, tileIndex, meldIndex));
    }

    private void option(String key, FreePlayAction.Type type, boolean primary, List<Integer> tiles, int... args) {
        var action = new FreePlayAction(type, args);
        controls.add(new Control(I18n.format(key), tiles, primary, () -> send(action)));
    }

    void draw(TableView view) {
        var next = view.freePlay();
        if (!view.incarnation().equals(incarnation) || view.exitVote() != null || view.paused()
                || view.drawers() == null) showDrawers = false;
        if (showDrawers) {
            screen.clearTargets();
            panel(0, 0, screen.width, screen.height);
            drawers.draw(view, () -> showDrawers = false);
            return;
        }
        if (!view.incarnation().equals(incarnation) || table == null || table.sequence() != next.sequence()) {
            if (!view.incarnation().equals(incarnation) || !next.opened()) {
                showWall = false;
                flipMode = false;
                cursor = -1;
                selected.clear();
            }
            page = 0;
        }
        incarnation = view.incarnation();
        table = next;
        var self = table.seats().get(table.viewerSeat());
        selected.removeIf(index -> self.hand().stream().noneMatch(t -> t.index() == index));
        if (wallRemaining(table) == 0) flipMode = false;

        var font = Minecraft.getMinecraft().fontRenderer;
        int width = screen.width, height = screen.height;
        boolean immersive = screen.renderer.controller.immersive();
        if (immersive && !table.diceHeld() && !table.dice().isEmpty() && table.dice().getFirst() > 0) {
            int count = (int) table.dice().stream().filter(value -> value > 0).count();
            int x = width / 2 - count * 8;
            groove(x - 4, 81, 8 + 16 * count, 22, false, false);
            for (int value : table.dice()) {
                if (value <= 0) continue;
                TableScreen.die(value, x + 1, 85);
                x += 16;
            }
        }

        // Proposals do not freeze table controls; the engine cancels the proposal on any subsequent action.
        active = view.exitVote() == null && !view.paused() && table.dealWaitTicks() == 0;
        if (active && view.drawers() != null)
            screen.button(width - 102, 82, 94, I18n.format("legacy.mchjong.drawers"), Style.TILE, () -> showDrawers = true);

        int actionY = immersive ? screen.renderer.immersiveHandTop() - 46 : height - 49;
        actionTop = actionY;
        boolean opening = !table.opened() && !table.dice().isEmpty() && table.dice().getFirst() > 0 && !table.diceHeld();
        // Seated view opens and flips walls directly on the 3D table; the flat wall panel is for immersive view.
        if (immersive && (showWall || opening)) {
            panel(8, 29, width - 16, actionY - 29);
            wall(actionY, opening);
        }

        if (view.exitVote() != null) return;
        if (table.proposal() != null) proposal(table.proposal());
        if (!active) {
            drawCenteredString(font, I18n.format(view.paused() ? "legacy.mchjong.paused" : "ui.mchjong.dealing"),
                width / 2, actionY, GOLD);
            return;
        }
        var profile = VariantDefinitions.freePlayProfile(table.profileId()).orElseThrow();
        sideControls(self, profile, immersive);
        controls.clear();
        choices(self, profile, opening, immersive);
        if (view.freeCalculator() && selected.isEmpty())
            controls.add(Math.min(1, controls.size()), new Control(I18n.format("calculator.mchjong.open"), List.of(), false, screen::openCalculator));
        buttons(actionY, profile.variant());
    }

    private void sideControls(FreePlayView.Seat self, FreePlayProfile profile, boolean immersive) {
        var tools = new ArrayList<Control>();
        if (self.revealed()) tools.add(new Control(I18n.format(ACTION + "hide_hand"), List.of(), false,
            () -> send(new FreePlayAction(REVEAL, 0))));
        else if (self.handCount() > 0) tools.add(new Control(I18n.format(ACTION + "reveal_hand"), List.of(), false,
            () -> send(new FreePlayAction(REVEAL, 1))));
        if (wallRemaining(table) > 0) {
            if (immersive) {
                tools.add(new Control(I18n.format(showWall ? "gui.back" : ACTION + "flip"), List.of(), false,
                    () -> showWall = !showWall));
            } else {
                tools.add(new Control(I18n.format(ACTION + "flip"), List.of(), flipMode,
                    () -> flipMode = !flipMode));
            }
        }
        if (table.proposal() == null && table.canUndo())
            tools.add(new Control(I18n.format(ACTION + "undo"), List.of(), false,
                () -> send(new FreePlayAction(PROPOSE, FreePlayAction.ProposalType.UNDO.ordinal()))));
        if (table.proposal() == null && table.looseCount() < table.wall().size())
            tools.add(new Control(I18n.format(ACTION + "collect"), List.of(), false,
                () -> send(new FreePlayAction(PROPOSE, FreePlayAction.ProposalType.COLLECT.ordinal()))));

        var markers = new ArrayList<Control>();
        int dealer = table.markers().dealer(), repeat = table.markers().repeatCount();
        markers.add(new Control(I18n.format(ACTION + "next_dealer"), List.of(), false,
            () -> send(new FreePlayAction(SET_DEALER, (dealer + 1) % table.seatCount()))));
        boolean riichi = profile.variant() == MahjongVariant.RIICHI;
        boolean noWind = profile.variant() == MahjongVariant.SICHUAN || "zung_jung".equals(profile.variant().key());
        if (!noWind) {
            markers.add(new Control(I18n.format(riichi ? ACTION + "next_round_wind.riichi" : ACTION + "next_round_wind"),
                List.of(), false, () -> send(new FreePlayAction(NEXT_ROUND_WIND))));
        }
        if (repeat < 99) markers.add(new Control(I18n.format(riichi ? ACTION + "add_honba" : ACTION + "add_repeat"),
            List.of(), false, () -> send(new FreePlayAction(REPEAT_COUNT, 1))));
        if (repeat > 0) markers.add(new Control(I18n.format(riichi ? ACTION + "remove_honba" : ACTION + "remove_repeat"),
            List.of(), false, () -> send(new FreePlayAction(REPEAT_COUNT, -1))));

        var settings = screen.renderer.controller.settings;
        int leftTop = immersive ? screen.renderer.top() + 56 : (settings.show(TableSettings.Information.SEAT_CARDS) ? 66 : 38);
        int rightTop = immersive ? screen.renderer.top() + 56 : (settings.show(TableSettings.Information.SEAT_CARDS) ? 66 : 38);
        drawColumn(tools, immersive ? screen.renderer.margin() + 4 : 8, leftTop, false);
        drawColumn(markers, screen.width - (immersive ? screen.renderer.margin() + 4 : 8), rightTop, true);
    }

    private void drawColumn(List<Control> items, int edge, int top, boolean right) {
        if (items.isEmpty()) return;
        var font = Minecraft.getMinecraft().fontRenderer;
        int w = 48;
        for (var c : items) w = Math.max(w, font.getStringWidth(c.title()) + 12);
        w = Math.min(w, Math.max(48, screen.width / 4));
        int x = right ? edge - w : edge;
        for (int i = 0; i < items.size(); i++) {
            var c = items.get(i);
            int y = top + i * 18;
            Style style = c.primary() ? Style.SELECTED : Style.TILE;
            boolean hover = screen.target(x, style == Style.SELECTED ? y - 2 : y, w, 16, c.run());
            MahjongUi.button(x, y, w, 16, c.title(), style, hover);
            if (hover && font.getStringWidth(c.title()) > w - 8) screen.hint(c.title());
        }
    }

    boolean selected(int id) {
        if (table == null || id < 0) return false;
        for (var t : table.seats().get(table.viewerSeat()).hand())
            if (t.tile() == id) return selected.contains(t.index()) || cursor == t.index();
        return false;
    }

    boolean handVisible() {
        boolean immersive = screen.renderer.controller.immersive();
        return active && !showDrawers && (!immersive || !showWall) && table != null
            && (table.opened() || table.diceHeld() || table.dice().isEmpty() || table.dice().getFirst() == 0);
    }

    boolean modal() { return showDrawers || (screen.renderer.controller.immersive() && showWall); }

    boolean isPickable(FreePlayView view, ChineseTableScene.Piece piece) {
        int viewer = view.viewerSeat();
        if (viewer < 0 || view.dealWaitTicks() > 0) return false;
        if (flipMode) return piece.area() == ChineseTableScene.Area.WALL;
        if (piece.area() == ChineseTableScene.Area.HAND && piece.seat() == viewer) return true;
        boolean diceRolled = !view.dice().isEmpty() && view.dice().getFirst() > 0;
        if (diceRolled && !view.opened() && piece.area() == ChineseTableScene.Area.WALL) return true;
        if (view.opened() && piece.area() == ChineseTableScene.Area.WALL
            && (piece.index() == view.headSlot() || piece.index() == view.tailSlot())) return true;
        if (view.lastDiscard() >= 0 && piece.area() == ChineseTableScene.Area.RIVER
            && piece.seat() != viewer && piece.index() == view.lastDiscard()) return true;
        if (selected.size() == 1 && piece.area() == ChineseTableScene.Area.MELD && piece.seat() == viewer) {
            int meldIndex = piece.index() / 4;
            var melds = view.seats().get(viewer).melds();
            return meldIndex >= 0 && meldIndex < melds.size() && melds.get(meldIndex).tiles().size() < 4;
        }
        return false;
    }

    boolean isPickable(FreePlayView view, TableAnimator.Sample sample) {
        int viewer = view.viewerSeat();
        if (viewer < 0 || view.dealWaitTicks() > 0) return false;
        if (flipMode) return sample.area() == ChineseTableScene.Area.WALL;
        boolean diceRolled = !view.dice().isEmpty() && view.dice().getFirst() > 0;
        if (diceRolled && !view.opened() && sample.area() == ChineseTableScene.Area.WALL) return true;
        if (view.opened() && sample.area() == ChineseTableScene.Area.WALL
            && (sample.index() == view.headSlot() || sample.index() == view.tailSlot())) return true;
        if (view.lastDiscard() >= 0 && sample.area() == ChineseTableScene.Area.RIVER
            && sample.seat() != viewer && sample.index() == view.lastDiscard()) return true;
        if (selected.size() == 1 && sample.area() == ChineseTableScene.Area.MELD && sample.seat() == viewer) {
            int meldIndex = sample.index() / 4;
            var melds = view.seats().get(viewer).melds();
            return meldIndex >= 0 && meldIndex < melds.size() && melds.get(meldIndex).tiles().size() < 4;
        }
        return false;
    }

    int handIndexOfTile(int tileId) {
        if (table == null || tileId < 0) return -1;
        for (var t : table.seats().get(table.viewerSeat()).hand())
            if (t.tile() == tileId) return t.index();
        return -1;
    }

    void toggleHandIndex(int index) {
        if (!active || showDrawers || table == null) return;
        cursor = index;
        toggle(index);
    }

    void pick(int id) {
        int index = handIndexOfTile(id);
        if (index >= 0) {
            cursor = -1;
            toggle(index);
        }
    }

    String pieceTooltip(FreePlayView view, ChineseTableScene.Piece piece) {
        if (flipMode && piece.area() == ChineseTableScene.Area.WALL) {
            return piece.tile() >= 0
                ? I18n.format(ACTION + "flip") + " " + screen.tileLabel(piece.tile())
                : I18n.format(ACTION + "flip");
        }
        if (piece.area() == ChineseTableScene.Area.HAND && piece.tile() >= 0)
            return screen.tileLabel(piece.tile());
        if (piece.area() == ChineseTableScene.Area.WALL) {
            if (!view.opened()) return I18n.format(ACTION + "open_wall");
            if (piece.index() == view.headSlot()) return I18n.format("action.mchjong.draw");
            if (piece.index() == view.tailSlot()) return I18n.format(ACTION + "draw_replacement");
        }
        if (piece.area() == ChineseTableScene.Area.RIVER && piece.tile() >= 0)
            return I18n.format(ACTION + "take_discard") + " " + screen.tileLabel(piece.tile());
        if (piece.area() == ChineseTableScene.Area.MELD)
            return I18n.format(ACTION + "add_to_meld");
        return null;
    }

    private void wall(int bottom, boolean opening) {
        var font = Minecraft.getMinecraft().fontRenderer;
        var variant = VariantDefinitions.freePlayProfile(table.profileId()).orElseThrow().variant();
        int seats = table.seatCount(), count = table.wall().size();
        int row = (bottom - 32) / seats;
        for (int side = 0; side < seats; side++) {
            int y = 30 + side * row;
            int stacks = FreePlayWallLayout.stacks(seats, count, side);
            int size = Math.min((screen.width - 102) / stacks, (row - 2) / 3);
            int first = FreePlayWallLayout.sideOffset(seats, count, side);
            font.drawStringWithShadow(font.trimStringToWidth(screen.name(side), 65), 14, y + row / 2 - 4, IVORY);
            for (int n = 0; n < 2 * stacks; n++) {
                int slot = first + n;
                int face = table.wall().get(slot);
                if (face == Tile.ABSENT) continue;
                int x = 84 + n / 2 * size, top = y + n % 2 * (size * 3 / 2);
                int owner = side, stack = n / 2;
                boolean hover = active && screen.target(x, top, size, size * 3 / 2, () ->
                    send(opening ? new FreePlayAction(OPEN_WALL, owner, stack) : new FreePlayAction(FLIP, slot)));
                tile(face, x, top, size, variant);
                if (hover || slot == table.headSlot() || slot == table.tailSlot())
                    drawRect(x, top, x + size - 1, top + 2, hover ? IVORY : slot == table.headSlot() ? GOLD : 0xffe76b59);
            }
        }
    }

    List<FreePlayView.HandTile> ordered(FreePlayView.Seat seat) {
        return screen.freePlayOrder.ordered(table, incarnation);
    }

    private void toggle(int index) {
        if (!selected.remove(Integer.valueOf(index)) && selected.size() < 4) selected.add(index);
        page = 0;
    }

    boolean keyTyped(FreePlayView current, int key) {
        if (key == Keyboard.KEY_ESCAPE) {
            if (showDrawers) showDrawers = false;
            else if (flipMode) flipMode = false;
            else if (showWall) showWall = false;
            else if (!selected.isEmpty() || cursor >= 0) {
                selected.clear();
                cursor = -1;
                page = 0;
            } else return false;
            return true;
        }
        if (!active || showDrawers || current.sequence() != table.sequence()) return false;
        var indices = ordered(table.seats().get(table.viewerSeat())).stream().map(FreePlayView.HandTile::index).toList();
        if (indices.isEmpty()) return false;
        if (key == Keyboard.KEY_LEFT || key == Keyboard.KEY_RIGHT) {
            cursor = TableScreen.cycle(indices, cursor, key);
        } else if (key == Keyboard.KEY_SPACE && indices.contains(cursor)) {
            toggle(cursor);
        } else if ((key == Keyboard.KEY_RETURN || key == Keyboard.KEY_NUMPADENTER)
                && selected.size() == 1 && indices.contains(selected.getFirst())) {
            send(new FreePlayAction(DISCARD, selected.getFirst(), 0));
        } else return false;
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
        else if (allBuilt && immersive) option("action.mchjong.pick_up_dice", PICK_UP_DICE, !opening, List.of());
        if (opening) {
            controls.add(new Control(I18n.format(ACTION + "open_wall"), List.of(), true, () -> openWallFromDice(table)));
        }
        if (table.opened() && seatAreasEmpty && left >= table.seatCount() * table.handSize())
            option(ACTION + "deal", DEAL, true, List.of());

        if (selected.isEmpty()) {
            if (table.opened() && table.headSlot() >= 0) option("action.mchjong.draw", DRAW, true, List.of());
            if (table.opened() && table.tailSlot() >= 0) option(ACTION + "draw_replacement", DRAW_TAIL, false, List.of());
            if (table.opened() && dealing && left >= 4) option(ACTION + "take_block", TAKE_BLOCK, false, List.of());
        } else if (selected.size() == 1) {
            int index = selected.getFirst();
            int id = self.hand().stream().filter(t -> t.index() == index).findFirst().orElseThrow().tile();
            option("action.mchjong.discard", DISCARD, true, List.of(id), index, 0);
            option(ACTION + "discard_sideways", DISCARD, false, List.of(id), index, 1);
            boolean nuki = profile.variant() == MahjongVariant.RIICHI && profile.seats() == 3;
            if (nuki ? !Tile.isFlower(id) && Tile.kind(id) == Tile.NORTH : Tile.isFlower(id)) {
                option(nuki ? "action.mchjong.nuki" : ACTION + "flower", FLOWER, false, List.of(id), index);
            }
            if (id >= 0 && !Tile.isFlower(id)) {
                int selectedKind = Tile.kind(id);
                for (int i = 0; i < self.melds().size(); i++) {
                    var meld = self.melds().get(i);
                    if (!matchesSelectedMeld(meld, selectedKind)) continue;
                    int meldIndex = i;
                    var icons = meld.tiles().stream().map(FreePlayView.MeldTile::tile).filter(t -> t >= 0).toList();
                    controls.add(new Control(I18n.format(ACTION + "add_to_meld"), icons, false,
                        () -> sendAddToMeld(meldIndex)));
                }
            }
            controls.add(new Control(I18n.format("gui.cancel"), List.of(), false, () -> { selected.clear(); page = 0; }));
        } else if (selected.size() <= 4) {
            int[] args = selected.stream().mapToInt(Integer::intValue).toArray();
            var icons = new ArrayList<Integer>(selected.size());
            for (int idx : args) self.hand().stream().filter(t -> t.index() == idx).findFirst().ifPresent(t -> icons.add(t.tile()));
            option(ACTION + "meld", MELD, true, icons, args);
            if (args.length == 4) option(ACTION + (profile.variant() == MahjongVariant.RIICHI ? "concealed_kan" : "concealed_kong"),
                CONCEALED_KAN, false, icons, args);
            controls.add(new Control(I18n.format("gui.cancel"), List.of(), false, () -> { selected.clear(); page = 0; }));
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
            if (c.primary() && foundPrimary) controls.set(i, new Control(c.title(), c.tiles(), false, c.run()));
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

    private void buttons(int y, MahjongVariant variant) {
        var font = Minecraft.getMinecraft().fontRenderer;
        boolean showIcons = screen.renderer.controller.settings.actionTiles;
        int columns = Math.max(2, (screen.width - 56) / 136);
        int slots = columns * 2;
        int pages = Math.max(1, Math.ceilDiv(controls.size(), slots));
        if (page >= pages) page = 0;
        int w = (screen.width - (pages > 1 ? 54 : 24)) / columns;
        for (int i = 0; i < slots && page * slots + i < controls.size(); i++) {
            var c = controls.get(page * slots + i);
            int bx = 12 + i % columns * w, by = y + i / columns * 21, bw = w - 3;
            Style style = c.primary() ? Style.PRIMARY : Style.TILE;
            boolean hover = screen.target(bx, by, bw, 19, c.run());
            MahjongUi.button(bx, by, bw, 19, "", style, hover);
            int iconW = showIcons && !c.tiles().isEmpty() ? Math.min(4, c.tiles().size()) * 10 + 3 : 0;
            boolean drawIcons = iconW > 0 && bw >= iconW + font.getStringWidth(c.title()) + 12;
            int icons = drawIcons ? iconW : 0;
            int captionSpace = Math.max(8, bw - icons - 8);
            centered(c.title(), bx + (bw - icons) / 2, faceCenter(by, 19, style), captionSpace, style.caption);
            if (drawIcons) TableScreen.line(c.tiles(), bx + bw - icons + 1, by + 3, icons - 3, 9, variant);
            if (hover && (font.getStringWidth(c.title()) > captionSpace || !drawIcons && !c.tiles().isEmpty())) {
                var sb = new StringBuilder(c.title());
                for (int id : c.tiles()) sb.append('\n').append(screen.tileLabel(id));
                screen.hint(sb.toString());
            }
        }
        if (pages > 1) {
            screen.arrow(screen.width - 40, y, 28, Icon.RIGHT, () -> page = (page + 1) % pages);
            screen.arrow(screen.width - 40, y + 21, 28, Icon.LEFT, () -> page = Math.floorMod(page - 1, pages));
        }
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
            screen.button(left, btnY, half, I18n.format("free_play.mchjong.proposal.agree"), Style.PRIMARY,
                () -> send(new FreePlayAction(ANSWER, proposal.id(), 1)));
            screen.button(left + (span + 4) / 2, btnY, half, I18n.format("free_play.mchjong.proposal.refuse"), Style.DANGER,
                () -> send(new FreePlayAction(ANSWER, proposal.id(), 0)));
        }
    }
}
