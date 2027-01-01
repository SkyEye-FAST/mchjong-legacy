package top.skyeyefast.mchjong.legacy;

import java.io.IOException;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.resources.I18n;
import net.minecraft.util.text.TextComponentTranslation;
import org.apache.logging.log4j.LogManager;
import org.lwjgl.input.Keyboard;
import top.skyeyefast.mchjong.engine.CalculatorImports;
import top.skyeyefast.mchjong.engine.CalculatorInput;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.ReplayCodec;
import top.skyeyefast.mchjong.engine.ReplayMatch;
import top.skyeyefast.mchjong.engine.RiichiReplay;
import top.skyeyefast.mchjong.engine.SichuanReplay;
import top.skyeyefast.mchjong.engine.TaiwanReplay;
import top.skyeyefast.mchjong.engine.TenhouReplay;
import top.skyeyefast.mchjong.engine.Tile;

final class ReplayScreen extends ReplayPage {
    private static final double[] SPEEDS = {.5, 1, 2, 4};
    private final ReplayMatch match;
    private final ReplayListScreen parent;
    private final boolean holeWall;
    private final java.util.function.IntPredicate glassTile;
    private ReplayFrame.Timeline timeline;
    private List<ReplayFrame> frames;
    private int hand;
    private int step;
    private double ticks;
    private int viewer = -1, speed = 1;
    private enum Panel { TABLE, WALL, ROUNDS }
    private Panel panel = Panel.TABLE;
    private ReplayWall wall;
    private ReplayBoard board;
    private TableResultState resultState;
    private record Hit(int x, int y, int w, int h, Runnable click) {
        boolean contains(int mx, int my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    }
    private final TableResults results = new TableResults(this::help, () -> {});
    private final List<Hit> resultHits = new java.util.ArrayList<>();
    /** Null until the hand's settlement is first reached. */
    private TableResults.Page resultPage;
    private boolean resultExpanded;
    private boolean faceMenuOpen;
    private int faceMenuScroll;
    private int boardStep = -1, roundPage;
    private boolean immersive = true;
    private TileFaces faces;
    private GuiButton perspective, artwork, rate, camera, wallToggle, roundsToggle, resultToggle, back;
    private boolean playing;
    private boolean seeking;
    private GuiButton play;
    private GuiButton calculate;
    private GuiButton nativeExport, tenhouExport;
    private boolean exporting;
    private String exportStatus;
    private long exportStatusUntil;
    private List<CalculatorInput> wins;

    ReplayScreen(ReplayMatch match, ReplayListScreen parent) {
        this.match = match;
        this.parent = parent;
        var riichiRules = match.variant().key().equals("riichi")
            ? match.payload(RiichiReplay.class).rules() : null;
        holeWall = riichiRules != null && riichiRules.holeWall();
        glassTile = riichiRules != null && riichiRules.holeWall()
            ? tile -> tile >= 0 && riichiRules.glassTile(tile) : _ -> false;
        faces = TileFaces.of(match.variant());
        load(0);
    }

    private void load(int index) {
        timeline = ReplayFrame.playback(match, index);
        frames = timeline.frames();
        wins = null;
        wall = null;
        board = null;
        resultState = null;
        resultPage = null;
        results.reset();
        resultExpanded = true;
        faceMenuOpen = false;
        panel = Panel.TABLE;
        hand = index;
        step = 0;
    }

    TileFaces faces() { return ClientPresets.face(faces.id(), TileFaces.of(match.variant())); }

    private String name(int seat) {
        var member = match.participants().get(seat);
        String raw = member.name();
        return raw != null && I18n.hasKey(raw) ? I18n.format(raw) : raw;
    }

    static void receive(TableNetwork.Replay packet) {
        var client = Minecraft.getMinecraft();
        client.addScheduledTask(() -> {
            if (client.player == null) return;
            var table = client.currentScreen instanceof TableScreen t ? t : null;
            if (packet.window != 0) {
                if (table == null || !table.acceptsReplay(packet.window)) return;
            } else if (client.player.openContainer != client.player.inventoryContainer) return;
            try {
                var previous = table == null ? client.currentScreen : table.archive();
                // The player went on to the local files before the server answered.
                if (previous instanceof ReplayListScreen list && list.local()) return;
                if (packet.index) {
                    var next = new ReplayListScreen(ReplayCodec.decode(packet.json, ReplayMatch.Index.class));
                    if (table == null) client.displayGuiScreen(next);
                    else table.archive(next);
                    return;
                }
                var player = client.player;
                ReplayFiles.submit(() -> ReplayFiles.received(packet.json)).whenCompleteAsync((match, failure) -> {
                    if (client.player != player) return;
                    if (table != null) {
                        if (client.currentScreen != table || !table.acceptsReplay(packet.window) || table.archive() != previous) return;
                    } else if (client.currentScreen != previous || player.openContainer != player.inventoryContainer) return;
                    try {
                        if (failure != null) throw new IllegalArgumentException("Invalid replay", failure);
                        var next = new ReplayScreen(match, previous instanceof ReplayListScreen list ? list : null);
                        if (table == null) client.displayGuiScreen(next);
                        else table.archive(next);
                    } catch (RuntimeException invalid) {
                        LogManager.getLogger("mchjong").warn("Cannot open replay", invalid);
                        player.sendMessage(new TextComponentTranslation("message.mchjong.replay_unavailable"));
                    }
                }, client::addScheduledTask);
            } catch (RuntimeException invalid) {
                client.player.sendMessage(new TextComponentTranslation("message.mchjong.replay_unavailable"));
            }
        });
    }

    @Override public boolean doesGuiPauseGame() { return false; }

    @Override public void initGui() {
        if (viewer < 0) {
            viewer = 0;
            if (mc.player != null) for (int i = 0; i < match.participants().size(); i++)
                if (mc.player.getUniqueID().equals(match.participants().get(i).id())) viewer = i;
        }
        int bar = Math.min(690, width - 24), left = (width - bar) / 2;
        int unit = (bar + 3) / 6;
        perspective = addButton(new MahjongUi.Button(11, left, 29, unit - 3, 18, ""));
        artwork = addButton(new MahjongUi.Button(12, left + unit, 29, unit - 3, 18, ""));
        rate = addButton(new MahjongUi.Button(13, left + 2 * unit, 29, unit - 3, 18, ""));
        resultToggle = addButton(new MahjongUi.Button(19, left + 2 * unit, 29, unit - 3, 18, ""));
        camera = addButton(new MahjongUi.Button(16, left + 3 * unit, 29, unit - 3, 18, ""));
        wallToggle = addButton(new MahjongUi.Button(17, left + 4 * unit, 29, unit - 3, 18, ""));
        roundsToggle = addButton(new MahjongUi.Button(18, left + 5 * unit, 29, bar - 5 * unit, 18, ""));
        int stride = Math.min(34, (width - 24 - 148) / 8);
        int x = width / 2 - 4 * stride - 74;
        int y = height - 28;
        seeking = false;
        addButton(new MahjongUi.Button(0, x, y, stride - 3, 20, MahjongUi.Icon.BACK));
        addButton(new MahjongUi.Button(14, x + stride, y, stride - 3, 20, MahjongUi.Icon.UP));
        addButton(new MahjongUi.Button(7, x + 2 * stride, y, stride - 3, 20, MahjongUi.Icon.FIRST));
        addButton(new MahjongUi.Button(1, x + 3 * stride, y, stride - 3, 20, MahjongUi.Icon.LEFT));
        play = addButton(new MahjongUi.Button(2, x + 4 * stride, y, 67, 20, ""));
        x += 4 * stride + 70;
        addButton(new MahjongUi.Button(3, x, y, stride - 3, 20, MahjongUi.Icon.RIGHT));
        addButton(new MahjongUi.Button(8, x + stride, y, stride - 3, 20, MahjongUi.Icon.LAST));
        addButton(new MahjongUi.Button(15, x + 2 * stride, y, stride - 3, 20, MahjongUi.Icon.DROP));
        addButton(new MahjongUi.Button(4, x + 3 * stride, y, stride - 3, 20, MahjongUi.Icon.FORWARD));
        addButton(new MahjongUi.Button(5, x + 4 * stride + 4, y, 74, 20, I18n.format("gui.done")));
        calculate = addButton(new MahjongUi.Button(6, 0, 7, 1, 19, I18n.format("calculator.mchjong.open")));
        nativeExport = addButton(new MahjongUi.Button(9, 0, 7, 1, 19, I18n.format("replay.mchjong.export_native")));
        if (TenhouReplay.supports(match))
            tenhouExport = addButton(new MahjongUi.Button(10, 0, 7, 1, 19, I18n.format("replay.mchjong.export")));
        // An open settlement covers the playback controls and keeps only this button beside its page tabs.
        String leave = I18n.format("gui.back");
        int leaveWidth = Math.max(56, fontRenderer.getStringWidth(leave) + 16);
        back = addButton(new MahjongUi.Button(20, width - ResultFrame.CONTENT - leaveWidth, ResultFrame.CONTENT, leaveWidth, 18, leave));
        roundPage = hand / perPage();
        refresh();
    }

    private void refresh() {
        perspective.displayString = I18n.format("replay.mchjong.view", name(viewer));
        artwork.displayString = faces().label();
        camera.displayString = I18n.format(immersive ? "legacy.mchjong.replay_overview" : "ui.mchjong.view_immersive");
        wallToggle.displayString = I18n.format(panel == Panel.WALL ? "gui.back"
            : holeWall ? "ui.mchjong.result_indicators" : "replay.mchjong.wall");
        roundsToggle.displayString = I18n.format(panel == Panel.ROUNDS ? "gui.back" : "replay.mchjong.rounds");
        rate.displayString = I18n.format("replay.mchjong.speed", speed == 0 ? "0.5" : Integer.toString((int) SPEEDS[speed]));
        play.displayString = I18n.format(playing ? "replay.mchjong.pause" : "replay.mchjong.play");
        boolean last = step == frames.size() - 1, table = panel == Panel.TABLE;
        boolean shown = resultShown();
        for (var button : buttonList) button.visible = shown == (button == back);
        resultToggle.visible = table && last && !shown;
        resultToggle.displayString = I18n.format("ui.mchjong.view_results");
        rate.visible = !shown && !resultToggle.visible;
        for (var button : buttonList) button.enabled = switch (button.id) {
            case 0 -> hand > 0;
            case 1, 7 -> table && step > 0;
            case 2 -> table && frames.size() > 1;
            case 3, 8 -> table && !last;
            case 4 -> hand + 1 < match.handCount();
            case 9, 10 -> !exporting;
            case 11, 16 -> table;
            case 13 -> table;
            case 19 -> table && last;
            case 14, 15 -> table && timeline.jump(viewer, step, button.id == 15) >= 0;
            default -> true;
        };
        if (last && resultState == null) {
            resultState = TableResultState.fromReplay(match, hand, viewer, this::name);
            if (resultPage == null) resultPage = resultState.wins().isEmpty() && !resultState.drawWaits().isEmpty()
                ? TableResults.Page.POINTS : TableResults.Page.HAND;
        }
        if (last && wins == null) wins = CalculatorImports.fromReplay(match, hand);
        calculate.visible = table && last && !wins.isEmpty() && !shown;
        int buttons = 1 + (tenhouExport != null ? 1 : 0) + (calculate.visible ? 1 : 0);
        int span = (width - 118) / buttons, x = width - 12;
        for (GuiButton button : new GuiButton[] {tenhouExport, nativeExport, calculate}) {
            if (button == null || !button.visible) continue;
            button.width = Math.min(span - 3, fontRenderer.getStringWidth(button.displayString) + 12);
            button.x = x - button.width;
            x = button.x - 3;
        }
    }

    /** The settlement hides the same tiles as this player's view, so it is built again for another one. */
    private void view(int seat) {
        viewer = seat;
        resultState = null;
    }

    private void export(boolean tenhou) {
        if (exporting) return;
        exporting = true;
        var directory = ReplayFiles.directory(mc.gameDir.toPath());
        var player = mc.player;
        ReplayFiles.submit(() -> ReplayFiles.export(directory, match, tenhou)).whenCompleteAsync((path, failure) -> {
            exporting = false;
            refresh();
            if (failure != null) LogManager.getLogger("mchjong").error("Cannot export replay {}", match.id(), failure);
            exportStatus = failure == null ? I18n.format("replay.mchjong.export_path", path.getFileName())
                : I18n.format("replay.mchjong.export_failed");
            exportStatusUntil = Minecraft.getSystemTime() + 3500;
            if (player != null && mc.player == player) player.sendMessage(failure == null
                ? new TextComponentTranslation("replay.mchjong.export_path", path.toString())
                : new TextComponentTranslation("replay.mchjong.export_failed"));
        }, mc::addScheduledTask);
    }

    private void move(int action) {
        if (resultShown() && (action == 11 || action == 16)) return;
        if (panel != Panel.TABLE && switch (action) {
            case 0, 4, 5, 9, 10, 12, 17, 18, 20 -> false;
            default -> true;
        }) return;
        if (action < 11) {
            ticks = 0;
            if (action != 2) playing = false;
        }
        switch (action) {
            case 0, 4 -> {
                int next = hand + (action == 0 ? -1 : 1);
                if (next >= 0 && next < match.handCount()) {
                    load(next);
                }
            }
            case 1 -> step = Math.max(0, step - 1);
            case 2 -> {
                if (step == frames.size() - 1) step = 0;
                playing = frames.size() > 1 && !playing;
            }
            case 3 -> step = Math.min(frames.size() - 1, step + 1);
            case 5, 20 -> show(parent);
            case 6 -> openCalculator();
            case 7 -> step = 0;
            case 8 -> step = frames.size() - 1;
            case 9, 10 -> export(action == 10);
            case 11 -> view((viewer + 1) % match.participants().size());
            case 12 -> { faceMenuOpen = !faceMenuOpen; faceMenuScroll = 0; }
            case 13 -> speed = (speed + 1) % SPEEDS.length;
            case 14, 15 -> {
                int target = timeline.jump(viewer, step, action == 15);
                if (target >= 0) {
                    playing = false;
                    ticks = 0;
                    step = target;
                }
            }
            case 16 -> immersive = !immersive;
            case 19 -> {
                if (step == frames.size() - 1) resultExpanded = !resultExpanded;
            }
            case 17, 18 -> {
                var requested = action == 17 ? Panel.WALL : Panel.ROUNDS;
                panel = requested == panel ? Panel.TABLE : requested;
                playing = seeking = false;
                roundPage = hand / perPage();
                if (panel == Panel.WALL && wall == null) wall = ReplayWall.of(match, hand);
            }
        }
        refresh();
    }

    @Override public void updateScreen() {
        if (playing && (ticks += SPEEDS[speed]) >= 10) {
            ticks -= 10;
            if (++step == frames.size() - 1) playing = false;
            refresh();
        }
    }

    @Override protected void actionPerformed(GuiButton button) { move(button.id); }

    private int perPage() { return Math.max(1, (height - 118) / 22) * 2; }

    private void changePage(int delta) {
        roundPage = Math.floorMod(roundPage + delta, Math.ceilDiv(match.handCount(), perPage()));
    }

    /** Opens the win selected in the settlement. */
    private void openCalculator() {
        if (wins == null || wins.isEmpty()) return;
        int winner = results.selectedWinner();
        var input = wins.get(winner < wins.size() ? winner : 0);
        if (mc.currentScreen instanceof TableScreen table) table.openCalculator(new CalculatorScreen(table, input));
        else mc.displayGuiScreen(new CalculatorScreen(this, input));
    }

    private List<String> faceChoices() {
        var list = new java.util.ArrayList<>(ClientPresets.choices(top.skyeyefast.mchjong.config.PresetArchives.Kind.FACE));
        list.remove(VoicePresets.DEFAULT);
        return list;
    }

    @Override void scroll(int delta) {
        if (faceMenuOpen && delta != 0) {
            int max = Math.max(0, faceChoices().size() - 6);
            faceMenuScroll = Math.clamp(faceMenuScroll - Integer.signum(delta), 0, max);
            return;
        }
        if (resultShown()) {
            results.scroll(delta);
            return;
        }
        if (panel == Panel.ROUNDS && delta != 0) changePage(-Integer.signum(delta));
    }

    private static String wind(int index, boolean abbreviated) {
        return I18n.format("wind.mchjong." + CalculatorDraft.WINDS.get(Math.clamp(index, 0, 3)) + (abbreviated ? ".short" : ""));
    }

    private String roundName(int index) {
        return switch (match.variant().key()) {
            case "riichi" -> {
                var h = match.payload(RiichiReplay.class).hands().get(index);
                int count = match.participants().size();
                yield I18n.format("ui.mchjong.round", wind(h.round() / count, false), h.round() % count + 1, h.honba());
            }
            case "mcr" -> I18n.format("mcr.mchjong.indicator_round", wind(index / 4, true), index + 1);
            case "hong_kong" -> I18n.format("hong_kong.mchjong.round", wind(index / 4, false), index % 4 + 1);
            case "zung_jung" -> I18n.format("zung_jung.mchjong.indicator_round", index + 1);
            case "taiwan" -> {
                var h = match.payload(TaiwanReplay.class).hands().get(index).recording();
                yield I18n.format("taiwan.mchjong.round", wind(h.roundWind() - Tile.EAST, true), h.opening().dealer() + 1,
                    h.continuation());
            }
            case "sichuan" -> I18n.format("sichuan.mchjong.indicator_round", index + 1, match.payload(SichuanReplay.class).rules().matchHands());
            default -> Integer.toString(index + 1);
        };
    }

    private boolean rounds(int mx, int my, boolean click) {
        int span = Math.min(width - 24, 468), left = (width - span) / 2;
        int pages = Math.ceilDiv(match.handCount(), perPage());
        if (!click) MahjongUi.centered(I18n.format("replay.mchjong.rounds") + "   " + (roundPage + 1) + " / " + pages,
            width / 2, 55, span - 66, MahjongUi.GOLD);
        if (pages > 1) for (int direction : new int[] {-1, 1}) {
            int x = direction < 0 ? left : left + span - 29;
            boolean hover = mx >= x && mx < x + 29 && my >= 50 && my < 69;
            if (click && hover) { changePage(direction); return true; }
            if (!click) MahjongUi.iconButton(x, 50, 29, 19, direction < 0 ? MahjongUi.Icon.LEFT : MahjongUi.Icon.RIGHT,
                MahjongUi.Style.TILE, hover);
        }
        int offset = roundPage * perPage();
        for (int i = 0; i < Math.min(perPage(), match.handCount() - offset); i++) {
            int x = left + i % 2 * (span / 2 + 2), y = 72 + i / 2 * 22, w = span / 2 - 2;
            boolean hover = mx >= x && mx < x + w && my >= y && my < y + 19;
            int index = i + offset;
            if (click && hover) {
                if (index != hand) load(index);
                panel = Panel.TABLE;
                refresh();
                return true;
            }
            if (!click) MahjongUi.button(x, y, w, 19, (index + 1) + "   " + roundName(index),
                index == hand ? MahjongUi.Style.SELECTED : MahjongUi.Style.TILE, hover);
        }
        return false;
    }

    @Override protected void keyTyped(char character, int code) throws IOException {
        if (faceMenuOpen) {
            if (code == Keyboard.KEY_ESCAPE) faceMenuOpen = false;
            return;
        }
        if (panel == Panel.ROUNDS && (code == Keyboard.KEY_LEFT || code == Keyboard.KEY_RIGHT)) {
            changePage(code == Keyboard.KEY_LEFT ? -1 : 1);
            return;
        }
        boolean shift = Keyboard.isKeyDown(Keyboard.KEY_LSHIFT) || Keyboard.isKeyDown(Keyboard.KEY_RSHIFT);
        switch (code) {
            case Keyboard.KEY_LBRACKET, Keyboard.KEY_PRIOR -> move(0);
            case Keyboard.KEY_LEFT -> move(shift ? 14 : 1);
            case Keyboard.KEY_SPACE -> move(2);
            case Keyboard.KEY_RIGHT -> move(shift ? 15 : 3);
            case Keyboard.KEY_RBRACKET, Keyboard.KEY_NEXT -> move(4);
            case Keyboard.KEY_V -> move(11);
            case Keyboard.KEY_COMMA -> move(14);
            case Keyboard.KEY_PERIOD -> move(15);
            case Keyboard.KEY_W -> move(17);
            case Keyboard.KEY_R -> move(18);
            case Keyboard.KEY_H -> move(19);
            case Keyboard.KEY_HOME -> move(7);
            case Keyboard.KEY_END -> move(8);
            case Keyboard.KEY_ESCAPE -> move(panel == Panel.WALL ? 17 : panel == Panel.ROUNDS ? 18 : 5);
            default -> super.keyTyped(character, code);
        }
    }

    @Override protected void mouseClicked(int x, int y, int button) throws IOException {
        if (faceMenuOpen) {
            var choices = faceChoices();
            int mx = artwork.x, my = artwork.y + artwork.height + 2, mw = Math.max(120, artwork.width);
            int visible = Math.min(6, choices.size());
            if (button == 0 && x >= mx && x < mx + mw && y >= my && y < my + visible * 18) {
                int idx = faceMenuScroll + (y - my) / 18;
                if (idx >= 0 && idx < choices.size()) {
                    MahjongUi.playClick();
                    faces = ClientPresets.face(choices.get(idx), faces());
                    faceMenuOpen = false;
                    refresh();
                    return;
                }
            }
            faceMenuOpen = false;
            return;
        }
        if (resultShown()) {
            if (button == 0) {
                for (var hit : resultHits) if (hit.contains(x, y)) {
                    MahjongUi.playClick();
                    hit.click().run();
                    return;
                }
                if (results.click(x, y)) return;
            }
            super.mouseClicked(x, y, button);
            return;
        }
        if (panel != Panel.TABLE) {
            if (button == 0 && panel == Panel.ROUNDS && rounds(x, y, true)) { MahjongUi.playClick(); return; }
            super.mouseClicked(x, y, button);
            return;
        }
        int row = (height - 95) / match.participants().size();
        int seat = immersive ? ReplayBoard.seatAt(x, y, width, match.participants().size())
            : x >= 10 && x < 86 && y >= 50 && y < 50 + row * match.participants().size()
                ? (viewer + 1 + (y - 50) / row) % match.participants().size() : -1;
        if (button == 0 && seat >= 0) {
            MahjongUi.playClick();
            view(seat);
            refresh();
            return;
        }
        if (button == 0 && y >= height - 44 && y < height - 30 && x >= 12 && x <= width - 12) {
            MahjongUi.playClick();
            seeking = true;
            seek(x);
        } else super.mouseClicked(x, y, button);
    }

    private void seek(int x) {
        // Playback can be started by key while the timeline is dragged.
        playing = false;
        ticks = 0;
        step = Math.round((Math.clamp(x, 12, width - 12) - 12f) * (frames.size() - 1) / (width - 24));
        refresh();
    }

    @Override protected void mouseClickMove(int x, int y, int button, long elapsed) {
        if (seeking && button == 0) seek(x);
    }

    @Override protected void mouseReleased(int x, int y, int button) {
        if (button == 0) seeking = false;
        super.mouseReleased(x, y, button);
    }

    @Override public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        if (resultShown()) {
            drawSettlement(mouseX, mouseY, partialTicks);
            return;
        }
        MahjongUi.panel(0, 0, width, height);
        int labelWidth = (calculate.visible ? calculate.x : nativeExport.x) - 16;
        String progress = I18n.format("replay.mchjong.step", step + 1, frames.size());
        String round = roundName(hand);
        String title = round + "   " + progress;
        if (fontRenderer.getStringWidth(title) > labelWidth) title = round + "   " + (step + 1) + "/" + frames.size();
        MahjongUi.centered(title, 12 + labelWidth / 2, 7, labelWidth, MahjongUi.GOLD);
        var cue = frames.get(step).cue();
        String action = I18n.format(cue.key(), hand + 1);
        String caption = cue.seat() >= 0 && cue.seat() < match.participants().size()
            ? I18n.format("replay.mchjong.player_action", name(cue.seat()), action) : action;
        MahjongUi.centered(exporting ? "..." : caption, 12 + labelWidth / 2, 17, labelWidth, MahjongUi.IVORY);
        if (panel == Panel.WALL) ReplayBoard.wall(wall, frames.get(step), match.variant(), width, height, this::name,
            holeWall, tiles());
        else if (panel == Panel.ROUNDS) rounds(mouseX, mouseY, false);
        else if (immersive) {
            var preset = faces();
            if (board == null || boardStep != step || !board.matches(viewer, preset)) {
                board = new ReplayBoard(frames.get(step).board(match, hand, viewer), preset, holeWall, glassTile);
                boardStep = step;
            }
            var f = frames.get(step);
            board.draw(width, height, mouseX, mouseY, match.participants(), this::name, seat -> label(f, seat), round,
                f.riichi() == null ? List.of() : f.riichi().dora(), "riichi".equals(match.variant().key()));
        } else overview(mouseX, mouseY);
        int cursor = 12 + (width - 24) * step / Math.max(1, frames.size() - 1);
        drawRect(12, height - 39, width - 12, height - 36, MahjongUi.INPUT);
        drawRect(12, height - 39, cursor, height - 36, MahjongUi.BRASS);
        MahjongUi.button(cursor - 3, height - 42, 7, 10, "", MahjongUi.Style.TILE,
            seeking || panel == Panel.TABLE && Math.abs(mouseX - cursor) <= 4 && Math.abs(mouseY - height + 37) <= 6);
        super.drawScreen(mouseX, mouseY, partialTicks);
        if (faceMenuOpen) drawFaceDropdown(mouseX, mouseY);
        if (mouseX >= 12 && mouseX < 12 + labelWidth && mouseY >= 6 && mouseY < 27)
            drawHoveringText(List.of(I18n.format("variant.mchjong." + match.variant().key())
                + "   " + (hand + 1) + " / " + match.handCount(), progress, caption), mouseX, mouseY);
        if (panel == Panel.WALL && !holeWall && mouseY >= 50 && mouseY < 66)
            drawHoveringText(fontRenderer.listFormattedStringToWidth(I18n.format("replay.mchjong.wall_help"), Math.min(240, width - 24)), mouseX, mouseY);
        tooltips(mouseX, mouseY);
    }

    private void drawFaceDropdown(int mouseX, int mouseY) {
        var choices = faceChoices();
        int mx = artwork.x, my = artwork.y + artwork.height + 2, mw = Math.max(120, artwork.width);
        int visible = Math.min(6, choices.size());
        int mh = visible * 18;
        MahjongUi.panel(mx - 2, my - 2, mw + 4, mh + 4);
        String current = faces().id();
        for (int i = 0; i < visible; i++) {
            int idx = faceMenuScroll + i;
            if (idx >= choices.size()) break;
            String id = choices.get(idx);
            int ry = my + i * 18;
            boolean hover = mouseX >= mx && mouseX < mx + mw && mouseY >= ry && mouseY < ry + 18;
            boolean selected = id.equals(current);
            MahjongUi.button(mx, ry, mw, 17, ClientPresets.label(top.skyeyefast.mchjong.config.PresetArchives.Kind.FACE, id),
                selected ? MahjongUi.Style.SELECTED : MahjongUi.Style.TILE, hover);
        }
    }

    private boolean resultShown() {
        return resultExpanded && step == frames.size() - 1 && panel == Panel.TABLE;
    }

    private TileGui tiles() { return new TileGui(TableAppearance.EMPTY, faces(), glassTile); }

    /** The same frame as at the table, with the next hand as its primary action. Nothing in it moves. */
    private void drawSettlement(int mouseX, int mouseY, float partialTicks) {
        drawRect(0, 0, width, height, MahjongUi.INPUT);
        ResultFrame.paint(resultPage, width, height);
        resultHits.clear();
        boolean hasNext = hand + 1 < match.handCount();
        var pages = ResultFrame.pages(resultState, match.complete() && !hasNext);
        var frame = ResultFrame.of(fontRenderer, width, height, back.x, pages);
        String[] cut = {null};
        ResultFrame.Buttons buttons = (x, y, w, h, text, style, click) -> {
            var hit = new Hit(x, style == MahjongUi.Style.SELECTED ? y - 2 : y, w, h, click);
            resultHits.add(hit);
            MahjongUi.button(x, y, w, h, text, style, hit.contains(mouseX, mouseY));
            if (hit.contains(mouseX, mouseY) && fontRenderer.getStringWidth(text) > w - 6) cut[0] = text;
        };
        frame.tabs(fontRenderer, pages, resultPage, buttons, page -> resultPage = page);
        results.draw(resultState, resultPage, 0, null, tiles(), frame.body());
        var footer = frame.buttons(wins.isEmpty() ? 0 : ResultFrame.calculatorWidth(fontRenderer), 0);
        buttons.button(footer.table(), I18n.format("ui.mchjong.view_table"), MahjongUi.Style.TILE, () -> move(19));
        if (footer.calculator() != null) {
            String caption = I18n.format("calculator.mchjong.open");
            if (fontRenderer.getStringWidth(caption) + 8 > footer.calculator().width()) caption = I18n.format("calculator.mchjong.open.short");
            buttons.button(footer.calculator(), caption, MahjongUi.Style.TILE, this::openCalculator);
        }
        buttons.button(footer.primary(), I18n.format(hasNext ? "replay.mchjong.next_hand" : "gui.back"),
            MahjongUi.Style.PRIMARY, () -> move(hasNext ? 4 : 5));
        super.drawScreen(mouseX, mouseY, partialTicks);
        String tip = cut[0] != null ? cut[0] : results.tooltip(mouseX, mouseY);
        var table = footer.table();
        if (mouseX >= table.left() && mouseX < table.right() && mouseY >= table.top() && mouseY < table.bottom())
            tip = I18n.format("ui.mchjong.view_table") + " (H)";
        if (tip != null) drawHoveringText(fontRenderer.listFormattedStringToWidth(tip, width / 2), mouseX, mouseY);
    }

    private void help(String title, String description, RuleHelp.Topic topic) {
        Runnable close = () -> show(this);
        show(new TableHelpPage(title, description, topic, close, target -> show(new ManualPage(close, target))));
    }

    /** The wind of a seat, or its void suit in Sichuan mahjong, which has no winds. */
    private String label(ReplayFrame frame, int seat) {
        var settings = TableSettings.get();
        if (match.variant() == MahjongVariant.SICHUAN) return settings.show(TableSettings.Information.STATUS)
            ? TableHud.sichuanBadge(frame.won().contains(seat), frame.players().get(seat).voidSuit()).text() : "";
        int count = frame.players().size();
        return settings.show(TableSettings.Information.WINDS) ? TableHud.shortWind(Math.floorMod(seat - frame.dealer(), count)) : "";
    }

    private void overview(int mouseX, int mouseY) {
        var frame = frames.get(step);
        var players = frame.players(match.variant(), viewer);
        int row = (height - 95) / players.size();
        int size = Math.min(22, (row - 7) / 3);
        for (int position = 0; position < players.size(); position++) {
            int i = (viewer + 1 + position) % players.size(), y = 50 + position * row;
            var seat = players.get(i);
            var participant = match.participants().get(i);
            boolean hover = mouseX >= 10 && mouseX < 86 && mouseY >= y && mouseY < y + row - 2;
            MahjongUi.groove(10, y, width - 20, row - 2, i == viewer, hover);
            PlayerPortrait.draw(participant.id(), participant.bot(), participant.name(), 14, y + 4, 12, 1);
            fontRenderer.drawStringWithShadow(fontRenderer.trimStringToWidth(name(i), 56), 29, y + 6, MahjongUi.IVORY);
            fontRenderer.drawStringWithShadow(fontRenderer.trimStringToWidth((label(frame, i) + " " + seat.points()).trim(), 70), 15, y + 18, MahjongUi.GOLD);
            int space = width - 105;
            SeatTiles.draw(seat, i, viewer, players.size(), match.variant().key(), 90, y + 2, space, size, true);
            SeatTiles.river(seat, 90, y + 3 + size * 3 / 2, space, size, match.variant());
        }
    }

    private void tooltips(int mouseX, int mouseY) {
        if (exportStatus != null && Minecraft.getSystemTime() < exportStatusUntil) {
            int width = Math.min(this.width - 22, fontRenderer.getStringWidth(exportStatus) + 16);
            MahjongUi.plaque((this.width - width) / 2, height - 64, width, 18, false);
            MahjongUi.centered(exportStatus, this.width / 2, height - 59, width - 10, MahjongUi.IVORY);
        }
        if (panel == Panel.TABLE) {
            int row = (height - 95) / match.participants().size();
            int seat = immersive ? ReplayBoard.seatAt(mouseX, mouseY, width, match.participants().size())
                : mouseX >= 10 && mouseX < 86 && mouseY >= 50 && mouseY < 50 + row * match.participants().size()
                    ? (viewer + 1 + (mouseY - 50) / row) % match.participants().size() : -1;
            if (seat >= 0) {
                String label = seat == viewer ? name(seat)
                    : I18n.format("replay.mchjong.view", name(seat)) + " (V)";
                if (holeWall) label += "\n" + I18n.format(TableHud.washizuRoleKey(seat));
                drawHoveringText(fontRenderer.listFormattedStringToWidth(label, width / 2), mouseX, mouseY);
                return;
            }
        }
        for (var button : buttonList) {
            if (!button.visible || !button.isMouseOver()) continue;
            String hint = switch (button.id) {
                case 0 -> I18n.format("replay.mchjong.previous_hand") + " ([)";
                case 1 -> I18n.format("replay.mchjong.previous_step") + " (←)";
                case 2 -> button.displayString + " (Space)";
                case 3 -> I18n.format("replay.mchjong.next_step") + " (→)";
                case 4 -> I18n.format("replay.mchjong.next_hand") + " (])";
                case 7 -> I18n.format("replay.mchjong.first_step") + " (Home)";
                case 8 -> I18n.format("replay.mchjong.last_step") + " (End)";
                case 11 -> button.displayString + " (V)";
                case 12 -> I18n.format("replay.mchjong.face_preset");
                case 14 -> I18n.format("replay.mchjong.previous_decision") + " (Shift+← / ,)";
                case 15 -> I18n.format("replay.mchjong.next_decision") + " (Shift+→ / .)";
                case 17 -> button.displayString + " (W)";
                case 18 -> button.displayString + " (R)";
                case 19 -> button.displayString + " (H)";
                default -> (button.id >= 9 || button.id == 6)
                    && fontRenderer.getStringWidth(button.displayString) + 6 > button.width
                    ? button.displayString : null;
            };
            if (hint != null) drawHoveringText(hint, mouseX, mouseY);
        }
    }
}
