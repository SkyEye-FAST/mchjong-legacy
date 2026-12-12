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
    private int handPage;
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
        if (!view.incarnation().equals(incarnation) || view.vote() != 0 || view.paused()
                || next.proposal() != null || view.drawers() == null) showDrawers = false;
        if (showDrawers) {
            drawers.draw(view, () -> showDrawers = false);
            return;
        }
        if (!view.incarnation().equals(incarnation) || table.sequence() != next.sequence()) {
            if (!view.incarnation().equals(incarnation) || !next.opened()) {
                showWall = false;
                handPage = 0;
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
        var markers = table.markers();
        int left = (int) table.wall().stream().filter(id -> id != Tile.ABSENT).count();
        int x = Math.max(110, width / 2 - 62);
        tile(Tile.id(Tile.EAST + markers.roundWind(), 0, false), x, 9, 11);
        font.drawStringWithShadow("×" + markers.repeatCount() + "   " + I18n.format("replay.mchjong.wall") + " " + left,
            x + 15, 13, GOLD);
        if (table.dice().getFirst() > 0) {
            String dice = table.dice().toString();
            font.drawStringWithShadow(dice, width - 92 - font.getStringWidth(dice), 13, IVORY);
        }

        active = view.vote() == 0 && !view.paused() && table.proposal() == null && table.dealWaitTicks() == 0;
        if (active && view.drawers() != null)
            screen.button(12, 9, 94, I18n.format("legacy.mchjong.drawers"), Style.TILE, () -> showDrawers = true);
        int handSize = Math.min(24, (width - 26) / Math.max(14, Math.min(24, self.handCount())));
        int handY = height - 10 - handSize * 3 / 2;
        int actionY = handY - 49;
        boolean opening = !table.opened() && table.dice().getFirst() > 0 && !table.diceHeld();
        if (showWall || opening) wall(actionY, opening);
        else seats(actionY);

        if (view.vote() != 0) return;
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
        hand(self, handY, handSize);
        choices(self, left, opening);
        if (view.freeCalculator() && selected.isEmpty())
            controls.add(Math.min(1, controls.size()), new Control(I18n.format("calculator.mchjong.open"), screen::openCalculator));
        buttons(actionY);
    }

    private void seats(int bottom) {
        var font = Minecraft.getMinecraft().fontRenderer;
        int row = (bottom - 32) / table.seatCount();
        int width = screen.width;
        int size = Math.min(17, (row - 4) / 3);
        for (int i = 0; i < table.seatCount(); i++) {
            var seat = table.seats().get(i);
            int y = 30 + i * row;
            groove(12, y, width - 24, row - 2, i == table.viewerSeat(), false);
            font.drawStringWithShadow(font.trimStringToWidth(screen.name(i), 68), 16, y + 3,
                i == table.markers().dealer() ? GOLD : IVORY);
            String count = I18n.format("free_play.mchjong.seat_tiles." + (seat.handCount() == 1 ? "one" : "other"),
                seat.handCount());
            font.drawStringWithShadow(font.trimStringToWidth(count, 83), 16, y + 14, IVORY);
            if (i == table.markers().dealer()) tile(Tile.id(Tile.EAST, 0, false), 84, y + 1, 9);
            int tiles = seat.handCount() + seat.flowers().size();
            for (var meld : seat.melds()) tiles += meld.tiles().size();
            int w = Math.min(size, (width - 118 - 3 * seat.melds().size()) / Math.max(1, tiles));
            int x = 100;
            for (int n = 0; n < seat.handCount(); n++) {
                tile(seat.hand().isEmpty() ? Tile.HIDDEN : seat.hand().get(n).tile(), x, y + 1, w);
                x += w;
            }
            for (var meld : seat.melds()) {
                x += 3;
                for (var t : meld.tiles()) {
                    tile(t.tile(), x, y + 1, w);
                    x += w;
                }
            }
            for (var flower : seat.flowers()) {
                tile(flower.tile(), x, y + 1, w);
                x += w;
            }
            x = 100;
            int halves = 0;
            for (var discard : seat.river()) halves += discard.sideways() ? 3 : 2;
            w = Math.min(size, 2 * (width - 115) / Math.max(1, halves));
            int riverY = y + 1 + size * 3 / 2;
            for (var discard : seat.river()) {
                x += SeatTiles.tile(discard.tile(), x, riverY, w, discard.sideways(), discard.index() == table.lastDiscard());
            }
        }
    }

    private void wall(int bottom, boolean opening) {
        var font = Minecraft.getMinecraft().fontRenderer;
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
                tile(face, x, top, size);
                if (hover || slot == table.headSlot() || slot == table.tailSlot())
                    drawRect(x, top, x + size - 1, top + 2, hover ? IVORY : slot == table.headSlot() ? GOLD : 0xffe76b59);
            }
        }
    }

    private List<FreePlayView.HandTile> ordered(FreePlayView.Seat seat) {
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
            handPage = indices.indexOf(cursor) / 24;
        } else if (key == Keyboard.KEY_SPACE && indices.contains(cursor)) {
            toggle(cursor);
        } else if ((key == Keyboard.KEY_RETURN || key == Keyboard.KEY_NUMPADENTER)
                && selected.size() == 1 && indices.contains(selected.getFirst())) {
            send(new FreePlayAction(DISCARD, selected.getFirst(), 0));
        } else return false;
        return true;
    }

    private void hand(FreePlayView.Seat seat, int y, int size) {
        var hand = ordered(seat);
        int pages = Math.max(1, Math.ceilDiv(hand.size(), 24));
        if (handPage >= pages) handPage = pages - 1;
        int start = handPage * 24, end = Math.min(start + 24, hand.size());
        int x = (screen.width - size * (end - start)) / 2;
        for (int i = start; i < end; i++) {
            var t = hand.get(i);
            boolean picked = selected.contains(t.index());
            boolean hover = screen.target(x, y - 4, size, size * 3 / 2 + 4, () -> {
                cursor = -1;
                toggle(t.index());
            });
            if (picked) drawRect(x, y - 5, x + size, y + size * 3 / 2 - 2, GOLD);
            tile(t.tile(), x, y - (picked ? 4 : hover || cursor == t.index() ? 2 : 0), size);
            if (cursor == t.index()) drawRect(x, y + size * 3 / 2, x + size - 1, y + size * 3 / 2 + 2, GOLD);
            x += size;
        }
        if (pages > 1) controls.add(new Control((handPage + 1) + " / " + pages + " >", () -> handPage = (handPage + 1) % pages));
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
        if (table.markers().repeatCount() < 99) option(ACTION + "add_repeat", REPEAT_COUNT, 1);
        if (table.markers().repeatCount() > 0) option(ACTION + "remove_repeat", REPEAT_COUNT, -1);
        controls.add(new Control(I18n.format("ui.mchjong.auto_sort") + (sorted ? " +" : " -"), () -> sorted = !sorted));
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
            screen.button(screen.width - 40, y, 28, ">", Style.PRIMARY, () -> page = (page + 1) % pages);
            screen.button(screen.width - 40, y + 21, 28, "<", Style.TILE, () -> page = Math.floorMod(page - 1, pages));
        }
    }

    private void proposal(FreePlayView.Proposal proposal, int y) {
        String key = proposal.type() == FreePlayAction.ProposalType.UNDO ? "undo" : "collect";
        int mid = screen.width / 2;
        drawCenteredString(Minecraft.getMinecraft().fontRenderer,
            I18n.format("free_play.mchjong.proposal." + key) + "  " + proposal.secondsLeft() + "s", mid, y, GOLD);
        if (proposal.requiredVoters().contains(table.viewerSeat()) && !proposal.agreedVoters().contains(table.viewerSeat())) {
            screen.button(mid - 103, y + 16, 100, I18n.format("free_play.mchjong.proposal.agree"), Style.PRIMARY,
                () -> send(new FreePlayAction(ANSWER, proposal.id(), 1)));
            screen.button(mid + 3, y + 16, 100, I18n.format("free_play.mchjong.proposal.refuse"), Style.TILE,
                () -> send(new FreePlayAction(ANSWER, proposal.id(), 0)));
        }
    }
}
