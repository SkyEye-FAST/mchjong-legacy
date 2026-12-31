package top.skyeyefast.mchjong.legacy;

import static top.skyeyefast.mchjong.legacy.MahjongUi.*;

import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.client.renderer.GlStateManager;
import org.lwjgl.input.Keyboard;

/** Scaled layout and input shared by the lobby and its child editors. */
class LobbyUi extends Gui {
    final TableScreen screen;
    final Minecraft mc = Minecraft.getMinecraft();
    final FontRenderer font = mc.fontRenderer;
    int mx, my;
    private String tip;
    private Menu menu;

    LobbyUi(TableScreen screen) { this.screen = screen; }

    void begin(int x, int y) {
        mx = menu == null ? x : -1;
        my = menu == null ? y : -1;
        tip = null;
    }

    boolean over(int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    void hint(String text) { tip = text; }

    void text(String label, int x, int y, int space, int color) {
        if (space <= 0) return;
        if (font.getStringWidth(label) > space) {
            if (over(x, y - 3, space, 15)) hint(label);
            if (space < font.getStringWidth("…")) return;
            label = font.trimStringToWidth(label, space - font.getStringWidth("…")) + "…";
        }
        font.drawString(label, x, y, color, color != INK && color != Style.DISABLED.caption);
    }

    void large(String label, int x, int y, int color) {
        GlStateManager.pushMatrix();
        GlStateManager.translate(x, y, 0);
        GlStateManager.scale(2, 2, 1);
        font.drawStringWithShadow(label, 0, 0, color);
        GlStateManager.popMatrix();
    }

    void control(int x, int y, int w, int h, String label, Style style, Runnable click) {
        boolean hover = click != null && menu == null && screen.target(x, style == Style.SELECTED ? y - 2 : y, w, h, click);
        Style face = click != null || style == Style.SELECTED ? style : style == Style.DOWN ? Style.DOWN_DISABLED : Style.DISABLED;
        MahjongUi.button(x, y, w, h, "", face, hover);
        text(label, x + Math.max(4, (w - font.getStringWidth(label)) / 2), faceCenter(y, h, face), w - 8, face.caption);
        if (font.getStringWidth(label) > w - 8 && over(x, style == Style.SELECTED ? y - 2 : y, w, h)) hint(label);
    }

    void arrow(int x, int y, int w, Icon icon, Runnable click) {
        boolean hover = click != null && menu == null && screen.target(x, y, w, 20, click);
        iconButton(x, y, w, 20, icon, click == null ? Style.DISABLED : Style.TILE, hover);
    }

    void link(int x, int y, int w, String label, Runnable click) {
        row(x, y, w, label, "", null, Icon.RIGHT, click);
    }

    void row(int x, int y, int w, String label, String value, Boolean checked, Icon icon, Runnable click) {
        boolean hover = click != null && menu == null && screen.target(x, y, w, 22, click);
        if (hover) drawRect(x + 1, y, x + w - 1, y + 22, HOVER);
        int color = click == null ? DISABLED : hover ? IVORY : MUTED;
        if (checked != null) {
            text(label, x + 8, y + 7, w - 34, click == null ? DISABLED : IVORY);
            checkbox(x + w - 18, y + 6, checked, click != null);
            return;
        }
        if (icon == Icon.DROP && anchored(x, y)) icon = Icon.UP;
        if (icon != null) icon.draw(x + w - 8 - icon.width, y + (22 - icon.height) / 2, color);
        int right = x + w - 8 - (icon == null ? 0 : icon.width + 5);
        int span = Math.min(font.getStringWidth(value), w / 2);
        text(label, x + 8, y + 7, right - x - span - (span == 0 ? 8 : 16), click == null ? DISABLED : IVORY);
        text(value, right - span, y + 7, span, color);
        if (over(x, y, w, 22) && font.getStringWidth(value) > span) hint(value);
    }

    record Choice(String label, Runnable action, boolean current, String hint) {
        Choice(String label, Runnable action) { this(label, action, false, null); }
        Choice(String label, Runnable action, boolean current) { this(label, action, current, null); }
    }

    private boolean anchored(int x, int y) { return menu != null && menu.anchorX == x && menu.anchorY == y; }

    void dropdown(int x, int y, int w, int h, String label, List<Choice> choices) {
        boolean hover = menu == null && screen.target(x, y, w, h, () -> openMenu(x, y, w, h, choices));
        MahjongUi.button(x, y, w, h, "", Style.TILE, hover);
        int caption = faceCenter(y, h, Style.TILE);
        text(label, x + 8, caption, w - 29, INK);
        (anchored(x, y) ? Icon.UP : Icon.DROP).draw(x + w - 17, caption + 2, INK);
    }

    void openMenu(int x, int y, int w, int h, List<Choice> choices) {
        if (choices.isEmpty()) return;
        int size = Math.min(screen.width - 16, Math.max(w, choices.stream().mapToInt(c -> font.getStringWidth(c.label())).max().orElse(0) + 34));
        int below = screen.height - y - h - 6;
        int above = y - 6;
        int rows = Math.min(choices.size(), Math.max(1, (Math.max(above, below) - 6) / 21));
        int height = rows * 21 + 6;
        menu = new Menu(Math.clamp(x + w - size, 8, screen.width - size - 8),
            below >= height ? y + h + 2 : y - height - 2, size, rows, choices, x, y);
        screen.clearTargets();
    }

    private static final class Menu {
        final int x, y, width, rows, anchorX, anchorY;
        final List<Choice> items;
        int first, selected;
        Menu(int x, int y, int width, int rows, List<Choice> items, int anchorX, int anchorY) {
            this.anchorX = anchorX;
            this.anchorY = anchorY;
            this.x = x;
            this.y = y;
            this.width = width;
            this.rows = rows;
            this.items = items;
            for (int i = 0; i < items.size(); i++) if (items.get(i).current()) selected = i;
            first = Math.max(0, selected - rows + 1);
        }
    }

    void finish(int mouseX, int mouseY) {
        if (menu != null) {
            screen.clearTargets();
            mx = mouseX;
            my = mouseY;
            tip = null;
            var m = menu;
            menuSurface(m.x, m.y, m.width, m.rows * 21 + 6);
            int rowWidth = m.width - 6 - (m.rows < m.items.size() ? 6 : 0);
            for (int i = 0; i < m.rows; i++) {
                int index = m.first + i;
                int y = m.y + 3 + i * 21;
                var item = m.items.get(index);
                boolean hover = screen.target(m.x + 3, y, rowWidth, 21, () -> select(item));
                boolean focused = m.selected == index && !over(m.x, m.y, m.width, m.rows * 21 + 6);
                if (item.action() != null && (hover || focused)) drawRect(m.x + 3, y, m.x + 3 + rowWidth, y + 21, HOVER);
                else drawRect(m.x + 7, y + 20, m.x + rowWidth - 1, y + 21, INPUT);
                if (focused) outline(m.x + 3, y, rowWidth, 21, BRASS);
                text(item.label(), m.x + 8, y + 6, rowWidth - 22, item.action() == null ? DISABLED : IVORY);
                if (item.current()) Icon.CHECK.draw(m.x + rowWidth - 11, y + 7, GOLD);
                if (over(m.x + 3, y, rowWidth, 21) && item.hint() != null) hint(item.hint());
            }
            scrollThumb(m.x + m.width - 5, m.y + 3, m.rows * 21, m.first, m.rows, m.items.size());
            screen.backdropTarget(0, 0, screen.width, screen.height, this::dismiss);
        }
        if (tip != null) screen.drawHoveringText(font.listFormattedStringToWidth(tip, Math.min(220, screen.width / 2)), mx, my);
    }

    private void select(Choice choice) {
        if (choice.action() == null) return;
        dismiss();
        choice.action().run();
    }

    void dismiss() {
        menu = null;
        screen.clearTargets();
    }

    boolean menuOpen() { return menu != null; }

    boolean menuKey(int key) {
        if (menu == null) return false;
        switch (key) {
            case Keyboard.KEY_ESCAPE -> dismiss();
            case Keyboard.KEY_RETURN, Keyboard.KEY_NUMPADENTER -> select(menu.items.get(menu.selected));
            case Keyboard.KEY_UP, Keyboard.KEY_DOWN -> {
                menu.selected = Math.floorMod(menu.selected + (key == Keyboard.KEY_UP ? -1 : 1), menu.items.size());
                menu.first = Math.clamp(menu.first, menu.selected - menu.rows + 1, menu.selected);
            }
        }
        return true;
    }

    void scrollMenu(int delta) {
        menu.first = Math.clamp(menu.first + delta, 0, menu.items.size() - menu.rows);
        menu.selected = Math.clamp(menu.selected, menu.first, menu.first + menu.rows - 1);
        screen.clearTargets();
    }

    GuiTextField number(String value, int width, int digits, boolean signed) {
        var field = new GuiTextField(0, font, 0, 0, width, 20);
        field.setMaxStringLength(digits);
        field.setValidator(s -> s.matches(signed ? "-?[0-9]*" : "[0-9]*"));
        field.setText(value);
        return field;
    }

    static int integer(GuiTextField field) {
        try { return Integer.parseInt(field.getText()); }
        catch (NumberFormatException ignored) { return Integer.MIN_VALUE; }
    }

    void field(GuiTextField field, int x, int y, boolean valid) {
        field.x = x;
        field.y = y;
        field.setTextColor(valid ? IVORY : NEGATIVE);
        field.setDisabledTextColour(DISABLED);
        editBox(field);
    }
}
