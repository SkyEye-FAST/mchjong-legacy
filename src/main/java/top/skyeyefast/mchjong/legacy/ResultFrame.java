package top.skyeyefast.mchjong.legacy;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.resources.I18n;

/**
 * Where an expanded settlement goes, for every variant and in replays: one wooden panel over the table, the page tabs
 * at its top left in the toolbar's row, the settlement in the middle, and along its foot the button back to the table
 * at the left and the primary action at the right. The point changes keep this layout without the panel.
 */
record ResultFrame(int width, int height, int toolbarLeft, boolean stackedTabs) {
    /** From the window edge to the panel, and from the window edge to the content inside its wooden frame. */
    static final int PANEL_MARGIN = 4, CONTENT = 16;
    private static final int CAPTION_PADDING = 8;

    record Rect(int left, int top, int width, int height) {
        int right() { return left + width; }
        int bottom() { return top + height; }
    }

    record Footer(Rect table, Rect calculator, Rect drawer, Rect primary) {}

    static List<TableResults.Page> pages(TableResultState state, boolean standings) {
        var pages = new ArrayList<TableResults.Page>();
        pages.add(TableResults.Page.HAND);
        pages.add(TableResults.Page.POINTS);
        if (state.washizu() != null) pages.add(TableResults.Page.STAKES);
        if (standings) pages.add(TableResults.Page.MATCH);
        if (!state.payments().isEmpty()) pages.add(TableResults.Page.PAYMENTS);
        return pages;
    }

    /** The tabs move below the toolbar when even their compact labels would be lost beside it. */
    static ResultFrame of(FontRenderer font, int width, int height, int toolbarLeft, List<TableResults.Page> pages) {
        var frame = new ResultFrame(width, height, toolbarLeft, false);
        int span = frame.tabWidth(font, pages);
        for (var page : pages)
            if (page != TableResults.Page.PAYMENTS && font.getStringWidth(shortTabLabel(page)) + CAPTION_PADDING > span)
                return new ResultFrame(width, height, frame.right() + 4, true);
        return frame;
    }

    int left() { return CONTENT; }
    int right() { return width - CONTENT; }
    int top() { return CONTENT; }
    /** Leaves room for the selected tile to lift. */
    int tabTop() { return top() + (stackedTabs ? 24 : 2); }
    int tabHeight() { return stackedTabs ? 16 : 20; }

    static String tabLabel(TableResults.Page page) { return I18n.format("ui.mchjong.result_page." + page.ordinal()); }

    private static String shortTabLabel(TableResults.Page page) {
        return page == TableResults.Page.PAYMENTS ? tabLabel(page) : I18n.format("ui.mchjong.result_page." + page.ordinal() + ".short");
    }

    /** The label that fits a tab of this frame. */
    static String tabLabel(FontRenderer font, TableResults.Page page, int tabWidth) {
        return font.getStringWidth(tabLabel(page)) + CAPTION_PADDING <= tabWidth ? tabLabel(page) : shortTabLabel(page);
    }

    /** The page tabs share one width, fitted to the captions and limited by the toolbar. */
    int tabWidth(FontRenderer font, List<TableResults.Page> pages) {
        int widest = 0;
        for (var page : pages) widest = Math.max(widest, font.getStringWidth(tabLabel(page)));
        int available = toolbarLeft - 4 - left() - (pages.size() - 1) * 5;
        return Math.max(1, Math.min(widest + CAPTION_PADDING + 2, available / pages.size()));
    }

    int tabX(int index, int tabWidth) { return left() + index * (tabWidth + 5); }

    int footer() { return height - CONTENT - 20; }

    /** The settlement between the tabs and the foot. */
    Rect body() {
        int top = tabTop() + tabHeight() + (stackedTabs ? 4 : 8);
        return new Rect(left(), top, right() - left(), footer() - (stackedTabs ? 6 : 8) - top);
    }

    /** Reserve a share of the footer for every visible action before widening the primary button. */
    Footer buttons(int calculatorWidth, int drawerWidth) {
        int count = 2 + (calculatorWidth > 0 ? 1 : 0) + (drawerWidth > 0 ? 1 : 0), gap = 6;
        int available = right() - left() - (count - 1) * gap, share = available / count;
        int tableWidth = Math.min(100, share);
        drawerWidth = Math.min(drawerWidth, share);
        int primaryWidth = Math.min(Math.min(170, (right() - left()) / 2),
            Math.max(share, available - tableWidth - drawerWidth - calculatorWidth));
        calculatorWidth = Math.min(calculatorWidth, available - tableWidth - drawerWidth - primaryWidth);
        var table = new Rect(left(), footer(), tableWidth, 20);
        var calculator = calculatorWidth == 0 ? null : new Rect(table.right() + gap, footer(), calculatorWidth, 20);
        var primary = new Rect(right() - primaryWidth, footer(), primaryWidth, 20);
        int from = calculator == null ? table.right() : calculator.right();
        var drawer = drawerWidth == 0 ? null : new Rect((from + primary.left() - drawerWidth) / 2, footer(), drawerWidth, 20);
        return new Footer(table, calculator, drawer, primary);
    }

    static int calculatorWidth(FontRenderer font) { return font.getStringWidth(I18n.format("calculator.mchjong.open")) + 20; }

    /** The panel behind everything above. The point changes instead lie over the table, set back by a light shade. */
    static void paint(TableResults.Page page, int width, int height) {
        if (page == TableResults.Page.POINTS) Gui.drawRect(0, 0, width, height, 0x50000000);
        else MahjongUi.panel(PANEL_MARGIN, PANEL_MARGIN, width - 2 * PANEL_MARGIN, height - 2 * PANEL_MARGIN);
    }

    /** Where a frame's buttons go: the table screen's own controls, or the hits of a replay page. */
    interface Buttons {
        void button(int x, int y, int width, int height, String text, MahjongUi.Style style, Runnable click);

        default void button(Rect at, String text, MahjongUi.Style style, Runnable click) {
            button(at.left(), at.top(), at.width(), at.height(), text, style, click);
        }
    }

    void tabs(FontRenderer font, List<TableResults.Page> pages, TableResults.Page current, Buttons buttons,
              java.util.function.Consumer<TableResults.Page> select) {
        int span = tabWidth(font, pages);
        for (int i = 0; i < pages.size(); i++) {
            var page = pages.get(i);
            buttons.button(tabX(i, span), tabTop(), span, tabHeight(), tabLabel(font, page, span),
                page == current ? MahjongUi.Style.SELECTED : MahjongUi.Style.DOWN, () -> select.accept(page));
        }
    }
}
