package top.skyeyefast.mchjong.legacy;

import static top.skyeyefast.mchjong.legacy.MahjongUi.*;
import static net.minecraft.client.resources.I18n.format;

import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.client.renderer.GlStateManager;
import org.lwjgl.input.Keyboard;

/** Scaled layout and input shared by the lobby and its child editors. */
class LobbyUi extends Gui {
    static final int MUTED = 0xffb4c9bd, POSITIVE = 0xff97e4a2;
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
            label = font.trimStringToWidth(label, Math.max(0, space - font.getStringWidth("..."))) + "...";
        }
        font.drawString(label, x, y, color);
    }

    void large(String label, int x, int y, int color) {
        GlStateManager.pushMatrix();
        GlStateManager.translate(x, y, 0);
        GlStateManager.scale(2, 2, 1);
        font.drawString(label, 0, 0, color);
        GlStateManager.popMatrix();
    }

    void control(int x, int y, int w, int h, String label, Style style, Runnable click) {
        boolean hover = click != null && menu == null && screen.target(x, y, w, h, click);
        MahjongUi.button(x, y, w, h, "", click == null ? Style.DISABLED : style, hover);
        int offset = style == Style.SELECTED && click != null ? 2 : 0;
        int space = w - 10;
        text(label, x + Math.max(5, (w - font.getStringWidth(label)) / 2), y + (h - 11) / 2 - offset,
            space, click == null ? Style.DISABLED.caption : style.caption);
    }

    void row(int x, int y, int w, String label, String value, Runnable click) {
        boolean hover = click != null && menu == null && screen.target(x, y, w, 22, click);
        if (hover) drawRect(x + 1, y, x + w - 1, y + 22, 0x28ffffff);
        int right = x + w - 9;
        int span = Math.min(font.getStringWidth(value), w / 2);
        text(label, x + 8, y + 7, w - span - 23, click == null ? MUTED : IVORY);
        text(value, right - span, y + 7, span, MUTED);
        if (over(x, y, w, 22) && font.getStringWidth(value) > span) hint(value);
    }

    record Choice(String label, Runnable action) {}

    void dropdown(int x, int y, int w, int h, String label, List<Choice> choices) {
        boolean hover = menu == null && screen.target(x, y, w, h, () -> openMenu(x, y, w, h, choices));
        MahjongUi.button(x, y, w, h, "", Style.TILE, hover);
        text(label, x + 8, y + (h - 11) / 2, w - 29, INK);
        for (int i = 0; i < 5; i++) {
            int line = y + h / 2 - 4 + (menu != null && menu.anchorY == y ? 4 - i : i);
            drawRect(x + w - 18 + i, line, x + w - 9 - i, line + 1, INK);
        }
    }

    void openMenu(int x, int y, int w, int h, List<Choice> choices) {
        int size = Math.min(screen.width - 16, Math.max(w, choices.stream().mapToInt(c -> font.getStringWidth(c.label())).max().orElse(0) + 20));
        int below = screen.height - y - h - 6;
        int above = y - 6;
        int rows = Math.min(choices.size(), Math.max(1, (Math.max(above, below) - 6) / 21));
        int height = rows * 21 + 6;
        menu = new Menu(Math.clamp(x + w - size, 8, screen.width - size - 8),
            below >= height ? y + h : y - height, size, rows, choices, y);
        screen.clearTargets();
    }

    private static final class Menu {
        final int x, y, width, rows, anchorY;
        final List<Choice> items;
        int first, selected;
        Menu(int x, int y, int width, int rows, List<Choice> items, int anchorY) {
            this.anchorY = anchorY;
            this.x = x;
            this.y = y;
            this.width = width;
            this.rows = rows;
            this.items = items;
        }
    }

    void finish(int mouseX, int mouseY) {
        if (menu != null) {
            screen.clearTargets();
            mx = mouseX;
            my = mouseY;
            tip = null;
            var m = menu;
            groove(m.x, m.y, m.width, m.rows * 21 + 6, false, false);
            for (int i = 0; i < m.rows; i++) {
                int index = m.first + i;
                int y = m.y + 3 + i * 21;
                var item = m.items.get(index);
                boolean hover = screen.target(m.x + 3, y, m.width - 6, 21, () -> select(item));
                if (hover || m.selected == index && !over(m.x, m.y, m.width, m.rows * 21 + 6))
                    drawRect(m.x + 3, y, m.x + m.width - 3, y + 21, 0xff275f52);
                text(item.label(), m.x + 8, y + 6, m.width - 16, item.action() == null ? MUTED : IVORY);
            }
            if (m.rows < m.items.size()) {
                int y = m.y + 3 + m.first * m.rows * 21 / m.items.size();
                drawRect(m.x + m.width - 4, y, m.x + m.width - 2, y + 21 * m.rows * m.rows / m.items.size(), GOLD);
            }
            screen.target(0, 0, screen.width, screen.height, this::dismiss);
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
        field.setTextColor(valid ? IVORY : 0xffff7777);
        field.drawTextBox();
    }
}
