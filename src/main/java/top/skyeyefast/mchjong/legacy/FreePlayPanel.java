package top.skyeyefast.mchjong.legacy;

import static top.skyeyefast.mchjong.legacy.MahjongUi.*;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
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
    private boolean showDrawers;
    private final DrawerPanel drawers;
    private boolean sorted = true;
    private boolean active;

    private record Control(String title, Runnable run) {}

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

    private void send(FreePlayAction action) {
        TableNetwork.choose(screen.inventorySlots.windowId, incarnation, TableNetwork.Kind.FREE_PLAY,
            table.sequence(), action.type().ordinal(), action.arguments());
    }

    private void option(String key, FreePlayAction.Type type, int... args) {
        var action = new FreePlayAction(type, args);
        controls.add(new Control(I18n.format(key), () -> send(action)));
    }

    void draw(TableView view) {
        var next = view.freePlay();
        if (!view.incarnation().equals(incarnation) || view.exitVote() != null || view.paused()
                || next.proposal() != null || view.drawers() == null) showDrawers = false;
        if (showDrawers) {
            screen.clearTargets();
            panel(0, 0, screen.width, screen.height);
            drawers.draw(view, () -> showDrawers = false);
            return;
        }
        if (!view.incarnation().equals(incarnation) || table.sequence() != next.sequence()) {
            if (!view.incarnation().equals(incarnation) || !next.opened()) {
                showWall = false;
                cursor = -1;
                selected.clear();
            }
            page = 0;
        }
        incarnation = view.incarnation();
        table = next;
        var self = table.seats().get(table.viewerSeat());
        selected.removeIf(index -> self.hand().stream().noneMatch(t -> t.index() == index));
        var font = Minecraft.getMinecraft().fontRenderer;
        int width = screen.width, height = screen.height;
        int left = (int) table.wall().stream().filter(id -> id != Tile.ABSENT).count();
        if (screen.renderer.controller.immersive() && !table.diceHeld() && table.dice().getFirst() > 0) {
            int count = (int) table.dice().stream().filter(value -> value > 0).count();
            int x = width / 2 - count * 8;
            groove(x - 4, 81, 8 + 16 * count, 22, false, false);
            for (int value : table.dice()) {
                if (value <= 0) continue;
                TableScreen.die(value, x + 1, 85);
                x += 16;
            }
        }

        active = view.exitVote() == null && !view.paused() && table.proposal() == null && table.dealWaitTicks() == 0;
        if (active && view.drawers() != null)
            screen.button(width - 102, 82, 94, I18n.format("legacy.mchjong.drawers"), Style.TILE, () -> showDrawers = true);
        int actionY = screen.renderer.controller.immersive() ? screen.renderer.top() + (int) (578 * screen.renderer.scale()) - 45 : height - 49;
        boolean opening = !table.opened() && table.dice().getFirst() > 0 && !table.diceHeld();
        if (showWall || opening) {
            panel(8, 29, width - 16, actionY - 29);
            wall(actionY, opening);
        }

        if (view.exitVote() != null) return;
        if (table.proposal() != null) {
            proposal(table.proposal(), actionY);
            return;
        }
        if (!active) {
            drawCenteredString(font, I18n.format(view.paused() ? "legacy.mchjong.paused" : "ui.mchjong.dealing"),
                width / 2, actionY, GOLD);
            return;
        }
        controls.clear();
        choices(self, left, opening);
        if (view.freeCalculator() && selected.isEmpty())
            controls.add(Math.min(1, controls.size()), new Control(I18n.format("calculator.mchjong.open"), screen::openCalculator));
        buttons(actionY);
    }

    boolean selected(int id) {
        if (table == null || id < 0) return false;
        for (var t : table.seats().get(table.viewerSeat()).hand())
            if (t.tile() == id) return selected.contains(t.index()) || cursor == t.index();
        return false;
    }

    boolean handVisible() {
        return active && !showDrawers && !showWall && table != null && (table.opened() || table.diceHeld() || table.dice().getFirst() == 0);
    }

    boolean modal() { return showDrawers || showWall; }

    void pick(int id) {
        if (!active || showDrawers || showWall || table == null) return;
        for (var t : table.seats().get(table.viewerSeat()).hand()) {
            if (t.tile() == id) {
                cursor = -1;
                toggle(t.index());
                return;
            }
        }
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
        var hand = new ArrayList<>(seat.hand());
        if (sorted) hand.sort(Comparator.comparingInt((FreePlayView.HandTile t) ->
            Tile.isFlower(t.tile()) ? 34 + FlowerTile.of(t.tile()).ordinal() : Tile.kind(t.tile()))
            .thenComparingInt(FreePlayView.HandTile::tile));
        return hand;
    }

    private void toggle(int index) {
        if (!selected.remove(Integer.valueOf(index)) && selected.size() < 4) selected.add(index);
        page = 0;
    }

    boolean keyTyped(FreePlayView current, int key) {
        if (key == Keyboard.KEY_ESCAPE) {
            if (showDrawers) showDrawers = false;
            else if (showWall) showWall = false;
            else if (!selected.isEmpty() || cursor >= 0) {
                selected.clear();
                cursor = -1;
                page = 0;
            } else return false;
            return true;
        }
        if (!active || showDrawers || current.sequence() != table.sequence() || current.proposal() != null) return false;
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

    private void choices(FreePlayView.Seat self, int left, boolean opening) {
        if (selected.size() == 1) {
            int index = selected.getFirst();
            int id = self.hand().stream().filter(t -> t.index() == index).findFirst().orElseThrow().tile();
            option("action.mchjong.discard", DISCARD, index, 0);
            option(ACTION + "discard_sideways", DISCARD, index, 1);
            if (Tile.isFlower(id)) option(ACTION + "flower", FLOWER, index);
            else if (table.seatCount() == 3 && Tile.kind(id) == Tile.NORTH) option("action.mchjong.nuki", FLOWER, index);
            for (int i = 0; i < self.melds().size(); i++) {
                if (self.melds().get(i).tiles().size() == 4) continue;
                int meld = i;
                controls.add(new Control(I18n.format(ACTION + "add_to_meld") + " " + (meld + 1),
                    () -> send(new FreePlayAction(ADD_TO_MELD, index, meld))));
            }
        } else if (selected.size() > 1) {
            int[] args = selected.stream().mapToInt(Integer::intValue).toArray();
            option(ACTION + "meld", MELD, args);
            if (args.length == 4) option(ACTION + (table.profileId().startsWith("riichi/") ? "concealed_kan"
                : "concealed_kong"), CONCEALED_KAN, args);
        }
        if (!selected.isEmpty()) {
            controls.add(new Control(I18n.format("gui.cancel"), () -> { selected.clear(); page = 0; }));
            return;
        }
        if (!table.shuffled()) option("action.mchjong.shuffle", SHUFFLE);
        else if (table.looseCount() > 0) {
            for (int i = 0; i < table.seatCount(); i++) {
                if ((table.builtSides() & (1 << i)) != 0) continue;
                int side = i;
                controls.add(new Control(I18n.format("action.mchjong.build_wall") + " " + (i + 1),
                    () -> send(new FreePlayAction(BUILD_WALL, side))));
            }
        } else if (table.diceHeld()) option("action.mchjong.roll_dice", ROLL_DICE);
        else if (!table.opened() && !opening) option("action.mchjong.pick_up_dice", PICK_UP_DICE);
        if (opening) controls.add(new Control(I18n.format(ACTION + "open_wall"), () -> {
            int sum = table.dice().stream().mapToInt(Integer::intValue).sum();
            int side = (table.markers().dealer() + sum - 1) % table.seatCount();
            send(new FreePlayAction(OPEN_WALL, side, sum % FreePlayWallLayout.stacks(table.seatCount(), table.wall().size(), side)));
        }));
        if (table.opened()) {
            if (left == table.wall().size()) option(ACTION + "deal", DEAL);
            if (left > 0) option("action.mchjong.draw", DRAW);
            if (table.lastDiscard() >= 0 && self.river().stream().noneMatch(d -> d.index() == table.lastDiscard()))
                option(ACTION + "take_discard", TAKE_DISCARD, table.lastDiscard());
            if (left > 0) option(ACTION + "draw_replacement", DRAW_TAIL);
            if (left >= 4) option(ACTION + "take_block", TAKE_BLOCK);
            if (self.handCount() > 0 || self.revealed())
                option(ACTION + (self.revealed() ? "hide_hand" : "reveal_hand"), REVEAL, self.revealed() ? 0 : 1);
            controls.add(new Control(I18n.format(showWall ? "gui.back" : ACTION + "flip"), () -> showWall = !showWall));
        }
        if (table.canUndo()) option(ACTION + "undo", PROPOSE, FreePlayAction.ProposalType.UNDO.ordinal());
        if (table.looseCount() != table.wall().size()) option(ACTION + "collect", PROPOSE, FreePlayAction.ProposalType.COLLECT.ordinal());
        if (table.looseCount() == 0 && !table.diceHeld() && (table.opened() || opening))
            option("action.mchjong.pick_up_dice", PICK_UP_DICE);
        option(ACTION + "next_dealer", SET_DEALER, (table.markers().dealer() + 1) % table.seatCount());
        option(ACTION + "next_round_wind", NEXT_ROUND_WIND);
        boolean riichiProfile = table.profileId().startsWith("riichi/");
        if (table.markers().repeatCount() < 99) option(ACTION + (riichiProfile ? "add_honba" : "add_repeat"), REPEAT_COUNT, 1);
        if (table.markers().repeatCount() > 0) option(ACTION + (riichiProfile ? "remove_honba" : "remove_repeat"), REPEAT_COUNT, -1);
        controls.add(new Control(I18n.format("ui.mchjong.auto_sort") + (sorted ? " +" : " -"), () -> {
            sorted = !sorted;
            screen.refreshBoard();
        }));
    }

    private void buttons(int y) {
        int columns = Math.max(2, (screen.width - 56) / 136);
        int slots = columns * 2;
        int pages = Math.max(1, Math.ceilDiv(controls.size(), slots));
        if (page >= pages) page = 0;
        int w = (screen.width - (pages > 1 ? 54 : 24)) / columns;
        for (int i = 0; i < slots && page * slots + i < controls.size(); i++) {
            var c = controls.get(page * slots + i);
            screen.button(12 + i % columns * w, y + i / columns * 21, w - 3, c.title(), i == 0 ? Style.PRIMARY : Style.TILE, c.run());
        }
        if (pages > 1) {
            screen.arrow(screen.width - 40, y, 28, Icon.RIGHT, () -> page = (page + 1) % pages);
            screen.arrow(screen.width - 40, y + 21, 28, Icon.LEFT, () -> page = Math.floorMod(page - 1, pages));
        }
    }

    private void proposal(FreePlayView.Proposal proposal, int y) {
        String key = proposal.type() == FreePlayAction.ProposalType.UNDO ? "undo" : "collect";
        int mid = screen.width / 2;
        var font = Minecraft.getMinecraft().fontRenderer;
        drawCenteredString(font, I18n.format("free_play.mchjong.proposal." + key) + "  " + proposal.secondsLeft() + "s",
            mid, y - 12, GOLD);
        String proposer = I18n.format("free_play.mchjong.proposal.proposer", screen.name(proposal.proposer()));
        String agreed = I18n.format("free_play.mchjong.proposal.agreed",
            proposal.agreedVoters().size() + "/" + proposal.requiredVoters().size());
        drawCenteredString(font, proposer + "  " + agreed, mid, y, MUTED);
        if (proposal.requiredVoters().contains(table.viewerSeat()) && !proposal.agreedVoters().contains(table.viewerSeat())) {
            screen.button(mid - 103, y + 16, 100, I18n.format("free_play.mchjong.proposal.agree"), Style.PRIMARY,
                () -> send(new FreePlayAction(ANSWER, proposal.id(), 1)));
            screen.button(mid + 3, y + 16, 100, I18n.format("free_play.mchjong.proposal.refuse"), Style.TILE,
                () -> send(new FreePlayAction(ANSWER, proposal.id(), 0)));
        }
    }
}
