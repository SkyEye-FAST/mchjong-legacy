package top.skyeyefast.mchjong.legacy;

import static net.minecraft.client.resources.I18n.format;
import static top.skyeyefast.mchjong.legacy.MahjongUi.*;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;
import org.lwjgl.input.Keyboard;
import top.skyeyefast.mchjong.engine.*;

/**
 * Every seat's points, editable, and the smallest win that lifts the calculator's seat above each player ahead under
 * the calculator's variant, rules and situation. Edits are kept in the calculator's points. This is a page of the
 * calculator rather than a screen, so editing points never closes a live table container.
 */
final class CalculatorStandingsPanel {
    private static final int GAP = 6, PAD = 6, COLUMN_GAP = 12, SEAT_HEIGHT = 40, HEADER = 14, ROW = 24;
    private final CalculatorScreen screen;
    private final CalculatorInput input;
    private final List<Long> points;
    /** The seat points at the table, or null when the calculator belongs to none. */
    private final Supplier<List<Long>> live;
    private final FontRenderer font = Minecraft.getMinecraft().fontRenderer;
    private final List<GuiTextField> boxes = new ArrayList<>();
    private final int owner;
    private List<Overtake> overtakes;

    CalculatorStandingsPanel(CalculatorScreen screen, CalculatorInput input, List<Long> points, int owner,
                             Supplier<List<Long>> live) {
        this.screen = screen;
        this.input = input;
        this.points = points;
        this.owner = owner;
        this.live = live;
        for (long score : points) {
            var box = new GuiTextField(boxes.size(), font, 0, 0, 80, 20);
            box.setValidator(value -> value.matches("-?[0-9]*"));
            fill(box, score);
            boxes.add(box);
        }
        recompute();
    }

    private static void fill(GuiTextField box, long score) {
        String value = Long.toString(score);
        box.setMaxStringLength(Math.max(12, value.length()));
        box.setText(value);
    }

    private void recompute() {
        overtakes = CalculatorStandings.overtakes(input.variant(), input.rules(), List.copyOf(points), input.situation());
    }

    private void reload() {
        var current = live.get();
        if (current == null) return;
        for (int seat = 0; seat < points.size(); seat++) {
            points.set(seat, current.get(seat));
            fill(boxes.get(seat), current.get(seat));
        }
        recompute();
    }

    void tick() { boxes.forEach(GuiTextField::updateCursorCounter); }

    void mouseClicked(int x, int y, int button) {
        for (var box : boxes) box.mouseClicked(x, y, button);
    }

    /** A field that does not hold a number yet, such as an empty one or a lone minus sign, keeps the seat's points. */
    void keyTyped(char character, int key) {
        int focused = -1;
        for (int i = 0; i < boxes.size(); i++) if (boxes.get(i).isFocused()) focused = i;
        if (key == Keyboard.KEY_TAB) {
            int next = focused < 0 ? 0 : Math.floorMod(focused + (GuiScreen.isShiftKeyDown() ? -1 : 1), boxes.size());
            for (int i = 0; i < boxes.size(); i++) boxes.get(i).setFocused(i == next);
            return;
        }
        if (focused < 0 || !boxes.get(focused).textboxKeyTyped(character, key)) return;
        try {
            points.set(focused, Long.parseLong(boxes.get(focused).getText()));
        } catch (NumberFormatException ignored) {
            return;
        }
        recompute();
    }

    void draw(ResultFrame.Rect panel) {
        int left = panel.left() + CalculatorScreen.INSET, span = panel.width() - 2 * CalculatorScreen.INSET;
        int top = panel.top() + CalculatorScreen.INSET, titleRoom = span;
        String title = screen.text("standings");
        if (live != null && live.get() != null) {
            String load = screen.text("standings.load");
            int width = font.getStringWidth(load) + 16;
            titleRoom = span - width - 8;
            screen.button(left + span - width, top - 3, width, 18, load, Style.TILE, this::reload);
        }
        if (font.getStringWidth(title) * 2 <= titleRoom) big(true, title, left, top - 2, IVORY, 2, -1);
        else cell(title, left, top + 2, titleRoom, IVORY, null);

        int seats = points.size(), seatsTop = top + 24, seatWidth = (span - GAP * (seats - 1)) / seats;
        for (int seat = 0; seat < seats; seat++) {
            int x = left + seat * (seatWidth + GAP);
            groove(x, seatsTop, seatWidth, SEAT_HEIGHT, seat == owner, false);
            cell(CalculatorScreen.seatName(seat), x + PAD, seatsTop + 4, seatWidth - 2 * PAD, seat == owner ? GOLD : MUTED, null);
            var box = boxes.get(seat);
            box.x = x + PAD;
            box.y = seatsTop + 15;
            box.width = seatWidth - 2 * PAD;
            editBox(box);
        }
        int tableTop = seatsTop + SEAT_HEIGHT + GAP + 2;
        if (overtakes.isEmpty()) {
            String leading = screen.text("standings.leading");
            int width = Math.min(span, font.getStringWidth(leading));
            text(leading, left + (span - width) / 2, tableTop + HEADER + (ROW - 8) / 2, span, MUTED, true);
        } else table(left, tableTop, span);
        screen.back(left, span, panel.bottom() - CalculatorScreen.INSET - 20);
    }

    /**
     * The seat and gap columns fit their widest entry; the three ways of winning share the rest equally. A header too
     * wide for its column takes up to three lines, and the headers share their bottom line.
     */
    private void table(int left, int top, int span) {
        // The seat column needs no caption: its entries name the seats.
        var headers = List.of("", screen.text("standings.gap"), screen.text("standings.direct"),
            screen.text("standings.other"), screen.text("standings.self_draw"));
        int seatColumn = 0, gapColumn = font.getStringWidth(headers.get(1));
        for (var entry : overtakes) {
            seatColumn = Math.max(seatColumn, font.getStringWidth(CalculatorScreen.seatName(entry.seat())));
            gapColumn = Math.max(gapColumn, font.getStringWidth(Long.toString(entry.gap())));
        }
        int inner = span - 2 * PAD;
        seatColumn = Math.min(seatColumn, inner / 5);
        gapColumn = Math.min(gapColumn, inner / 5);
        int rest = inner - seatColumn - gapColumn - 4 * COLUMN_GAP, each = rest / 3;
        int[] widths = {seatColumn, gapColumn, each, each, rest - 2 * each}, xs = new int[widths.length];
        xs[0] = left + PAD;
        for (int i = 1; i < xs.length; i++) xs[i] = xs[i - 1] + widths[i - 1] + COLUMN_GAP;

        var split = new ArrayList<List<String>>();
        int lines = 1;
        for (int i = 0; i < headers.size(); i++) {
            split.add(font.listFormattedStringToWidth(headers.get(i), Math.max(10, widths[i])));
            lines = Math.max(lines, Math.min(3, split.get(i).size()));
        }
        for (int i = 0; i < headers.size(); i++) {
            var header = split.get(i);
            if (header.size() > 3) cell(headers.get(i), xs[i], top + 2 + (lines - 1) * 10, widths[i], MUTED, null);
            else for (int line = 0; line < header.size(); line++)
                font.drawStringWithShadow(header.get(line), xs[i], top + 2 + (lines - header.size() + line) * 10, MUTED);
        }
        int y = top + lines * 10 + 4;
        for (var entry : overtakes) {
            int textY = y + (ROW - 8) / 2;
            groove(left, y, span, ROW, false, false);
            cell(CalculatorScreen.seatName(entry.seat()), xs[0], textY, widths[0], IVORY, null);
            cell(Long.toString(entry.gap()), xs[1], textY, widths[1], IVORY, null);
            requirement(entry.direct(), false, xs[2], textY, widths[2]);
            requirement(entry.other(), false, xs[3], textY, widths[3]);
            requirement(entry.selfDraw(), true, xs[4], textY, widths[4]);
            y += ROW + 4;
        }
    }

    private void requirement(Requirement need, boolean selfDraw, int x, int y, int width) {
        if (need == null) {
            cell(screen.text("standings.impossible"), x, y, width, DISABLED, null);
            return;
        }
        String gain = format("calculator.mchjong.standings.gain", (need.gain() > 0 ? "+" : "") + need.gain());
        // Below the limits, a Riichi requirement is the payment that suffices, which hands of several han and fu reach.
        boolean payment = input.variant() == MahjongVariant.RIICHI && need.limit() == null;
        cell(payment ? payment(need, selfDraw) : value(need), x, y, width, IVORY,
            payment ? format("ui.mchjong.han_fu", need.units(), need.fu()) + "\n" + gain : gain);
    }

    /** A Riichi payment as players quote it: the ron amount, or what a non-dealer and the dealer each pay on a tsumo. */
    private String payment(Requirement need, boolean selfDraw) {
        var paid = need.paid();
        long most = paid.stream().mapToLong(Long::longValue).max().orElse(0);
        if (!selfDraw) return Long.toString(most);
        if (owner == 0) return format("calculator.mchjong.standings.tsumo_all", most);
        long nonDealer = 0;
        for (int seat = 1; seat < paid.size(); seat++) if (seat != owner) nonDealer = Math.max(nonDealer, paid.get(seat));
        return format("calculator.mchjong.standings.tsumo_split", nonDealer, paid.getFirst());
    }

    /** The hand value in the variant's own unit, or a Riichi limit by its name. */
    private String value(Requirement need) {
        int units = need.units();
        return switch (input.variant().key()) {
            case "riichi" -> format(ScoreAnnouncements.SUBTITLES.get(need.limit()));
            case "mcr" -> format("mcr.mchjong.total_fan", units);
            case "sichuan" -> format("sichuan.mchjong.fan_value", units, ((SichuanRules) input.rules()).value(units));
            case "taiwan" -> format("taiwan.mchjong.tai", units);
            case "hong_kong" -> format("hong_kong.mchjong.faan", units);
            default -> TableResultState.zungJungPoints(units);
        };
    }

    /** Draws {@code text} cut to {@code width}; hovering shows the whole text when it was cut, then {@code more}. */
    private void cell(String text, int x, int y, int width, int color, String more) {
        text(text, x, y, width, color, true);
        boolean cut = font.getStringWidth(text) > width;
        String tip = !cut ? more : more == null ? text : text + "\n" + more;
        if (tip != null) screen.tip(x, y - 4, width, 16, tip);
    }
}
