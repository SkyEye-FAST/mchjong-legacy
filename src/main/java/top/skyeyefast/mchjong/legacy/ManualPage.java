package top.skyeyefast.mchjong.legacy;

import com.google.gson.Gson;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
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

/** Local guide. The same 1.12 entries are used by Patchouli when installed. */
final class ManualPage extends ReplayPage {
    private static final Gson GSON = new Gson();
    private static final String GUIDE = "patchouli_books/guide/";
    private static final int TEXT_TOP = 38, LINE_STEP = 11, RECIPE_TOP = 62, RECIPE_TEXT_TOP = 126;
    private static final Pattern MACRO = Pattern.compile("\\$\\(([^)]*)\\)");
    private static final class Section {
        String id;
        List<String> entries;
    }
    private static final class Entry {
        String name;
        List<Page> pages;
    }
    private static final class Page {
        String type, text, tiles, face, recipe, recipe2, anchor;
        boolean continuation;
        /** A page that shows recipes over its text. */
        boolean crafting() { return type.equals("crafting") || type.endsWith("_recipe"); }
    }
    /** One screenful of the open entry. */
    private record Sheet(Page source, List<ITextComponent> lines, GuideTable table) {}
    private record Bookmark(int section, int topic, int page) {}

    private final Runnable onClose;
    /** Opened at one page by a help screen, to which going back returns. */
    private final boolean direct;
    private String initialTarget;
    private final Map<String, Entry> loaded = new HashMap<>();
    private final List<Sheet> sheets = new ArrayList<>();
    /** The sheet on which each page of the open entry starts. */
    private final List<Integer> pageSheets = new ArrayList<>();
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
        direct = initialTarget != null;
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
        // Another size lays the text out anew; the same page stays open.
        int reading = topic < 0 ? -1 : pageAt(page);
        rows = Math.max(1, (height - 72) / 22);
        if (!mc.gameSettings.language.equals(language)) {
            language = mc.gameSettings.language;
            loaded.clear();
        }
        refresh();
        if (reading >= 0 && reading < pageSheets.size()) turn(pageSheets.get(reading));
        if (initialTarget != null) {
            String target = initialTarget;
            initialTarget = null;
            follow(target);
            history.clear();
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
            sheets.add(new Sheet(new Page(), wrap(I18n.format("manual.mchjong.landing")), null));
            page = 0;
            count = 1;
        }
        if (page > 0) addButton(new MahjongUi.Button(-1, left, height - 29, 30, 19, MahjongUi.Icon.LEFT));
        if (page + 1 < count) addButton(new MahjongUi.Button(-2, left + span - 111, height - 29, 30, 19, MahjongUi.Icon.RIGHT));
        addButton(new MahjongUi.Button(-3, left + span - 76, height - 29, 76, 19,
            I18n.format(section < 0 ? "gui.done" : "gui.back")));
    }

    private void layout(Entry current) {
        pageSheets.clear();
        for (int index = 0; index < current.pages.size(); index++) {
            var item = current.pages.get(index);
            pageSheets.add(sheets.size());
            // The two facing pages of an example repeat one text, and an empty page only aligns them.
            if (item.type.equals("empty") || item.tiles != null && index > 0
                && item.tiles.equals(current.pages.get(index - 1).tiles)) continue;
            if (item.type.equals("mchjong:table")) {
                for (var table : GuideTable.layout(item.text, fontRenderer, span - 12, 10).pages(height - 34 - TEXT_TOP))
                    sheets.add(new Sheet(item, List.of(), table));
                continue;
            }
            var lines = new ArrayList<ITextComponent>();
            if (item.text != null) lines.addAll(wrap(item.text));
            int limit = Math.max(1, (height - 34 - textTop(item)) / LINE_STEP), first = sheets.size();
            // The book has much narrower columns than this window. Join the pages of one text.
            while (index + 1 < current.pages.size() && current.pages.get(index + 1).continuation) {
                lines.add(new TextComponentString(""));
                pageSheets.add(first + lines.size() / limit);
                lines.addAll(wrap(current.pages.get(++index).text));
            }
            for (int i = 0; i == 0 || i < lines.size(); i += limit)
                sheets.add(new Sheet(item, lines.subList(i, Math.min(i + limit, lines.size())), null));
        }
    }

    private static int textTop(Page page) {
        return page.crafting() ? RECIPE_TEXT_TOP : page.tiles != null ? TEXT_TOP + 46 : TEXT_TOP;
    }

    /** The last page of the entry that starts at or before the sheet. */
    private int pageAt(int sheet) {
        int found = 0;
        for (int i = 0; i < pageSheets.size(); i++) if (pageSheets.get(i) <= sheet) found = i;
        return found;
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
                case "li" -> root.appendText("\n• ");
                case "bold" -> bold = true;
                case "item" -> itemStyle = true;
                case "" -> { bold = false; itemStyle = false; }
                case "/l" -> link = null;
                default -> {
                    if (macro.startsWith("l:")) link = macro.substring(2);
                    else if (macro.startsWith("k:")) {
                        var keyRun = new TextComponentString(keyName(macro.substring(2)));
                        keyRun.getStyle().setColor(TextFormatting.YELLOW);
                        root.appendSibling(keyRun);
                    }
                }
            }
            offset = matcher.end();
        }
        return GuiUtilRenderComponents.splitText(root, span - 12, fontRenderer, true, true);
    }

    /** The key currently bound to {@code key.<name>}. */
    private String keyName(String name) {
        for (var binding : mc.gameSettings.keyBindings)
            if (binding.getKeyDescription().equals("key." + name)) return binding.getDisplayName();
        return name;
    }

    private List<Page> loadedPages() {
        try { return entry("entries/" + sections[section].entries.get(topic)).pages; }
        catch (IOException unreadable) { return List.of(); }
    }

    private void turn(int sheet) {
        if (sheet == page || sheet < 0 || sheet >= count) return;
        page = sheet;
        refresh();
    }

    /** Opens an entry at an anchor, or at a page by its number in the book. */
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
            if (parts.length == 2) {
                var pages = loadedPages();
                for (int p = 0; p < pages.size(); p++) {
                    if (!parts[1].equals(pages.get(p).anchor) && !parts[1].equals(Integer.toString(p))) continue;
                    turn(Math.min(pageSheets.get(p), count - 1));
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
        } else if (topic >= 0 && !direct) {
            page = topic / rows;
            topic = -1;
        } else if (section >= 0 && !direct) {
            page = section / rows;
            section = -1;
        } else {
            if (onClose == null) show(null);
            else onClose.run();
            return;
        }
        refresh();
    }

    @Override void scroll(int delta) {
        turn(page - Integer.signum(delta));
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
            int y = textTop(item);
            if (item.type != null && item.crafting()) recipes(item, mx, my);
            if (sheet.table != null) sheet.table.draw(fontRenderer, left + 6, TEXT_TOP,
                Math.min(span - 12, Math.max(sheet.table.width(), 160)), MahjongUi.GOLD, MahjongUi.IVORY, true);
            if (item.tiles != null) {
                var diagram = TileDiagram.parse(item.tiles, item.face);
                int size = diagram.parts().size(), w = Math.min(25, (span - size) / size);
                diagram.draw((width - diagram.width(0, size, w)) / 2, TEXT_TOP, w, 0, size);
            }
            for (var line : sheet.lines) {
                int x = left + 6;
                for (var run : line) {
                    String label = run.getStyle().getFormattingCode() + run.getUnformattedComponentText();
                    int width = fontRenderer.getStringWidth(label);
                    var click = run.getStyle().getClickEvent();
                    if (click != null && mx >= x && mx < x + width && my >= y && my < y + LINE_STEP)
                        hoverLink = click.getValue();
                    drawString(fontRenderer, label, x, y, MahjongUi.IVORY);
                    x += width;
                }
                y += LINE_STEP;
            }
        }
        MahjongUi.centered((page + 1) + " / " + count, left + (span - 81) / 2, height - 24, span - 145, MahjongUi.MUTED);
        super.drawScreen(mx, my, partialTicks);
        if (!hovered.isEmpty()) renderToolTip(hovered, mx, my);
    }

    private void recipes(Page page, int mx, int my) {
        int phase = (int) (Minecraft.getSystemTime() / 1500);
        switch (page.type) {
            case "mchjong:mark_stick_recipe" -> {
                EnumDyeColor[] colors = {EnumDyeColor.WHITE, EnumDyeColor.BLUE, EnumDyeColor.YELLOW, EnumDyeColor.RED, EnumDyeColor.BLACK};
                int[] values = {100, 1000, 5000, 10000, -10000};
                int color = phase % colors.length;
                var grid = new ArrayList<>(Collections.nCopies(8, new ItemStack(Equipment.STICK)));
                grid.add(new ItemStack(Items.DYE, 1, colors[color].getDyeDamage()));
                grid(grid, 3, Equipment.money(Equipment.STICK, values[color], 8), left, span, mx, my);
            }
            case "mchjong:dye_recipe" -> {
                var color = EnumDyeColor.byMetadata(phase % 16);
                var cloth = new ItemStack(Equipment.CLOTH);
                grid(List.of(cloth, new ItemStack(Items.DYE, 1, color.getDyeDamage())), 3,
                    Equipment.dyed(cloth, color.getMetadata()), left, span, mx, my);
            }
            case "mchjong:red_five_recipe" -> {
                var blank = Equipment.blank(Equipment.Material.BONE, 1);
                int face = 4 + phase % 3 * 9;
                ItemStack plain = Equipment.print(blank, face, false, 1, "kansai"), red = Equipment.print(blank, face, true, 1, "kansai");
                grid(List.of(new ItemStack(Equipment.RED_DYE), plain), 3, red, left, span / 2, mx, my);
                grid(List.of(new ItemStack(Equipment.UNDO), red), 3, plain, left + span / 2, span / 2, mx, my);
            }
            default -> {
                int part = page.recipe2 == null ? span : span / 2;
                recipe(page.recipe, left, part, mx, my);
                if (page.recipe2 != null) recipe(page.recipe2, left + part, part, mx, my);
            }
        }
    }

    private void recipe(String id, int x, int width, int mx, int my) {
        var recipe = ForgeRegistries.RECIPES.getValue(new ResourceLocation(id));
        if (recipe == null || recipe.getRecipeOutput().isEmpty()) return;
        var stacks = new ArrayList<ItemStack>();
        for (var ingredient : recipe.getIngredients()) {
            var examples = ingredient.getMatchingStacks();
            stacks.add(examples.length == 0 ? ItemStack.EMPTY : examples[(int) (Minecraft.getSystemTime() / 1000 % examples.length)]);
        }
        grid(stacks, recipe instanceof IShapedRecipe shape ? Math.clamp(shape.getRecipeWidth(), 1, 3) : 3,
            recipe.getRecipeOutput(), x, width, mx, my);
    }

    /** A crafting grid with its result, in the middle of {@code width}. */
    private void grid(List<ItemStack> stacks, int columns, ItemStack result, int x, int width, int mx, int my) {
        MahjongUi.centered(result.getDisplayName(), x + width / 2, RECIPE_TOP - 22, width - 8, MahjongUi.IVORY);
        int start = x + width / 2 - 49;
        MahjongUi.Icon.RIGHT.draw(start + 64, RECIPE_TOP + 23, MahjongUi.BRASS);
        RenderHelper.enableGUIStandardItemLighting();
        try {
            for (int i = 0; i < 9; i++) {
                int input = i / 3 * columns + i % 3;
                slot(i % 3 < columns && input < stacks.size() ? stacks.get(input) : ItemStack.EMPTY,
                    start + i % 3 * 18, RECIPE_TOP + i / 3 * 18, mx, my);
            }
            slot(result, start + 80, RECIPE_TOP + 18, mx, my);
        } finally {
            RenderHelper.disableStandardItemLighting();
            GlStateManager.color(1, 1, 1, 1);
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
