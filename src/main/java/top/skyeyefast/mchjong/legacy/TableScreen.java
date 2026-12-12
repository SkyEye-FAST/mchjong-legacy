package top.skyeyefast.mchjong.legacy;

import static top.skyeyefast.mchjong.legacy.MahjongUi.*;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.block.model.ModelResourceLocation;
import net.minecraft.client.resources.I18n;
import net.minecraft.item.Item;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.client.event.ModelRegistryEvent;
import net.minecraftforge.client.model.ModelLoader;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.relauncher.Side;
import org.lwjgl.input.Keyboard;
import top.skyeyefast.mchjong.engine.BotDifficulty;
import top.skyeyefast.mchjong.engine.CalculatorInput;
import top.skyeyefast.mchjong.engine.HandCalculators;
import top.skyeyefast.mchjong.engine.MahjongVariant;
import top.skyeyefast.mchjong.engine.RiichiRules;
import top.skyeyefast.mchjong.engine.VariantDefinitions;
import top.skyeyefast.mchjong.engine.Tile;

import static top.skyeyefast.mchjong.legacy.TableNetwork.Kind.*;

@Mod.EventBusSubscriber(modid = MchjongLegacy.ID, value = Side.CLIENT)
public final class TableScreen extends GuiContainer {
    private final List<Target> targets = new ArrayList<>();
    private TableView view;
    private CalculatorScreen calculator;
    private final FreePlayPanel freePlay = new FreePlayPanel(this);
    private int actionPage;
    private int selectedTile = Tile.ABSENT;
    private boolean pickingProfile;
    private int mouseX;
    private int mouseY;

    @SubscribeEvent
    public static void registerModels(ModelRegistryEvent event) {
        for (var item : new Item[] { MchjongLegacy.BOX, MchjongLegacy.DICE, MchjongLegacy.CALCULATOR }) {
            ModelLoader.setCustomModelResourceLocation(item, 0, new ModelResourceLocation(item.getRegistryName(), "inventory"));
        }
        for (var block : new TableBlock[] { MchjongLegacy.AUTOMATIC, MchjongLegacy.MANUAL }) {
            ModelLoader.setCustomModelResourceLocation(Item.getItemFromBlock(block), 0,
                new ModelResourceLocation(block.getRegistryName(), "inventory"));
        }
    }

    TableScreen(TableContainer container) { super(container); }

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
                screen.view = update;
                screen.targets.clear();
            }
        });
    }

    @Override public void initGui() {
        xSize = width;
        ySize = height;
        super.initGui();
        if (calculator != null) calculator.setWorldAndResolution(mc, width, height);
    }

    private boolean canKeepCalculator(TableView next) {
        if (!next.incarnation().equals(view.incarnation())) return false;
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

    @Override public boolean doesGuiPauseGame() { return false; }

    @Override public void drawScreen(int x, int y, float partialTicks) {
        drawDefaultBackground();
        if (calculator != null) calculator.drawScreen(x, y, partialTicks);
        else super.drawScreen(x, y, partialTicks);
    }

    @Override
    protected void drawGuiContainerBackgroundLayer(float partialTicks, int x, int y) {
        mouseX = x;
        mouseY = y;
        targets.clear();
        panel(0, 0, width, height);
        if (view == null) return;
        String variant = I18n.format("variant.mchjong." + view.variant());
        if (view.game() != null && !view.game().calculations().isEmpty())
            button(12, 9, 100, I18n.format("calculator.mchjong.open"), Style.PRIMARY, this::openCalculator);
        else fontRenderer.drawStringWithShadow(variant, 13, 13, GOLD);
        if (view.freePlay() != null) {
            if (view.vote() == 0) exitButton();
            freePlay.draw(view);
            if (view.vote() != 0) actions(null, height - 32);
        } else if (view.game() == null) lobby();
        else game(view.game());
    }

    private void lobby() {
        int top = 30;
        boolean hasOptions = view.profile() != null || view.preset() >= 0;
        if (pickingProfile && hasOptions && view.gathering() && view.viewer() == view.host()) {
            profiles();
            return;
        }
        if (view.allowHints()) {
            String label = I18n.format("settings.mchjong.convenience_hints") + "  "
                + I18n.format(view.hints() ? "options.on" : "options.off");
            int size = fontRenderer.getStringWidth(label) + 14;
            if (view.viewer() == view.host())
                button(width - size - 12, 9, size, label, view.hints() ? Style.SELECTED : Style.DOWN,
                    () -> choose(HINTS, view.roomDecision(), view.hints() ? 0 : 1));
            else fontRenderer.drawStringWithShadow(label, width - size - 5, 13, IVORY);
        }
        var variants = MahjongVariant.values();
        int column = (width - 24) / 3;
        if (view.gathering() && view.viewer() == view.host()) {
            for (int i = 0; i < variants.size(); i++) {
                var variant = variants.get(i);
                int index = i;
                button(12 + i % 3 * column, top + i / 3 * 22, column - 3,
                    I18n.format("variant.mchjong." + variant.key()), variant.key().equals(view.variant()) ? Style.SELECTED : Style.DOWN,
                    () -> choose(VARIANT, view.roomDecision(), index));
            }
            if (hasOptions) {
                int left = 12 + column;
                int y = top + 44;
                int span = 2 * column - 3;
                String caption = selectedPreset();
                button(left, y, span, fontRenderer.getStringWidth(caption) <= span - 8 ? caption
                    : I18n.format(view.profile() == null ? "rules.mchjong.choose_preset" : "free_play.mchjong.profile"),
                    Style.TILE, () -> pickingProfile = true);
            }
            top += Math.ceilDiv(variants.size(), 3) * 22 + 4;
        } else if (hasOptions) {
            drawCenteredString(fontRenderer, selectedPreset(), width / 2, top, GOLD);
            top += 16;
        }
        int row = (height - top - 38) / view.members().size();
        for (int i = 0; i < view.members().size(); i++) {
            var member = view.members().get(i);
            int y = top + row * i;
            groove(12, y, width - 24, row - 3, i == view.viewer(), false);
            String name = member.name().isEmpty() ? I18n.format("room.mchjong.empty") : name(i);
            if (member.bot() && view.variant().equals("riichi")) name += "  " + I18n.format(member.difficulty());
            if (member.wind() >= 0) tile(Tile.id(Tile.EAST + member.wind(), 0, false), 17, y + row / 2 - 10, 12);
            else fontRenderer.drawStringWithShadow(Integer.toString(i + 1), 19, y + row / 2 - 5, IVORY);
            int right = seatControls(i, member, y + (row - 21) / 2);
            int nameEnd = i == view.host() ? width / 2 : right;
            if (member.ready() && !member.bot()) {
                int readyX = right - fontRenderer.getStringWidth(I18n.format("action.mchjong.ready"));
                label("action.mchjong.ready", readyX, y + row / 2 - 5, GOLD);
                nameEnd = Math.min(nameEnd, readyX - 4);
            }
            fontRenderer.drawStringWithShadow(fontRenderer.trimStringToWidth(name, nameEnd - 38), 33, y + row / 2 - 5, IVORY);
            if (i == view.host()) label("room.mchjong.host.short", width / 2, y + row / 2 - 5, GOLD);
        }
        if (view.invite()) {
            button(width - 153, height - 31, 140, I18n.format("legacy.mchjong.invite"), Style.TILE,
                () -> choose(INVITE, view.roomDecision(), 0));
        }
        for (var option : view.controls()) {
            if (!option.arguments().isEmpty() && !option.name().equals("draw_wind")) continue;
            if (option.name().equals("draw_wind")) {
                int slot = option.arguments().getFirst();
                label("action.mchjong.draw_wind", width / 2 - 103, height - 26, IVORY);
                int x = width / 2 - 20 + slot * 28;
                boolean hover = target(x, height - 34, 20, 25,
                    () -> choose(ROOM, view.roomDecision(), option.index()));
                tile(Tile.HIDDEN, x, height - (hover ? 36 : 33), 16);
                continue;
            }
            String key = option.name().equals("ready") && view.members().get(view.viewer()).ready()
                ? "unready" : option.name();
            button(view.invite() ? 13 : width / 2 - 72, height - 31, 144, I18n.format("action.mchjong." + key), Style.PRIMARY,
                () -> choose(ROOM, view.roomDecision(), option.index()));
        }
    }

    private String selectedPreset() {
        if (view.profile() == null) return presetName(ScoredPreset.ALL.get(view.preset()));
        return FreePlayPanel.profileName(VariantDefinitions.freePlayProfile(view.profile()).orElseThrow());
    }

    private static String presetName(ScoredPreset preset) {
        String name = I18n.format(preset.translationKey());
        return preset.rules() instanceof RiichiRules rules ? name + "   " + I18n.format(rules.redFives().translationKey()) : name;
    }

    private void profiles() {
        boolean free = view.profile() != null;
        var options = new ArrayList<PresetOption>();
        if (free) {
            for (var profile : VariantDefinitions.freePlayProfiles()) {
                options.add(new PresetOption(options.size(), FreePlayPanel.profileName(profile), profile.seats(),
                    profile.id().equals(view.profile())));
            }
        } else {
            for (int i = 0; i < ScoredPreset.ALL.size(); i++) {
                var preset = ScoredPreset.ALL.get(i);
                if (!preset.variant().key().equals(view.variant())) continue;
                int seats = preset.rules() instanceof RiichiRules rules ? rules.players() : 4;
                options.add(new PresetOption(i, presetName(preset), seats, i == view.preset()));
            }
        }
        int row = Math.min(23, (height - 62) / options.size());
        int w = Math.min(400, width - 24);
        boolean fourth = view.members().size() == 4 && !view.members().get(3).name().isEmpty();
        for (int i = 0; i < options.size(); i++) {
            var option = options.get(i);
            boolean disabled = fourth && option.seats() == 3;
            int x = (width - w) / 2, y = 28 + row * i;
            boolean hover = !disabled && target(x, y, w, row - 1, () -> {
                pickingProfile = false;
                if (!option.selected()) choose(free ? PROFILE : PRESET, view.roomDecision(), option.index());
            });
            groove(x, y, w, row - 1, option.selected(), hover);
            centered(option.name(), width / 2, y + (row - 9) / 2, w - 10,
                disabled ? 0xff959b97 : option.selected() ? GOLD : IVORY);
            if (disabled && mouseY >= y && mouseY < y + row)
                drawCenteredString(fontRenderer, I18n.format("rules.mchjong.count_occupied"), width / 2, height - 41, GOLD);
        }
        button(width / 2 - 55, height - 31, 110, I18n.format("gui.cancel"), Style.TILE, () -> pickingProfile = false);
    }

    private record PresetOption(int index, String name, int seats, boolean selected) {}

    private int seatControls(int seat, TableView.Member member, int y) {
        int right = width - 16;
        for (var option : view.controls()) {
            var args = option.arguments();
            if (args.isEmpty() || args.getFirst() != seat) continue;
            String key = switch (option.name()) {
                case "kick" -> "room.mchjong.kick";
                case "transfer_host", "remove_bot" -> "action.mchjong." + option.name();
                case "set_bot" -> {
                    int choice = args.get(1);
                    if (member.name().isEmpty()) yield choice == 0 ? "room.mchjong.add_bot" : null;
                    if (!member.bot() || choice >= BotDifficulty.values().length) yield null;
                    yield BotDifficulty.values()[choice].translationKey();
                }
                default -> null;
            };
            if (key == null) continue;
            String title = I18n.format(key);
            int size = Math.max(52, fontRenderer.getStringWidth(title) + 12);
            Style style = switch (option.name()) {
                case "kick", "remove_bot" -> Style.DANGER;
                case "set_bot" -> member.bot() ? (member.difficulty().equals(key) ? Style.SELECTED : Style.DOWN) : Style.TILE;
                default -> Style.TILE;
            };
            button(right - size, y, size, title, style, () -> choose(ROOM, view.roomDecision(), option.index()));
            right -= size + 4;
        }
        return right;
    }

    private void exitButton() {
        button(width - 86, 9, 74, I18n.format("ui.mchjong.exit"), Style.DANGER,
            () -> choose(EXIT, view.roomDecision(), 0));
    }

    private void game(TableView.Game game) {
        if (!view.finished() && view.vote() == 0) exitButton();
        String status = view.settlement() ? I18n.format(view.standings() ? "ui.mchjong.result_page.2" : "settings.mchjong.info.results")
            : I18n.format("legacy.mchjong.progress", game.handNumber(), game.remaining());
        drawCenteredString(fontRenderer, status, width / 2, 14, IVORY);
        var hand = game.seats().get(view.viewer()).hand();
        int tileWidth = Math.min(26, (width - 30) / Math.max(14, hand.size()));
        int handY = height - tileWidth * 3 / 2 - 12;
        int actionY = view.settlement() ? height - 31 : handY - 26;
        int row = (actionY - 34) / game.seats().size();
        int small = Math.min(18, (row - 7) / 3);
        for (int i = 0; i < game.seats().size(); i++) {
            var seat = game.seats().get(i);
            int y = 32 + i * row;
            if (view.settlement()) plaque(12, y, width - 24, row - 3, i == view.viewer());
            else groove(12, y, width - 24, row - 2, i == view.viewer(), false);
            int color = (view.settlement() ? game.winners().contains(i) : i == game.turn()) ? GOLD : IVORY;
            String title = view.members().get(i).seated() ? name(i) : "(" + name(i) + ")";
            fontRenderer.drawStringWithShadow(fontRenderer.trimStringToWidth(title, 68), 16, y + 4, color);
            if (i == game.dealer()) tile(Tile.id(Tile.EAST, 0, false), 84, y + 2, 10);
            String points = Long.toString(seat.points());
            if (view.settlement() && !view.standings() && i < game.deltas().size()) {
                long delta = game.deltas().get(i);
                points += "  " + (delta > 0 ? "+" : "") + delta;
            }
            fontRenderer.drawStringWithShadow(points, 16, y + 16, color);
            if (view.settlement()) {
                if (game.winners().contains(i)) label("action.mchjong.win", 100, y + 9, GOLD);
                SeatTiles.draw(seat, i, view.viewer(), game.seats().size(), view.variant(),
                    136, y + 4, width - 154, Math.min(23, (row - 10) * 2 / 3), true);
                continue;
            }
            SeatTiles.draw(seat, i, view.viewer(), game.seats().size(), view.variant(),
                99, y + 2, width - 116, small, false);
            SeatTiles.river(seat, 99, y + 3 + small * 3 / 2, width - 116, small, game.focus());
        }
        if (view.settlement()) {
            actions(game, actionY);
            return;
        }
        int handX = (width - tileWidth * hand.size()) / 2;
        for (int i = 0; i < hand.size(); i++) {
            int id = hand.get(i);
            int x = handX + tileWidth * i;
            int discard = discard(game, id);
            boolean hover = view.vote() == 0 && !view.paused() && discard >= 0 && target(x, handY - 3, tileWidth, tileWidth * 3 / 2 + 3,
                () -> choose(PLAY, game.decision(), discard));
            boolean selected = selectedTile == id;
            if (selected) drawRect(x - 1, handY - 5, x + tileWidth, handY + tileWidth * 3 / 2 - 3, GOLD);
            tile(id, x, selected ? handY - 4 : hover ? handY - 3 : handY, tileWidth);
        }
        if (game.seconds() >= 0) fontRenderer.drawStringWithShadow(game.seconds() + "s", width - 112, 14, GOLD);
        if (game.handling() != null && game.handling().diceOne() > 0 && hand.size() < 13
                && game.indicators().isEmpty() && game.focus() < 0) {
            var dice = game.handling();
            int x = 13;
            for (int value : new int[] { dice.diceOne(), dice.diceTwo(), dice.diceThree() }) {
                if (value == 0) continue;
                GlStateManager.color(1, 1, 1, 1);
                mc.getTextureManager().bindTexture(new ResourceLocation("mchjong:textures/item/dice_" + value + ".png"));
                drawModalRectWithCustomSizedTexture(x, actionY + 2, 0, 0, 14, 14, 14, 14);
                x += 16;
            }
        } else if (game.focus() >= 0) tile(game.focus(), 13, actionY, 13);
        else line(game.indicators(), 13, actionY, 52, 12);
        actions(game, actionY);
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
            line(action.tiles(), x + 98 - icons, y + 1, icons, 10);
            x += 103;
        }
        if (pages > 1) button(width - 39, y, 27, ">", Style.PRIMARY, () -> actionPage = (actionPage + 1) % pages);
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

    static void line(List<Integer> tiles, int x, int y, int space, int size) {
        if (tiles.isEmpty()) return;
        int step = Math.min(size, space / tiles.size());
        for (int tile : tiles) {
            tile(tile, x, y, step);
            x += step;
        }
    }

    static void tile(int id, int x, int y, int w) {
        if (w < 3) return;
        int h = w * 3 / 2;
        drawRect(x, y + 1, x + w - 1, y + h, 0xffa48e67);
        drawRect(x, y, x + w - 1, y + h - 2, id < 0 ? 0xff398475 : IVORY);
        if (id < 0) return;
        String face = Tile.isFlower(id) ? (id - 135) + "q" : Tile.notation(Tile.kind(id));
        if (Tile.red(id)) face = "0" + face.charAt(1);
        GlStateManager.color(1, 1, 1, 1);
        GlStateManager.enableBlend();
        Minecraft.getMinecraft().getTextureManager().bindTexture(new ResourceLocation("mchjong:textures/tiles/" + face + ".png"));
        drawModalRectWithCustomSizedTexture(x, y, 0, 0, w - 1, h - 2, w - 1, h - 2);
        GlStateManager.disableBlend();
    }

    private void label(String key, int x, int y, int color) {
        fontRenderer.drawStringWithShadow(I18n.format(key), x, y, color);
    }

    void button(int x, int y, int w, String text, Style style, Runnable click) {
        boolean hover = target(x, style == Style.SELECTED ? y - 2 : y, w, 19, click);
        MahjongUi.button(x, y, w, 19, text, style, hover);
    }

    boolean target(int x, int y, int w, int h, Runnable click) {
        Target target = new Target(x, y, w, h, click);
        targets.add(target);
        return target.contains(mouseX, mouseY);
    }

    private void choose(TableNetwork.Kind kind, long token, int index) {
        TableNetwork.choose(inventorySlots.windowId, view.incarnation(), kind, token, index);
    }

    @Override protected void keyTyped(char character, int key) throws IOException {
        if (calculator != null) {
            calculator.keyTyped(character, key);
            return;
        }
        if (key == Keyboard.KEY_ESCAPE && pickingProfile) {
            pickingProfile = false;
            return;
        }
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

    @Override protected void mouseClicked(int x, int y, int button) throws IOException {
        if (calculator != null) {
            calculator.mouseClicked(x, y, button);
            return;
        }
        if (button != 0) return;
        selectedTile = Tile.ABSENT;
        for (var target : targets) {
            if (target.contains(x, y)) {
                target.click().run();
                return;
            }
        }
    }

    private record Target(int x, int y, int w, int h, Runnable click) {
        boolean contains(int mx, int my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    }
}
