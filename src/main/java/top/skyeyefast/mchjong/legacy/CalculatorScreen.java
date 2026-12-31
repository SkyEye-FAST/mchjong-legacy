package top.skyeyefast.mchjong.legacy;

import static top.skyeyefast.mchjong.legacy.MahjongUi.*;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.IntConsumer;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.resources.I18n;
import org.apache.logging.log4j.LogManager;
import org.lwjgl.input.Keyboard;
import top.skyeyefast.mchjong.engine.*;

final class CalculatorScreen extends GuiScreen {
    private final List<Hit> hits = new ArrayList<>();
    private final GuiScreen parent;
    private final List<CalculatorInput> wins;
    private CalculatorInput imported;
    private List<Long> importedPoints;
    private List<HandCalculator.Preset> presets;
    private int winner;
    private List<String> tooltip = List.of();
    private CalculatorDraft draft;
    private boolean invalidArrangement;
    private record Evaluation(CalculatorResult result, NextHan next, FuBreakdown fu) {}
    private CompletableFuture<Evaluation> result;
    private List<Long> points;
    private CalculatorStandingsPanel standings;
    private CalculatorReceipt receipt;
    private int variant, preset, page = -1;
    private int left, span, mouseX, mouseY;

    static void open() { Minecraft.getMinecraft().displayGuiScreen(new CalculatorScreen((GuiScreen) null, List.of())); }

    static void open(CalculatorInput input, List<Long> points) {
        Minecraft.getMinecraft().displayGuiScreen(new CalculatorScreen(input, points));
    }

    private CalculatorScreen(CalculatorInput input, List<Long> points) {
        parent = null;
        wins = List.of();
        imported = input;
        importedPoints = points == null ? null : List.copyOf(points);
        load(input);
        variant = HandCalculators.all().indexOf(draft.calculator);
        presets = presets(draft.calculator);
        for (int i = 0; i < presets.size(); i++) if (presets.get(i).rules().equals(input.rules())) preset = i;
    }

    private List<HandCalculator.Preset> presets(HandCalculator calculator) {
        var options = calculator.presets();
        if (imported == null || imported.variant() != calculator.variant()
                || options.stream().anyMatch(p -> p.rules().equals(imported.rules()))) return options;
        var expanded = new ArrayList<>(options);
        expanded.addFirst(new HandCalculator.Preset("table", "calculator.mchjong.rules.table", imported.rules()));
        return expanded;
    }

    CalculatorScreen(GuiScreen parent, List<CalculatorInput> wins) {
        this.parent = parent;
        this.wins = wins;
        if (!wins.isEmpty()) loadWinner(0);
        else if (parent instanceof TableScreen table) loadCurrent(table);
        else select(0, 0);
    }

    private void loadWinner(int index) {
        winner = Math.floorMod(index, wins.size());
        load(wins.get(winner));
    }

    private void load(CalculatorInput input) {
        hits.clear();
        if (draft != null && input.variant() != draft.calculator.variant()) points = null;
        draft = CalculatorDraft.fromInput(input);
        page = -1;
        evaluate();
    }

    private void loadCurrent(TableScreen table) {
        var input = table.currentHand();
        invalidArrangement = input == null;
        if (input == null) {
            hits.clear();
            page = -1;
            draft = table.blankHand();
            evaluate();
        } else load(input);
    }

    private void close() {
        if (parent instanceof TableScreen table) table.closeCalculator();
        else mc.displayGuiScreen(parent);
    }

    @Override protected void keyTyped(char character, int key) {
        if (standings != null || receipt != null) {
            if (key == Keyboard.KEY_ESCAPE) closePage();
            else if (standings != null) standings.keyTyped(character, key);
            else receipt.keyTyped(key);
            return;
        }
        if (key == Keyboard.KEY_ESCAPE) {
            if (page >= 0) showPage(-1);
            else close();
        } else if (key == Keyboard.KEY_BACK && page == -1) {
            if (!draft.hand.isEmpty()) draft.remove(draft.hand.getLast());
            else if (!draft.melds.isEmpty()) draft.remove(draft.melds.getLast().tiles().getFirst());
            else return;
            evaluate();
        }
    }

    @Override public void updateScreen() {
        if (standings != null) standings.tick();
    }

    void closePage() {
        standings = null;
        receipt = null;
        hits.clear();
    }

    private void openStandings() {
        var input = draft.input();
        int count = input.rules() instanceof RiichiRules rules ? rules.players() : 4;
        Supplier<List<Long>> source = parent instanceof TableScreen t ? t::calculatorPoints
            : imported != null && imported.variant() == input.variant() ? () -> importedPoints : null;
        var live = source == null ? null : source.get();
        if (live == null || live.size() != count) source = null;
        if (points == null || points.size() != count) points = new ArrayList<>(source == null
            ? Collections.nCopies(count, CalculatorStandings.startingPoints(input.variant(), input.rules())) : live);
        hits.clear();
        standings = new CalculatorStandingsPanel(this, input, points, source);
    }

    @Override public boolean doesGuiPauseGame() { return false; }

    private void select(int game, int rules) {
        hits.clear();
        var calculators = HandCalculators.all();
        variant = Math.floorMod(game, calculators.size());
        var calculator = calculators.get(variant);
        if (draft != null && calculator.variant() != draft.calculator.variant()) points = null;
        presets = presets(calculator);
        preset = Math.floorMod(rules, presets.size());
        draft = new CalculatorDraft(calculator, presets.get(preset).rules());
        page = -1;
        evaluate();
    }

    private void evaluate() {
        var input = draft.input();
        var calculator = draft.calculator;
        result = CompletableFuture.supplyAsync(() -> {
            var value = calculator.evaluate(input);
            return input.variant() == MahjongVariant.RIICHI && value instanceof CalculatorResult.Complete complete
                    && complete.score().qualifies()
                ? new Evaluation(value, RiichiCalculatorDetails.nextHan(input), RiichiCalculatorDetails.fu(input))
                : new Evaluation(value, null, null);
        }).exceptionally(error -> {
            LogManager.getLogger("mchjong").error("Could not evaluate mahjong hand", error);
            return new Evaluation(new CalculatorResult.Invalid("score"), null, null);
        });
    }

    String text(String key, Object... args) {
        String specific = "calculator.mchjong." + draft.calculator.variant().key() + "." + key;
        return I18n.format(I18n.hasKey(specific) ? specific : "calculator.mchjong." + key, args);
    }

    @Override public void drawScreen(int x, int y, float ticks) {
        mouseX = x;
        mouseY = y;
        hits.clear();
        tooltip = List.of();
        span = Math.min(width - 24, 500);
        left = (width - span) / 2;
        panel(0, 0, width, height);
        if (standings != null || receipt != null) {
            if (standings != null) standings.draw(left, span);
            else receipt.draw(left, span);
            if (!tooltip.isEmpty()) drawHoveringText(tooltip, x, y);
            return;
        }
        int pointsWidth = Math.min(span / 3, fontRenderer.getStringWidth(text("standings")) + 18);
        int header = span - pointsWidth - 4;
        int half = header / 2 - 2;
        button(left + header + 4, 11, pointsWidth, text("standings"), Style.TILE, _ -> openStandings());
        String game = I18n.format("variant.mchjong." + draft.calculator.variant().key());
        if (wins.isEmpty() && parent instanceof TableScreen table) {
            centered(game, left + half / 2, 16, half, GOLD);
            button(left + half + 4, 11, header - half - 4, text("import_hand"), Style.TILE, _ -> loadCurrent(table));
        } else if (wins.isEmpty()) {
            button(left, 11, presets.size() == 1 ? header : half, game, Style.PRIMARY, step -> select(variant + step, 0));
            if (presets.size() > 1) button(left + half + 4, 11, header - half - 4,
                I18n.format(presets.get(preset).translationKey()), Style.TILE, step -> select(variant, preset + step));
        } else {
            centered(game, left + half / 2, 16, half, GOLD);
            String wind = wins.get(winner).situation().get("seat_wind");
            String label = text("seat", I18n.format("wind.mchjong." + wind));
            if (wins.size() == 1) centered(label, left + header - half / 2, 16, half, IVORY);
            else button(left + half + 4, 11, header - half - 4, label + "   " + (winner + 1) + " / " + wins.size(),
                Style.TILE, step -> loadWinner(winner + step));
        }
        if (page >= 0) settings();
        else {
            palette();
            hand();
            analysis(result.getNow(null));
        }
        if (!tooltip.isEmpty()) drawHoveringText(tooltip, x, y);
    }

    private void palette() {
        int w = Math.min(24, Math.min((height - 145) / 6, (span - 102) / 12));
        int step = w * 3 / 2 + 1;
        int top = 35;
        for (int face : draft.faces) {
            int row, col;
            if (Tile.isFlower(face)) {
                row = (face - 136) / 2;
                col = 10 + (face - 136) % 2;
            } else {
                row = Tile.kind(face) / 9;
                col = Tile.red(face) ? 9 : Tile.kind(face) % 9;
            }
            int x = left + col * w, y = top + row * step;
            var tiles = draft.selection(face);
            boolean hover = !tiles.isEmpty() && hit(x, y, w, step, _ -> {
                invalidArrangement = false;
                draft.add(draft.selection(face));
                evaluate();
            });
            TableScreen.tile(face, x, hover ? y - 2 : y, w, draft.calculator.variant());
            if (tiles.isEmpty()) drawRect(x, y, x + w - 1, y + step - 1, 0x99091e1b);
        }
        int controls = left + 12 * w + 3, size = left + span - controls;
        button(controls, top, size, text("target." + draft.target.key), Style.PRIMARY, direction -> {
            int index = draft.targets.indexOf(draft.target);
            draft.target = draft.targets.get(Math.floorMod(index + direction, draft.targets.size()));
        });
        button(controls, top + step, size, I18n.format("legacy.mchjong.situation"), Style.TILE, _ -> showPage(0));
        button(controls, top + step * 2, size, text("clear"), Style.TILE, _ -> { draft.clear(); evaluate(); });
        button(controls, top + step * 3, size, I18n.format("gui.done"), Style.TILE, _ -> close());
    }

    private void hand() {
        int y = height - 109;
        groove(left, y, span, 51, false, false);
        if (draft.hand.isEmpty() && draft.melds.isEmpty()) {
            String key = invalidArrangement ? "legacy.mchjong.manual_entry" : "legacy.mchjong.calculator_help";
            centered(I18n.format(key), width / 2, y + 10, span - 10, IVORY);
        }
        int count = draft.hand.size() + draft.melds.stream().mapToInt(m -> m.tiles().size()).sum();
        int size = Math.min(17, (span - 14 - draft.melds.size() * 4) / Math.max(1, count));
        int x = left + 5;
        for (var group : draft.melds) {
            String label = text("target." + switch (group.type()) {
                case SEQUENCE -> "sequence";
                case TRIPLET -> "triplet";
                case CONCEALED_QUAD -> "concealed_kong";
                case OPEN_QUAD, ADDED_QUAD -> "open_kong";
            });
            for (int tile : group.tiles()) x = entry(tile, x, y + 3, size, label);
            x += 4;
        }
        for (int tile : draft.hand) {
            if (draft.needed() < 0 && tile == draft.hand.getLast()) {
                x += 4;
                drawRect(x, y + 3 + size * 3 / 2, x + size - 1, y + 5 + size * 3 / 2, GOLD);
            }
            x = entry(tile, x, y + 3, size, text("target.hand"));
        }
        x = left + 5;
        for (var list : List.of(draft.flowers, draft.norths, draft.dora, draft.ura)) {
            if (list.isEmpty()) continue;
            String label = text(list == draft.flowers ? "flowers" : list == draft.norths ? "target.north"
                : list == draft.dora ? "target.dora" : "target.ura");
            for (int tile : list) x = entry(tile, x, y + 31, 12, label);
            x += 5;
        }
    }

    private int entry(int tile, int x, int y, int size, String label) {
        boolean hover = hit(x, y, size, size * 3 / 2, _ -> { draft.remove(tile); evaluate(); });
        TableScreen.tile(tile, x, hover ? y - 2 : y, size, draft.calculator.variant());
        if (hover) tooltip = List.of(label);
        return x + size;
    }

    private void showPage(int index) {
        hits.clear();
        page = index;
    }

    private void settings() {
        int rows = (height - 68) / 28;
        int column = span / 2;
        var fields = draft.setup.fields();
        int pages = Math.ceilDiv(fields.size(), 2 * rows);
        int start = page * 2 * rows;
        for (int i = 0; i < Math.min(2 * rows, fields.size() - start); i++) {
            var field = fields.get(start + i);
            int x = left + i % 2 * column, y = 35 + i / 2 * 28;
            boolean active = !draft.situation.inapplicable().contains(field.id());
            boolean hover = active && hit(x, y, column - 2, 26, direction -> {
                draft.change(field, direction);
                evaluate();
            });
            groove(x, y, column - 2, 26, false, hover);
            String value = draft.situation.values().get(field.id());
            String label = switch (field.type()) {
                case COUNT -> value;
                case TOGGLE -> I18n.format(value.equals("true") ? "options.on" : "options.off");
                case CHOICE -> CalculatorDraft.WINDS.contains(value) ? I18n.format("wind.mchjong." + value)
                    : value.equals("none") && !active ? "-" : text("field." + field.id() + "." + value);
            };
            String caption = field.id().equals("last_tile") && !"self_draw".equals(draft.situation.values().get("method"))
                ? text("field.last_tile.discard") : text("field." + field.id());
            centered(caption, x + column / 2, y + 3, column - 8, active ? IVORY : 0xffa9aba6);
            centered(label, x + column / 2, y + 15, column - 8, active ? GOLD : 0xffa9aba6);
        }
        button(width / 2 - 65, height - 31, 130, I18n.format("gui.done"), Style.PRIMARY, _ -> showPage(-1));
        if (pages > 1) {
            iconButton(left, height - 31, 42, 19, Icon.LEFT, Style.TILE,
                hit(left, height - 31, 42, 19, _ -> showPage(Math.floorMod(page - 1, pages))));
            iconButton(left + span - 42, height - 31, 42, 19, Icon.RIGHT, Style.TILE,
                hit(left + span - 42, height - 31, 42, 19, _ -> showPage((page + 1) % pages)));
        }
    }

    private void analysis(Evaluation evaluation) {
        var value = evaluation == null ? null : evaluation.result();
        int y = height - 53;
        String title = switch (value) {
            case null -> "...";
            case CalculatorResult.Invalid invalid -> text(switch (invalid.reason()) {
                case "void_suit", "flower_event" -> "invalid." + invalid.reason();
                default -> "invalid";
            });
            case CalculatorResult.Incomplete _ -> text("incomplete", Math.max(1, draft.needed()));
            case CalculatorResult.Complete complete -> {
                var score = complete.score();
                if (!score.qualifies()) yield text("unqualified");
                for (int i = 0; i < score.deltas().size(); i++) {
                    int w = span / score.deltas().size();
                    int x = left + w * i;
                    long delta = score.deltas().get(i);
                    plaque(x, y + 14, w - 2, 27, false);
                    centered(I18n.format("wind.mchjong." + CalculatorDraft.WINDS.get(i)), x + w / 2, y + 17, w - 4, IVORY);
                    centered((delta > 0 ? "+" : "") + delta, x + w / 2, y + 29, w - 4, deltaColor(delta));
                }
                yield scoreText(score) + "    " + text("standings.gain", score.winnerGain());
            }
            case CalculatorResult.NotReady progress -> {
                var tiles = progress.effective();
                for (int i = 0; i < tiles.size(); i++) {
                    var tile = tiles.get(i);
                    if (suggestion(i, tiles.size(), tile.kind(), tile.remaining())) tooltip = List.of(remaining(tile.remaining()));
                }
                yield shanten(progress.shanten()) + "    " + effective(tiles);
            }
            case CalculatorResult.Ready ready -> {
                var waits = ready.waits();
                for (int i = 0; i < waits.size(); i++) {
                    var wait = waits.get(i);
                    if (suggestion(i, waits.size(), wait.kind(), wait.remaining())) tooltip = List.of(remaining(wait.remaining()),
                        gain("discard", wait.discardWin()), gain("self_draw", wait.selfDraw()));
                }
                yield text("waits", waits.size(), waits.stream().mapToInt(CalculatorResult.Wait::remaining).sum());
            }
            case CalculatorResult.NotWinning miss -> {
                var discards = miss.discards();
                for (int i = 0; i < discards.size(); i++) {
                    var choice = discards.get(i);
                    if (suggestion(i, discards.size(), choice.kind(), -1)) tooltip = List.of(shanten(choice.shanten()), effective(choice.effective()));
                }
                yield text("not_winning") + (discards.isEmpty() ? "" : "    " + text("discards"));
            }
        };
        int room = span;
        if (evaluation != null && value instanceof CalculatorResult.Complete complete && complete.score().qualifies()) {
            int w = Math.min(span / 3, fontRenderer.getStringWidth(text("details")) + 16);
            room -= w + 4;
            int x = left + span - w;
            MahjongUi.button(x, y - 4, w, 17, text("details"), Style.TILE, hit(x, y - 4, w, 17, _ -> {
                hits.clear();
                receipt = new CalculatorReceipt(this, draft.input(), complete.score(), evaluation.fu(), evaluation.next());
            }));
            if (evaluation.next() != null) {
                String more = CalculatorReceipt.next(evaluation.next());
                if (fontRenderer.getStringWidth(title + "    " + more) <= room) title += "    " + more;
                else tip(left, y - 4, room, 17, List.of(title, more));
            }
        }
        centered(title, left + room / 2, y + 1, room, GOLD);
    }

    private boolean suggestion(int index, int count, int kind, int remaining) {
        int w = Math.min(remaining >= 0 ? 14 : 18, span / count);
        int x = (width - w * count) / 2 + w * index, y = height - 38;
        boolean hover = mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + w * 3 / 2;
        TableScreen.tile(Tile.id(kind, 0, false), x, hover ? y - 2 : y, w, draft.calculator.variant());
        if (remaining >= 0) centered(Integer.toString(remaining), x + w / 2, y + w * 3 / 2 + 1, w,
            remaining > 0 ? MUTED : NEGATIVE);
        return hover;
    }

    private String shanten(int n) { return n == 0 ? text("ready") : text("shanten." + (n == 1 ? "one" : "other"), n); }

    private String effective(List<CalculatorResult.Effective> tiles) {
        return text("effective", tiles.size(), tiles.stream().mapToInt(CalculatorResult.Effective::remaining).sum());
    }

    private String remaining(int n) { return I18n.format("ui.mchjong.remaining." + (n == 1 ? "one" : "other"), n); }

    private String gain(String method, CalculatorScore score) {
        String label = text("field.method." + method);
        return score == null ? text("wait.no_win", label) : text("wait.gain", label, score.winnerGain());
    }

    String scoreText(CalculatorScore score) {
        return switch (score.nativeScore()) {
            case HandScore s -> s.yakuman() > 0 ? CalculatorReceipt.naturalGrade(s.yakuman())
                : I18n.format("ui.mchjong.han_fu", s.han(), s.fu());
            case McrHandScore s -> I18n.format("mcr.mchjong.total_fan", s.totalFan());
            case SichuanSettlement.Score s -> I18n.format("sichuan.mchjong.fan_value", s.fan(), s.value());
            case TaiwanHandAnalyzer.Score s -> I18n.format("taiwan.mchjong.tai", s.getTai());
            case TaiwanHandAnalyzer.FlowerScore s -> I18n.format("taiwan.mchjong.tai", s.getTai());
            case HongKongHandScore s -> I18n.format("hong_kong.mchjong.faan", s.faan());
            case ZungJungHandScore s -> I18n.format("zung_jung.mchjong.points." + (s.points() == 1 ? "one" : "other"), s.points());
            default -> throw new IllegalStateException("Unexpected calculator score");
        };
    }

    void button(int x, int y, int w, String label, Style style, IntConsumer click) {
        boolean hover = hit(x, y, w, 19, click);
        MahjongUi.button(x, y, w, 19, label, style, hover);
    }

    void tip(int x, int y, int w, int h, List<String> lines) {
        if (mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h) tooltip = lines;
    }

    boolean hit(int x, int y, int w, int h, IntConsumer click) {
        var hit = new Hit(x, y, w, h, click);
        hits.add(hit);
        return hit.contains(mouseX, mouseY);
    }

    @Override protected void mouseClicked(int x, int y, int button) {
        if (button > 1) return;
        if (standings != null) standings.mouseClicked(x, y, button);
        for (var hit : hits) {
            if (hit.contains(x, y)) {
                MahjongUi.playClick();
                hit.click.accept(button == 0 ? 1 : -1);
                return;
            }
        }
    }

    private record Hit(int x, int y, int width, int height, IntConsumer click) {
        boolean contains(int mx, int my) { return mx >= x && mx < x + width && my >= y && my < y + height; }
    }
}
