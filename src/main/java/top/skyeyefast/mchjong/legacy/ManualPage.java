package top.skyeyefast.mchjong.legacy;

import com.google.gson.Gson;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiUtilRenderComponents;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.client.resources.I18n;
import net.minecraft.init.Items;
import net.minecraft.item.EnumDyeColor;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.text.ITextComponent;
import net.minecraft.util.text.TextComponentString;
import net.minecraft.util.text.TextFormatting;
import net.minecraft.util.text.event.ClickEvent;
import net.minecraftforge.common.crafting.IShapedRecipe;
import net.minecraftforge.fml.common.registry.ForgeRegistries;
import org.apache.logging.log4j.LogManager;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;
import top.skyeyefast.mchjong.engine.Tile;

/** Local guide. The same 1.12 entries are used by Patchouli when installed. */
final class ManualPage extends ReplayPage {
    private static final Gson GSON = new Gson();
    private static final String GUIDE = "patchouli_books/guide/";
    private static final Pattern MACRO = Pattern.compile("\\$\\(([^)]*)\\)");
    private static final class Section {
        String id;
        List<String> entries;
    }
    private static final class Entry {
        String name;
        List<Page> pages;
    }
    private static final class TableData {
        String title;
        List<String> headers;
        List<List<String>> rows;
    }
    private static final class Page {
        String text, face, recipe, recipe2, anchor, diagram;
        boolean continuation;
        List<String> tiles;
        TableData table;
    }
    private record Sheet(Page source, List<ITextComponent> lines) {}
    private record Bookmark(int section, int topic, int page) {}

    private final Runnable onClose;
    private String initialTarget;
    private final Map<String, Entry> loaded = new HashMap<>();
    private final List<Sheet> sheets = new ArrayList<>();
    private final ArrayDeque<Bookmark> history = new ArrayDeque<>();
    private Section[] sections;
    private int section = -1, topic = -1, page, left, span, rows, count;
    private String title, language, hoverLink;
    private ItemStack hovered = ItemStack.EMPTY;

    ManualPage() { this(null, null); }
    ManualPage(Runnable onClose) { this(onClose, null); }
    ManualPage(Runnable onClose, String initialTarget) {
        this.onClose = onClose;
        this.initialTarget = initialTarget;
    }

    @Override public boolean doesGuiPauseGame() { return false; }

    private <T> T read(String name, Class<T> type) throws IOException {
        var file = new ResourceLocation(MchjongLegacy.ID, name + ".json");
        try (var resource = mc.getResourceManager().getResource(file);
             var reader = new InputStreamReader(resource.getInputStream(), StandardCharsets.UTF_8)) {
            T value = GSON.fromJson(reader, type);
            if (value == null) throw new IOException("Empty guide file: " + name);
            return value;
        }
    }

    private Entry entry(String path) throws IOException {
        var value = loaded.get(path);
        if (value != null) return value;
        try {
            value = read(GUIDE + language + "/" + path, Entry.class);
        } catch (IOException missingTranslation) {
            value = read(GUIDE + "en_us/" + path, Entry.class);
        }
        loaded.put(path, value);
        return value;
    }

    @Override public void initGui() {
        left = (width - Math.min(width - 32, 416)) / 2;
        span = width - left * 2;
        rows = Math.max(1, (height - 72) / 22);
        if (!mc.gameSettings.language.equals(language)) {
            language = mc.gameSettings.language;
            loaded.clear();
        }
        refresh();
        if (initialTarget != null) {
            String target = initialTarget;
            initialTarget = null;
            follow(target);
        }
    }

    private void refresh() {
        hoverLink = null;
        buttonList.clear();
        sheets.clear();
        title = I18n.format("manual.mchjong.name");
        try {
            if (sections == null) sections = read("manual/index", Section[].class);
            if (section >= 0) title = entry("categories/" + sections[section].id).name;
            if (topic < 0) {
                int size = section < 0 ? sections.length : sections[section].entries.size();
                count = (size + rows - 1) / rows;
                page = Math.min(page, count - 1);
                for (int i = page * rows; i < Math.min(size, (page + 1) * rows); i++) {
                    var row = section < 0 ? entry("categories/" + sections[i].id)
                        : entry("entries/" + sections[section].entries.get(i));
                    addButton(new MahjongUi.Button(i, left, 36 + i % rows * 22, span, 19, row.name));
                }
            } else {
                var current = entry("entries/" + sections[section].entries.get(topic));
                title = current.name;
                layout(current);
                count = Math.max(1, sheets.size());
                page = Math.min(page, count - 1);
            }
        } catch (IOException | RuntimeException e) {
            LogManager.getLogger("MChjong").warn("Unable to read the mahjong guide", e);
            buttonList.clear();
            sheets.clear();
            sheets.add(new Sheet(new Page(), wrap(I18n.format("manual.mchjong.landing"))));
            page = 0;
            count = 1;
        }
        if (page > 0) addButton(new MahjongUi.Button(-1, left, height - 29, 30, 19, MahjongUi.Icon.LEFT));
        if (page + 1 < count) addButton(new MahjongUi.Button(-2, left + span - 111, height - 29, 30, 19, MahjongUi.Icon.RIGHT));
        addButton(new MahjongUi.Button(-3, left + span - 76, height - 29, 76, 19,
            I18n.format(section < 0 ? "gui.done" : "gui.back")));
    }

    private void layout(Entry current) {
        for (int index = 0; index < current.pages.size(); index++) {
            var item = current.pages.get(index);
            if (item.recipe != null || item.diagram != null || item.table != null) {
                sheets.add(new Sheet(item, item.table != null || item.text == null ? List.of() : wrap(item.text)));
                continue;
            }
            if (item.text == null) continue;
            String text = item.text;
            // The optional book has much narrower columns than this window. Reflow split paragraphs.
            while (index + 1 < current.pages.size() && current.pages.get(index + 1).continuation) {
                text += (language.equals("en_us") ? " " : "") + current.pages.get(++index).text;
            }
            if (item.tiles != null) {
                TileFaces.valueOf(item.face.toUpperCase(Locale.ROOT));
                if (item.tiles.isEmpty() || item.tiles.size() > 18) throw new IllegalArgumentException("Bad example length");
                item.tiles.forEach(Tile::parseKind);
            }
            var lines = wrap(text);
            int limit = Math.max(1, (height - 78 - (item.tiles == null ? 0 : 46)) / 11);
            for (int i = 0; i < lines.size(); i += limit)
                sheets.add(new Sheet(item, lines.subList(i, Math.min(i + limit, lines.size()))));
        }
    }

    private List<ITextComponent> wrap(String text) {
        var root = new TextComponentString("");
        var matcher = MACRO.matcher(text);
        boolean bold = false;
        boolean itemStyle = false;
        String link = null;
        int offset = 0;
        while (true) {
            boolean next = matcher.find();
            int end = next ? matcher.start() : text.length();
            if (end > offset) {
                var run = new TextComponentString(text.substring(offset, end));
                run.getStyle().setBold(bold);
                if (itemStyle && link == null) run.getStyle().setColor(TextFormatting.AQUA);
                if (link != null) run.getStyle().setColor(TextFormatting.GOLD).setUnderlined(true)
                    .setClickEvent(new ClickEvent(ClickEvent.Action.CHANGE_PAGE, link));
                root.appendSibling(run);
            }
            if (!next) break;
            String macro = matcher.group(1);
            switch (macro) {
                case "br" -> root.appendText("\n");
                case "br2" -> root.appendText("\n\n");
                case "li" -> root.appendText("\n- ");
                case "bold" -> bold = true;
                case "item" -> itemStyle = true;
                case "" -> { bold = false; itemStyle = false; }
                case "/l" -> link = null;
                default -> {
                    if (macro.startsWith("l:")) link = macro.substring(2);
                    else if (macro.startsWith("k:")) {
                        String keyName = macro.substring(2);
                        String display = switch (keyName) {
                            case "mchjong.pass" -> "Q";
                            case "mchjong.toggle_view" -> "V";
                            case "sneak" -> "Shift";
                            default -> keyName;
                        };
                        var keyRun = new TextComponentString(display);
                        keyRun.getStyle().setColor(TextFormatting.YELLOW);
                        root.appendSibling(keyRun);
                    }
                }
            }
            offset = matcher.end();
        }
        return GuiUtilRenderComponents.splitText(root, span - 12, fontRenderer, true, true);
    }

    private void follow(String target) {
        String[] parts = target.split("#", 2);
        for (int i = 0; i < sections.length; i++) {
            int index = sections[i].entries.indexOf(parts[0]);
            if (index < 0) continue;
            if (history.size() >= 32) history.removeLast();
            history.push(new Bookmark(section, topic, page));
            section = i;
            topic = index;
            page = 0;
            refresh();
            if (parts.length == 2) for (int p = 0; p < sheets.size(); p++) {
                if (parts[1].equals(sheets.get(p).source.anchor)) {
                    page = p;
                    refresh();
                    break;
                }
            }
            return;
        }
    }

    private void back() {
        if (!history.isEmpty()) {
            var previous = history.pop();
            section = previous.section;
            topic = previous.topic;
            page = previous.page;
        } else if (topic >= 0) {
            page = topic / rows;
            topic = -1;
        } else if (section >= 0) {
            page = section / rows;
            section = -1;
        } else {
            if (onClose == null) show(null);
            else onClose.run();
            return;
        }
        refresh();
    }

    void scroll(int delta) {
        int next = page - Integer.signum(delta);
        if (next < 0 || next >= count || next == page) return;
        page = next;
        refresh();
    }

    @Override public void handleMouseInput() throws IOException {
        super.handleMouseInput();
        scroll(Mouse.getEventDWheel());
    }

    @Override protected void mouseClicked(int x, int y, int button) throws IOException {
        if (button == 0 && hoverLink != null) { MahjongUi.playClick(); follow(hoverLink); }
        else super.mouseClicked(x, y, button);
    }

    @Override protected void keyTyped(char character, int key) {
        switch (key) {
            case Keyboard.KEY_ESCAPE, Keyboard.KEY_BACK -> back();
            case Keyboard.KEY_LEFT, Keyboard.KEY_PRIOR -> scroll(1);
            case Keyboard.KEY_RIGHT, Keyboard.KEY_NEXT -> scroll(-1);
        }
    }

    @Override protected void actionPerformed(GuiButton button) {
        switch (button.id) {
            case -1 -> scroll(1);
            case -2 -> scroll(-1);
            case -3 -> back();
            default -> {
                if (section < 0) section = button.id;
                else topic = button.id;
                page = 0;
                refresh();
            }
        }
    }

    @Override public void drawScreen(int mx, int my, float partialTicks) {
        hoverLink = null;
        hovered = ItemStack.EMPTY;
        drawDefaultBackground();
        MahjongUi.panel(left - 10, 4, span + 20, height - 8);
        MahjongUi.centered(title, width / 2, 16, span, MahjongUi.GOLD);
        if (!sheets.isEmpty()) {
            Sheet sheet = sheets.get(page);
            var item = sheet.source;
            int y = 38;
            if (item.recipe != null) {
                int part = item.recipe2 == null ? span : span / 2;
                recipe(item.recipe, left, part, mx, my);
                if (item.recipe2 != null) recipe(item.recipe2, left + part, part, mx, my);
                if (!sheet.lines.isEmpty()) y = Math.max(y, height / 2 + 44);
            }
            if (item.diagram != null) {
                diagram(item.diagram, left, span, mx, my);
                if (!sheet.lines.isEmpty()) y = Math.max(y, height / 2 + 44);
            }
            if (item.table != null) {
                drawTable(item.table, left + 6, y, span - 12);
                y = height;
            }
            if (item.tiles != null) {
                int w = Math.min(25, span / item.tiles.size() - 1);
                int x = (width - (w + 1) * item.tiles.size()) / 2;
                var face = TileFaces.valueOf(item.face.toUpperCase(Locale.ROOT));
                for (String tile : item.tiles) {
                    face.draw(Tile.id(Tile.parseKind(tile), 0, false), x, y, w, w * 3 / 2);
                    x += w + 1;
                }
                y += 46;
            }
            for (var line : sheet.lines) {
                int x = left + 6;
                for (var run : line) {
                    String label = run.getStyle().getFormattingCode() + run.getUnformattedComponentText();
                    int width = fontRenderer.getStringWidth(label);
                    var click = run.getStyle().getClickEvent();
                    if (click != null && mx >= x && mx < x + width && my >= y && my < y + 11)
                        hoverLink = click.getValue();
                    drawString(fontRenderer, label, x, y, MahjongUi.IVORY);
                    x += width;
                }
                y += 11;
            }
        }
        MahjongUi.centered((page + 1) + " / " + count, left + (span - 81) / 2, height - 24, span - 145, MahjongUi.MUTED);
        super.drawScreen(mx, my, partialTicks);
        if (!hovered.isEmpty()) renderToolTip(hovered, mx, my);
    }

    private void recipe(String id, int x, int width, int mx, int my) {
        var recipe = ForgeRegistries.RECIPES.getValue(new ResourceLocation(id));
        if (recipe == null || recipe.getRecipeOutput().isEmpty()) return;
        var result = recipe.getRecipeOutput();
        int y = height / 2 - 19;
        MahjongUi.centered(result.getDisplayName(), x + width / 2, y - 22, width - 8, MahjongUi.IVORY);
        int start = x + width / 2 - 49;
        int columns = recipe instanceof IShapedRecipe shape ? Math.clamp(shape.getRecipeWidth(), 1, 3) : 3;
        var ingredients = recipe.getIngredients();
        MahjongUi.Icon.RIGHT.draw(start + 64, y + 23, MahjongUi.BRASS);
        RenderHelper.enableGUIStandardItemLighting();
        try {
            for (int i = 0; i < 9; i++) {
                int input = i / 3 * columns + i % 3;
                ItemStack stack = ItemStack.EMPTY;
                if (i % 3 < columns && input < ingredients.size()) {
                    var examples = ingredients.get(input).getMatchingStacks();
                    if (examples.length > 0) stack = examples[(int) (Minecraft.getSystemTime() / 1000 % examples.length)];
                }
                slot(stack, start + i % 3 * 18, y + i / 3 * 18, mx, my);
            }
            slot(result, start + 80, y + 18, mx, my);
        } finally {
            RenderHelper.disableStandardItemLighting();
            GlStateManager.color(1, 1, 1, 1);
        }
    }

    private void diagram(String kind, int x, int width, int mx, int my) {
        ItemStack[] grid = new ItemStack[9];
        java.util.Arrays.fill(grid, ItemStack.EMPTY);
        ItemStack result = ItemStack.EMPTY;
        int phase = (int) (Minecraft.getSystemTime() / 1500);
        switch (kind) {
            case "mark_stick" -> {
                EnumDyeColor[] colors = {EnumDyeColor.WHITE, EnumDyeColor.BLUE, EnumDyeColor.YELLOW, EnumDyeColor.RED, EnumDyeColor.BLACK};
                int[] values = {100, 1000, 5000, 10000, -10000};
                int idx = phase % colors.length;
                for (int i = 0; i < 8; i++) grid[i] = Equipment.money(Equipment.STICK, 0, 1);
                grid[8] = new ItemStack(Items.DYE, 1, colors[idx].getDyeDamage());
                result = Equipment.money(Equipment.STICK, values[idx], 8);
            }
            case "dye" -> {
                EnumDyeColor color = EnumDyeColor.byMetadata(phase % 16);
                grid[0] = Equipment.dyed(new ItemStack(Equipment.CLOTH), EnumDyeColor.CYAN.getMetadata());
                grid[1] = new ItemStack(Items.DYE, 1, color.getDyeDamage());
                result = Equipment.dyed(new ItemStack(Equipment.CLOTH), color.getMetadata());
            }
            case "red_five" -> {
                int[] faces = {4, 13, 22};
                int face = faces[phase % faces.length];
                var blank = Equipment.blank(Equipment.Material.BONE, 1);
                grid[0] = Equipment.print(blank, face, false, 1, "kansai");
                grid[1] = new ItemStack(Equipment.RED_DYE);
                result = Equipment.print(blank, face, true, 1, "kansai");
            }
        }
        if (result.isEmpty()) return;
        int y = height / 2 - 19;
        MahjongUi.centered(result.getDisplayName(), x + width / 2, y - 22, width - 8, MahjongUi.IVORY);
        int start = x + width / 2 - 49;
        MahjongUi.Icon.RIGHT.draw(start + 64, y + 23, MahjongUi.BRASS);
        RenderHelper.enableGUIStandardItemLighting();
        try {
            for (int i = 0; i < 9; i++) slot(grid[i], start + i % 3 * 18, y + i / 3 * 18, mx, my);
            slot(result, start + 80, y + 18, mx, my);
        } finally {
            RenderHelper.disableStandardItemLighting();
            GlStateManager.color(1, 1, 1, 1);
        }
    }

    private void drawTable(TableData table, int x, int y, int width) {
        if (table.headers == null || table.headers.isEmpty()) return;
        if (table.title != null && !table.title.isEmpty()) {
            drawString(fontRenderer, fontRenderer.trimStringToWidth(table.title, width), x, y, MahjongUi.GOLD);
            y += 14;
        }
        int cols = table.headers.size();
        int[] colWidths = new int[cols];
        for (int c = 0; c < cols; c++) colWidths[c] = fontRenderer.getStringWidth(TextFormatting.BOLD + table.headers.get(c));
        if (table.rows != null) {
            for (var row : table.rows) {
                for (int c = 0; c < Math.min(cols, row.size()); c++) {
                    colWidths[c] = Math.max(colWidths[c], fontRenderer.getStringWidth(row.get(c)));
                }
            }
        }
        int gap = 10;
        int totalW = gap * (cols - 1);
        for (int w : colWidths) totalW += w;
        if (totalW > width) {
            float scale = Math.max(0.25f, (width - gap * (cols - 1)) / (float) Math.max(1, totalW - gap * (cols - 1)));
            for (int c = 0; c < cols; c++) colWidths[c] = Math.max(24, (int) (colWidths[c] * scale));
        }
        int cx = x;
        for (int c = 0; c < cols; c++) {
            drawString(fontRenderer, fontRenderer.trimStringToWidth(TextFormatting.BOLD + table.headers.get(c), colWidths[c]),
                cx, y, MahjongUi.IVORY);
            cx += colWidths[c] + gap;
        }
        y += 11;
        drawRect(x, y, x + width, y + 1, 0xff405c5e);
        y += 4;
        if (table.rows == null) return;
        for (int r = 0; r < table.rows.size() && y + 11 < height - 34; r++) {
            if (r % 2 == 1) drawRect(x - 2, y - 1, x + width + 2, y + 10, 0x22000000);
            var row = table.rows.get(r);
            cx = x;
            for (int c = 0; c < Math.min(cols, row.size()); c++) {
                drawString(fontRenderer, fontRenderer.trimStringToWidth(row.get(c), colWidths[c]),
                    cx, y, MahjongUi.IVORY);
                cx += colWidths[c] + gap;
            }
            y += 12;
        }
    }

    private void slot(ItemStack stack, int x, int y, int mx, int my) {
        boolean over = mx >= x && mx < x + 17 && my >= y && my < y + 17;
        drawRect(x, y, x + 17, y + 17, over ? MahjongUi.HOVER : MahjongUi.INPUT);
        if (stack.isEmpty()) return;
        mc.getRenderItem().renderItemAndEffectIntoGUI(stack, x, y);
        mc.getRenderItem().renderItemOverlays(fontRenderer, stack, x, y);
        if (over) hovered = stack;
    }
}
