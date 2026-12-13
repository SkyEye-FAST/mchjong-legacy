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

/** A child of the existing calculator, so editing points never closes a live table container. */
final class CalculatorStandingsPanel {
    private final CalculatorScreen screen;
    private final CalculatorInput input;
    private final List<Long> points;
    private final Supplier<List<Long>> source;
    private final FontRenderer font = Minecraft.getMinecraft().fontRenderer;
    private final List<GuiTextField> boxes = new ArrayList<>();
    private final int owner;
    private List<Overtake> rows;

    CalculatorStandingsPanel(CalculatorScreen screen, CalculatorInput input, List<Long> points, Supplier<List<Long>> source) {
        this.screen = screen;
        this.input = input;
        this.points = points;
        this.source = source;
        owner = Math.max(0, CalculatorDraft.WINDS.indexOf(input.situation().get("seat_wind")));
        for (long score : points) {
            var box = new GuiTextField(boxes.size(), font, 0, 0, 80, 20);
            box.setMaxStringLength(Math.max(12, Long.toString(score).length()));
            box.setValidator(value -> value.matches("-?[0-9]*"));
            box.setText(Long.toString(score));
            boxes.add(box);
        }
        compute();
    }

    private void compute() {
        rows = CalculatorStandings.overtakes(input.variant(), input.rules(), List.copyOf(points), input.situation());
    }

    private void reload() {
        var live = source.get();
        if (live == null || live.size() != points.size()) return;
        for (int i = 0; i < points.size(); i++) {
            points.set(i, live.get(i));
            var box = boxes.get(i);
            String score = live.get(i).toString();
            box.setMaxStringLength(Math.max(12, score.length()));
            box.setText(score);
        }
        compute();
    }

    void tick() { boxes.forEach(GuiTextField::updateCursorCounter); }

    void mouseClicked(int x, int y, int button) {
        for (var box : boxes) box.mouseClicked(x, y, button);
    }

    void keyTyped(char character, int key) {
        if (key == Keyboard.KEY_TAB) {
            int focused = -1;
            for (int i = 0; i < boxes.size(); i++) if (boxes.get(i).isFocused()) focused = i;
            int next = focused == -1 ? 0 : Math.floorMod(focused + (GuiScreen.isShiftKeyDown() ? -1 : 1), boxes.size());
            for (int i = 0; i < boxes.size(); i++) boxes.get(i).setFocused(i == next);
            return;
        }
        for (int i = 0; i < boxes.size(); i++) {
            var box = boxes.get(i);
            if (!box.textboxKeyTyped(character, key)) continue;
            try {
                long value = Long.parseLong(box.getText());
                if (value != points.get(i)) {
                    points.set(i, value);
                    compute();
                }
            } catch (NumberFormatException ignored) {
                // An empty field or a lone minus keeps the last valid balance until typing finishes.
            }
            return;
        }
    }

    void draw(int left, int span) {
        int top = Math.max(10, screen.height / 2 - 107);
        int title = span;
        if (source != null) {
            int load = Math.min(span / 2, font.getStringWidth(screen.text("standings.load")) + 18);
            screen.button(left + span - load, top, load, screen.text("standings.load"), Style.TILE, step -> reload());
            title -= load + 4;
        }
        cell(screen.text("standings"), left, top + 5, title, GOLD);
        int width = (span + 4) / points.size();
        for (int i = 0; i < points.size(); i++) {
            int x = left + i * width;
            groove(x, top + 24, width - 4, 41, i == owner, false);
            cell(seat(i), x + 2, top + 28, width - 8, i == owner ? GOLD : IVORY);
            var box = boxes.get(i);
            box.x = x + 4;
            box.y = top + 40;
            box.width = width - 12;
            editBox(box);
        }
        if (rows.isEmpty()) cell(screen.text("standings.leading"), left, top + 128, span, IVORY);
        else drawTable(left, top + 70, span);
        screen.button(left + (span - 120) / 2, top + 195, 120, format("gui.back"), Style.PRIMARY, step -> screen.closePage());
    }

    private String seat(int index) {
        return screen.text("seat", format("wind.mchjong." + CalculatorDraft.WINDS.get(index)));
    }

    private void drawTable(int left, int top, int span) {
        var labels = List.of("", screen.text("standings.gap"), screen.text("standings.direct"),
            screen.text("standings.other"), screen.text("standings.self_draw"));
        int name = 0, gap = font.getStringWidth(labels.get(1));
        for (var row : rows) {
            name = Math.max(name, font.getStringWidth(seat(row.seat())));
            gap = Math.max(gap, font.getStringWidth(Long.toString(row.gap())));
        }
        name = Math.min(name + 6, span / 5);
        gap = Math.min(gap + 6, span / 5);
        int w = (span - name - gap) / 3;
        int[] widths = {name, gap, w, w, span - name - gap - 2 * w};
        int x = left;
        for (int i = 0; i < labels.size(); i++) {
            var header = labels.get(i);
            var lines = font.listFormattedStringToWidth(header, widths[i] - 4);
            if (lines.size() > 3) cell(header, x, top + 20, widths[i], MUTED);
            else for (int line = 0; line < lines.size(); line++)
                cell(lines.get(line), x, top + (3 - lines.size() + line) * 10, widths[i], MUTED);
            x += widths[i];
        }
        int y = top + 33;
        for (var row : rows) {
            groove(left, y, span, 24, false, false);
            cell(seat(row.seat()), left, y + 8, name, IVORY);
            cell(Long.toString(row.gap()), left + name, y + 8, gap, IVORY);
            x = left + name + gap;
            requirement(row.direct(), false, x, y + 8, w);
            requirement(row.other(), false, x + w, y + 8, w);
            requirement(row.selfDraw(), true, x + 2 * w, y + 8, widths[4]);
            y += 28;
        }
    }

    private void requirement(Requirement need, boolean self, int x, int y, int w) {
        if (need == null) {
            cell(screen.text("standings.impossible"), x, y, w, DISABLED);
            return;
        }
        int units = need.units();
        boolean quoted = input.variant() == MahjongVariant.RIICHI && need.limit() == null;
        String value = switch (input.variant().key()) {
            case "riichi" -> quoted ? payment(need.paid(), self) : format(ScoreAnnouncements.SUBTITLES.get(need.limit()));
            case "mcr" -> format("mcr.mchjong.total_fan", units);
            case "sichuan" -> format("sichuan.mchjong.fan_value", units, ((SichuanRules) input.rules()).value(units));
            case "taiwan" -> format("taiwan.mchjong.tai", units);
            case "hong_kong" -> format("hong_kong.mchjong.faan", units);
            case "zung_jung" -> CalculatorReceipt.zungJung(units);
            default -> Integer.toString(units);
        };
        var hint = new ArrayList<String>();
        if (quoted) hint.add(format("ui.mchjong.han_fu", units, need.fu()));
        hint.add(screen.text("standings.gain", (need.gain() > 0 ? "+" : "") + need.gain()));
        cell(value, x, y, w, IVORY, hint);
    }

    private String payment(List<Long> paid, boolean self) {
        long max = paid.stream().mapToLong(Long::longValue).max().orElse(0);
        if (!self) return Long.toString(max);
        if (owner == 0) return screen.text("standings.tsumo_all", max);
        long child = 0;
        for (int i = 1; i < paid.size(); i++) if (i != owner) child = Math.max(child, paid.get(i));
        return screen.text("standings.tsumo_split", child, paid.getFirst());
    }

    private void cell(String text, int x, int y, int w, int color) { cell(text, x, y, w, color, List.of()); }

    private void cell(String text, int x, int y, int w, int color, List<String> more) {
        centered(text, x + w / 2, y, w - 4, color);
        var hint = new ArrayList<String>();
        if (font.getStringWidth(text) > w - 4) hint.add(text);
        hint.addAll(more);
        if (!hint.isEmpty()) screen.tip(x, y - 4, w, 17, hint);
    }
}
