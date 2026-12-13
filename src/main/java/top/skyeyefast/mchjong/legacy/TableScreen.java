package top.skyeyefast.mchjong.legacy;

import static top.skyeyefast.mchjong.legacy.MahjongUi.*;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.resources.I18n;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;
import top.skyeyefast.mchjong.engine.CalculatorInput;
import top.skyeyefast.mchjong.engine.HandCalculators;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.VariantDefinitions;
import top.skyeyefast.mchjong.engine.Tile;

import static top.skyeyefast.mchjong.legacy.TableNetwork.Kind.*;

public final class TableScreen extends GuiContainer {
    private final List<Target> targets = new ArrayList<>();
    private TableView view;
    private CalculatorScreen calculator;
    private ReplayPage archive;
    private final FreePlayPanel freePlay = new FreePlayPanel(this);
    private final TableResults results = new TableResults(this);
    private int actionPage;
    private int selectedTile = Tile.ABSENT;
    private RoomLobby lobby;
    private int mouseX;
    private int mouseY;
    final TableRenderer renderer;
    private boolean viewSettings;
    private int draggingSlider;

    TableScreen(TableContainer container) {
        super(container);
        renderer = new TableRenderer(this, container.table().getPos());
    }

    static void receiveProfile(int window, top.skyeyefast.mchjong.engine.stats.ProfileView profile) {
        Minecraft client = Minecraft.getMinecraft();
        client.addScheduledTask(() -> {
            if (client.currentScreen instanceof TableScreen screen && screen.inventorySlots.windowId == window
                    && screen.lobby != null && screen.archive == null) screen.lobby.profile(profile);
        });
    }

    static void receive(int window, TableView update) {
        Minecraft client = Minecraft.getMinecraft();
        client.addScheduledTask(() -> {
            if (client.currentScreen instanceof TableScreen screen && screen.inventorySlots.windowId == window) {
                if (screen.view == null || screen.view.game() == null || update.game() == null
                        || screen.view.game().decision() != update.game().decision()
                        || !screen.view.incarnation().equals(update.incarnation())) {
                    screen.actionPage = 0;
                    screen.selectedTile = Tile.ABSENT;
                }
                if (screen.calculator != null && !screen.canKeepCalculator(update)) screen.closeCalculator();
                if (!update.settlement() || screen.view == null || screen.view.riichi() == null || update.riichi() == null
                        || !screen.view.incarnation().equals(update.incarnation())
                        || screen.view.riichi().handNumber() != update.riichi().handNumber()) screen.results.reset();
                if (update.lobby() == null) {
                    screen.lobby = null;
                    if (screen.archive != null) screen.archive(null);
                }
                else {
                    if (screen.lobby == null) screen.lobby = new RoomLobby(screen);
                    screen.lobby.receive(update);
                }
                screen.view = update;
                screen.refreshBoard();
                screen.targets.clear();
            }
        });
    }

    @Override public void initGui() {
        xSize = width;
        ySize = height;
        super.initGui();
        if (lobby != null) lobby.dismiss();
        if (archive != null) archive.setWorldAndResolution(mc, width, height);
        if (calculator != null) calculator.setWorldAndResolution(mc, width, height);
    }

    private boolean canKeepCalculator(TableView next) {
        if (!next.incarnation().equals(view.incarnation())) return false;
        if (archive != null) return next.lobby() != null;
        if (view.freePlay() != null) return next.freeCalculator() && (!view.freePlay().opened() || next.freePlay().opened());
        return next.game() != null && !next.game().calculations().isEmpty() && next.settlement() == view.settlement()
            && next.game().handNumber() == view.game().handNumber();
    }

    CalculatorInput currentHand() {
        return view.freePlay() == null ? view.game().calculations().getFirst().input() : FreePlayCalculator.load(view.freePlay());
    }

    CalculatorDraft blankHand() {
        var table = view.freePlay();
        var profile = VariantDefinitions.freePlayProfile(table.profileId()).orElseThrow();
        return new CalculatorDraft(HandCalculators.get(profile.variant()).orElseThrow(),
            FreePlayCalculator.rules(profile, table.tileSet()));
    }

    // Keep the server container open while editing a local copy of the hand.
    void openCalculator() {
        selectedTile = Tile.ABSENT;
        calculator = new CalculatorScreen(this, view.settlement()
            ? view.game().calculations().stream().map(LiveHand::input).toList() : List.of());
        calculator.setWorldAndResolution(mc, width, height);
        targets.clear();
    }

    void closeCalculator() { calculator = null; }

    boolean acceptsReplay(int window) {
        return inventorySlots.windowId == window && lobby != null && calculator == null;
    }

    ReplayPage archive() { return archive; }

    void archive(ReplayPage page) {
        if (archive != null) archive.onGuiClosed();
        archive = page;
        targets.clear();
        if (archive != null) archive.setWorldAndResolution(mc, width, height);
    }

    void openReplayCalculator(List<CalculatorInput> wins) {
        calculator = new CalculatorScreen(this, wins);
        calculator.setWorldAndResolution(mc, width, height);
    }

    @Override public void updateScreen() {
        super.updateScreen();
        if (renderer.live()) renderer.controller.sync();
        if (archive != null && calculator == null) archive.updateScreen();
    }

    @Override public void onGuiClosed() {
        if (viewSettings) closeViewSettings();
        renderer.controller.restore();
        if (archive != null) archive.onGuiClosed();
        super.onGuiClosed();
    }

    @Override public boolean doesGuiPauseGame() { return false; }

    @Override public void drawScreen(int x, int y, float partialTicks) {
        if (!renderer.live() || calculator != null) drawDefaultBackground();
        if (calculator != null) calculator.drawScreen(x, y, partialTicks);
        else if (archive != null) archive.drawScreen(x, y, partialTicks);
        else super.drawScreen(x, y, partialTicks);
    }

    @Override
    protected void drawGuiContainerBackgroundLayer(float partialTicks, int x, int y) {
        mouseX = x;
        mouseY = y;
        targets.clear();
        if (lobby != null) {
            lobby.draw(x, y);
            return;
        }
        if (renderer.live()) {
            renderer.draw(x, y, view.freePlay() == null ? id -> selectedTile == id : freePlay::selected);
            if (viewSettings) {
                viewOptions();
                return;
            }
            renderer.hud(toolbar());
        } else panel(0, 0, width, height);
        if (view == null) return;
        String variant = I18n.format("variant.mchjong." + view.variant());
        if (view.game() != null && !view.game().calculations().isEmpty())
            button(12, renderer.live() ? (renderer.controller.immersive() ? height - 21 : 83) : 9,
                100, I18n.format("calculator.mchjong.open"), Style.PRIMARY, this::openCalculator);
        else if (!renderer.live()) fontRenderer.drawStringWithShadow(variant, 13, 13, GOLD);
        if (view.freePlay() != null) {
            freePlay.draw(view);
            if (view.vote() != 0) actions(null, height - 32);
        } else game(view.game());
    }

    private void exitButton() {
        button(width - 86, 9, 74, I18n.format("ui.mchjong.exit"), Style.DANGER,
            () -> choose(EXIT, view.roomDecision(), 0));
    }

    private void game(TableView.Game game) {
        if (view.settlement()) {
            if (!view.finished() && view.vote() == 0) exitButton();
            results.draw(view, game);
            actions(game, height - 31);
            return;
        }
        var hand = game.seats().get(view.viewer()).hand();
        int actionY = renderer.controller.immersive() ? renderer.top() + (int) (570 * renderer.scale()) - 20 : height - 29;
        if (game.seconds() >= 0) centered(game.seconds() + "s", width - 52, actionY - 16, 64, GOLD);
        if (renderer.controller.immersive() && game.handling() != null && game.handling().diceOne() > 0 && hand.size() < 13
                && game.indicators().isEmpty() && game.focus() < 0) {
            var dice = game.handling();
            int x = 13;
            for (int value : new int[] { dice.diceOne(), dice.diceTwo(), dice.diceThree() }) {
                if (value == 0) continue;
                die(value, x, actionY + 2);
                x += 16;
            }
        }
        actions(game, actionY);
    }

    static void die(int value, int x, int y) {
        GlStateManager.color(1, 1, 1, 1);
        Minecraft.getMinecraft().getTextureManager().bindTexture(new ResourceLocation("mchjong:textures/item/dice_" + value + ".png"));
        drawModalRectWithCustomSizedTexture(x, y, 0, 0, 14, 14, 14, 14);
    }

    private void actions(TableView.Game game, int y) {
        if (view.vote() != 0) {
            label("legacy.mchjong.vote", 14, y + 5, GOLD);
            button(width - 167, y, 75, I18n.format("ui.mchjong.exit_agree"), Style.PRIMARY, () -> choose(AGREE, view.vote(), 0));
            button(width - 88, y, 75, I18n.format("ui.mchjong.invite_decline"), Style.TILE, () -> choose(DECLINE, view.vote(), 0));
            return;
        }
        for (var control : view.controls()) {
            if (control.name().equals("return_to_lobby")) {
                button(width / 2 - 65, y, 130, I18n.format("action.mchjong.return_to_lobby"), Style.PRIMARY,
                    () -> choose(ROOM, view.roomDecision(), control.index()));
                return;
            }
        }
        if (view.settlement()) {
            if (view.standings() && !view.variant().equals("riichi")) return;
            button(width / 2 - 50, y, 100, I18n.format("action.mchjong.next"), Style.PRIMARY, () -> choose(NEXT, game.decision(), 0));
            return;
        }
        var choices = new ArrayList<Integer>();
        for (int i = 0; i < game.actions().size(); i++) {
            if (!game.actions().get(i).name().equals("discard")) choices.add(i);
        }
        int perPage = Math.max(1, (width - 106) / 103);
        int pages = Math.ceilDiv(choices.size(), perPage);
        if (actionPage >= pages) actionPage = 0;
        int x = 68;
        for (int i = actionPage * perPage; i < Math.min(choices.size(), (actionPage + 1) * perPage); i++) {
            int index = choices.get(i);
            var action = game.actions().get(index);
            String title = action.suit() >= 0 ? I18n.format("sichuan.mchjong.suit." + action.suit())
                : I18n.format("action.mchjong." + action.name());
            int icons = Math.min(4, action.tiles().size()) * 10;
            button(x, y, 100, "", Style.TILE, () -> choose(PLAY, game.decision(), index));
            centered(title, x + (100 - icons) / 2, y + 4, 94 - icons, INK);
            line(action.tiles(), x + 98 - icons, y + 1, icons, 10, gameVariant());
            x += 103;
        }
        if (pages > 1) arrow(width - 39, y, 27, Icon.RIGHT, () -> actionPage = (actionPage + 1) % pages);
    }

    private MahjongVariant gameVariant() {
        return MahjongVariant.valueOf(view.variant().toUpperCase(java.util.Locale.ROOT));
    }

    String name(int seat) {
        var member = view.members().get(seat);
        return member.bot() ? I18n.format("legacy.mchjong.bot", seat + 1) : member.name();
    }

    private static int discard(TableView.Game game, int id) {
        for (int index = 0; index < game.actions().size(); index++) {
            var action = game.actions().get(index);
            if (action.name().equals("discard") && action.tiles().contains(id)) return index;
        }
        return -1;
    }

    static void line(List<Integer> tiles, int x, int y, int space, int size, MahjongVariant variant) {
        if (tiles.isEmpty()) return;
        int step = Math.min(size, space / tiles.size());
        for (int tile : tiles) {
            tile(tile, x, y, step, variant);
            x += step;
        }
    }

    static void tile(int id, int x, int y, int w, MahjongVariant variant) {
        if (w < 3) return;
        int h = w * 3 / 2;
        drawRect(x, y + 1, x + w - 1, y + h, 0xffa48e67);
        if (id < 0) {
            tileBack(x, y, w - 1, h - 2);
            return;
        }
        TileFaces.of(variant).draw(id, x, y, w - 1, h - 2);
    }

    private void label(String key, int x, int y, int color) {
        fontRenderer.drawStringWithShadow(I18n.format(key), x, y, color);
    }

    void button(int x, int y, int w, String text, Style style, Runnable click) {
        boolean hover = target(x, style == Style.SELECTED ? y - 2 : y, w, 19, click);
        MahjongUi.button(x, y, w, 19, text, style, hover);
    }

    void arrow(int x, int y, int w, Icon icon, Runnable click) {
        iconButton(x, y, w, 19, icon, Style.TILE, target(x, y, w, 19, click));
    }

    boolean target(int x, int y, int w, int h, Runnable click) {
        Target target = new Target(x, y, w, h, click);
        targets.add(target);
        return target.contains(mouseX, mouseY);
    }

    void clearTargets() { targets.clear(); }

    void refreshBoard() {
        if (viewSettings && (view.lobby() != null || view.settlement() || view.vote() != 0)) closeViewSettings();
        renderer.update(view, view.freePlay() == null ? List.of()
            : freePlay.ordered(view.freePlay().seats().get(view.viewer())));
    }

    private void toggleView() {
        renderer.controller.toggle();
        targets.clear();
    }

    private int toolbar() {
        boolean immersive = renderer.controller.immersive();
        int y = immersive ? renderer.top() + 4 : 8;
        int right = width - (immersive ? renderer.margin() + 4 : 8);
        boolean canExit = view.vote() == 0 && !view.finished();
        // Reserve the framed status area before fitting translated toolbar labels.
        int available = right - (immersive ? renderer.margin() + 112 : 120);
        int maxWidth = Math.max(30, (available - (canExit ? 8 : 4)) / (canExit ? 3 : 2));
        if (canExit) {
            String end = I18n.format("ui.mchjong.exit");
            int span = Math.min(maxWidth, fontRenderer.getStringWidth(end) + 14);
            button(right - span, y, span, end, Style.DANGER, () -> choose(EXIT, view.roomDecision(), 0));
            right -= span + 4;
        }
        String settings = I18n.format("settings.mchjong.scopes");
        int settingsWidth = Math.min(maxWidth, fontRenderer.getStringWidth(settings) + 14);
        button(right - settingsWidth, y, settingsWidth, settings, Style.TILE, () -> {
            viewSettings = true;
            renderer.controller.release();
            clearTargets();
        });
        right -= settingsWidth + 4;
        String mode = I18n.format(immersive ? "ui.mchjong.view_seated" : "ui.mchjong.view_immersive");
        int span = Math.min(maxWidth, fontRenderer.getStringWidth(mode) + 14);
        button(right - span, y, span, mode, Style.TILE, this::toggleView);
        return right - span;
    }

    private void closeViewSettings() {
        viewSettings = false;
        draggingSlider = 0;
        renderer.controller.settings.save();
        clearTargets();
    }

    private void viewOptions() {
        var controller = renderer.controller;
        var settings = controller.settings;
        int x = width / 2 - 116, y = height / 2 - 85;
        drawRect(0, 0, width, height, 0xa0060c0a);
        panel(x - 10, y, 252, 170);
        centered(I18n.format("settings.mchjong.tab.2"), width / 2, y + 10, 220, GOLD);
        for (int i = 1; i <= 2; i++) {
            int index = i, top = y + 24 + 22 * (i - 1);
            double value = i == 1 ? settings.cameraDistance : settings.cameraHeight;
            double progress = i == 1 ? (value - 1.6) / 1.2 : (value - 1.35) / 1.15;
            String key = i == 1 ? "settings.mchjong.camera_distance" : "settings.mchjong.camera_height";
            boolean hover = target(x, top, 232, 21, () -> { draggingSlider = index; slide(mouseX); });
            slider(x, top, 232, 21, progress, I18n.format(key, String.format(java.util.Locale.ROOT, "%.2f", value)),
                hover, draggingSlider == index);
        }
        button(x, y + 68, 232, I18n.format("settings.mchjong.reset_view"), Style.TILE, controller::reset);
        boolean hover = target(x, y + 90, 232, 19, () -> { settings.showRiver = !settings.showRiver; renderer.invalidate(); });
        groove(x, y + 90, 232, 19, false, hover);
        centered(I18n.format("settings.mchjong.river"), x + 106, y + 95, 200, IVORY);
        checkbox(x + 214, y + 94, settings.showRiver, true);
        button(x, y + 112, 232, I18n.format("settings.mchjong.panel_text") + "  "
            + I18n.format("settings.mchjong.panel_text." + (settings.faceViewer ? "viewer" : "seats")),
            Style.TILE, () -> settings.faceViewer = !settings.faceViewer);
        button(x, y + 141, 113, I18n.format("settings.mchjong.reset_category"), Style.TILE, () -> {
            settings.cameraDistance = 2;
            settings.cameraHeight = 2.10;
            settings.showRiver = true;
            settings.faceViewer = false;
            controller.reset();
            renderer.invalidate();
        });
        button(x + 119, y + 141, 113, I18n.format("gui.done"), Style.PRIMARY, this::closeViewSettings);
    }

    private void slide(int x) {
        var controller = renderer.controller;
        var settings = controller.settings;
        double t = Math.clamp((x - width / 2 + 110) / 220.0, 0, 1);
        if (draggingSlider == 1) settings.cameraDistance = 1.6 + t * 1.2;
        else settings.cameraHeight = 1.35 + t * 1.15;
        controller.camera.configure(settings.cameraDistance, settings.cameraHeight);
        controller.sync();
    }

    void choose(TableNetwork.Kind kind, long token, int index) {
        TableNetwork.choose(inventorySlots.windowId, view.incarnation(), kind, token, index);
    }

    @Override protected void keyTyped(char character, int key) throws IOException {
        if (calculator != null) {
            calculator.keyTyped(character, key);
            return;
        }
        if (archive != null) {
            archive.type(character, key);
            return;
        }
        if (lobby != null && lobby.keyTyped(character, key)) return;
        if (viewSettings) {
            if (key == Keyboard.KEY_ESCAPE) closeViewSettings();
            return;
        }
        if (renderer.live() && key == Keyboard.KEY_V) {
            toggleView();
            return;
        }
        renderer.invalidate();
        if (view != null && view.vote() == 0 && !view.paused() && !view.settlement()) {
            if (view.freePlay() != null && freePlay.keyTyped(view.freePlay(), key)) return;
            if (view.game() != null && playKey(view.game(), key)) return;
        }
        super.keyTyped(character, key);
    }

    private boolean playKey(TableView.Game game, int key) {
        if (key == Keyboard.KEY_ESCAPE && selectedTile != Tile.ABSENT) {
            selectedTile = Tile.ABSENT;
            return true;
        }
        if (key == Keyboard.KEY_LEFT || key == Keyboard.KEY_RIGHT) {
            var legal = game.seats().get(view.viewer()).hand().stream().filter(id -> discard(game, id) >= 0).toList();
            if (legal.isEmpty()) return false;
            selectedTile = cycle(legal, selectedTile, key);
            return true;
        }
        int index = -1;
        if (key == Keyboard.KEY_X) {
            for (int i = 0; i < game.actions().size(); i++) {
                if (game.actions().get(i).name().equals("pass")) { index = i; break; }
            }
        } else if ((key == Keyboard.KEY_RETURN || key == Keyboard.KEY_NUMPADENTER) && selectedTile != Tile.ABSENT) {
            index = discard(game, selectedTile);
        }
        if (index < 0) return false;
        selectedTile = Tile.ABSENT;
        choose(PLAY, game.decision(), index);
        return true;
    }

    static int cycle(List<Integer> choices, int selected, int key) {
        int current = choices.indexOf(selected);
        if (key == Keyboard.KEY_RIGHT) return choices.get((current + 1) % choices.size());
        return choices.get(current <= 0 ? choices.size() - 1 : current - 1);
    }

    @Override public void handleMouseInput() throws IOException {
        super.handleMouseInput();
        int delta = Mouse.getEventDWheel();
        if (renderer.live() && !viewSettings && calculator == null && delta != 0) renderer.controller.scroll(Integer.signum(delta), isShiftKeyDown());
        if (lobby != null && archive == null && delta != 0) lobby.scroll(Mouse.getEventX() * width / mc.displayWidth,
            height - Mouse.getEventY() * height / mc.displayHeight - 1, -Integer.signum(delta));
    }

    @Override protected void mouseClicked(int x, int y, int button) throws IOException {
        if (calculator != null) {
            calculator.mouseClicked(x, y, button);
            return;
        }
        if (archive != null) {
            archive.click(x, y, button);
            return;
        }
        if (button == 1 && renderer.live() && !viewSettings) renderer.controller.press(x, y);
        if (button != 0) return;
        renderer.invalidate();
        if (lobby != null) lobby.focus(x, y);
        selectedTile = Tile.ABSENT;
        for (var target : targets) {
            if (target.contains(x, y)) {
                if (lobby != null) targets.clear();
                target.click().run();
                return;
            }
        }
        if (!renderer.live() || viewSettings || view.vote() != 0 || view.paused()) return;
        int id = renderer.pick(x, y);
        if (id < 0) return;
        if (view.freePlay() != null) freePlay.pick(id);
        else {
            var game = view.game();
            int index = discard(game, id);
            if (index >= 0) choose(PLAY, game.decision(), index);
        }
    }

    @Override protected void mouseClickMove(int x, int y, int button, long elapsed) {
        if (archive != null && calculator == null) {
            archive.drag(x, y, button, elapsed);
            return;
        }
        if (button == 0 && draggingSlider != 0) slide(x);
        if (button == 1 && calculator == null) renderer.controller.drag(x, y, isShiftKeyDown());
    }

    @Override protected void mouseReleased(int x, int y, int button) {
        if (archive != null && calculator == null) {
            archive.release(x, y, button);
            return;
        }
        if (button == 0) draggingSlider = 0;
        if (button == 1 && renderer.controller.releaseDrag()) {
            selectedTile = Tile.ABSENT;
            renderer.invalidate();
        }
        super.mouseReleased(x, y, button);
    }

    private record Target(int x, int y, int w, int h, Runnable click) {
        boolean contains(int mx, int my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    }
}
