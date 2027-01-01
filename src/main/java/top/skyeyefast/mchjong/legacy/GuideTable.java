package top.skyeyefast.mchjong.legacy;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.Gui;
import net.minecraft.util.text.TextFormatting;

/**
 * Tables of the handbook read from one text. Blank lines separate tables. In each table a line is a row, {@code |}
 * separates cells, {@code $(br)} breaks a line inside a cell, the first row is the header and a leading line without
 * {@code |} is the caption. Column widths follow the cell text and long cells wrap.
 */
public record GuideTable(List<Block> blocks) {
    private static final int LINE_HEIGHT = 10, PADDING = 1, BLOCK_GAP = 6;

    public record Row(List<List<String>> cells, int height) {}
    public record Block(String caption, List<Row> rows, int[] widths, int gap) {
        int captionHeight() { return caption == null ? 0 : LINE_HEIGHT + PADDING; }
        int height() { return captionHeight() + rows.stream().mapToInt(Row::height).sum(); }
        int width() {
            int width = gap * (widths.length - 1);
            for (int column : widths) width += column;
            return width;
        }
    }

    public static GuideTable layout(String text, FontRenderer font, int width, int gap) {
        var blocks = new ArrayList<Block>();
        for (String block : text.strip().split("\n\\s*\n")) blocks.add(block(block, font, width, gap));
        return new GuideTable(List.copyOf(blocks));
    }

    private static Block block(String text, FontRenderer font, int width, int gap) {
        var lines = new ArrayList<>(text.lines().toList());
        String caption = lines.getFirst().contains("|") ? null : TextFormatting.BOLD + lines.removeFirst().strip();
        var cells = new ArrayList<List<String[]>>();
        int columns = 1;
        for (String line : lines) {
            var row = new ArrayList<String[]>();
            for (String cell : line.split("\\|", -1)) row.add(cell.strip().split("\\$\\(br\\)"));
            columns = Math.max(columns, row.size());
            cells.add(row);
        }
        int[] natural = new int[columns];
        for (int r = 0; r < cells.size(); r++)
            for (int c = 0; c < cells.get(r).size(); c++)
                for (String line : cells.get(r).get(c)) natural[c] = Math.max(natural[c], font.getStringWidth(cell(line, r == 0)));
        int[] widths = share(natural, width - gap * (columns - 1));
        var rows = new ArrayList<Row>();
        for (int r = 0; r < cells.size(); r++) {
            var row = new ArrayList<List<String>>();
            for (int c = 0; c < columns; c++) {
                var wrapped = new ArrayList<String>();
                if (c < cells.get(r).size()) for (String line : cells.get(r).get(c))
                    wrapped.addAll(font.listFormattedStringToWidth(cell(line, r == 0), Math.max(12, widths[c])));
                row.add(wrapped);
            }
            rows.add(new Row(row, row.stream().mapToInt(List::size).max().orElse(0) * LINE_HEIGHT + PADDING * 2));
        }
        return new Block(caption, List.copyOf(rows), widths, gap);
    }

    private static String cell(String text, boolean header) { return header ? TextFormatting.BOLD + text : text; }

    /** Gives narrow columns their natural width and splits the rest evenly among the wide ones. */
    static int[] share(int[] natural, int available) {
        int[] widths = new int[natural.length];
        boolean[] fixed = new boolean[natural.length];
        int open = natural.length;
        boolean changed = true;
        while (changed && open > 0) {
            changed = false;
            int each = available / open;
            for (int c = 0; c < natural.length; c++) {
                if (!fixed[c] && natural[c] <= each) {
                    widths[c] = natural[c];
                    fixed[c] = true;
                    available -= natural[c];
                    open--;
                    changed = true;
                }
            }
        }
        for (int c = 0; c < natural.length; c++) if (!fixed[c]) widths[c] = available / open;
        return widths;
    }

    /** The occupied height. */
    public int height() {
        return blocks.stream().mapToInt(Block::height).sum() + BLOCK_GAP * Math.max(0, blocks.size() - 1);
    }

    /** Divides the tables among pages of {@code limit} pixels; a table that goes on repeats its caption and header. */
    public List<GuideTable> pages(int limit) {
        var pages = new ArrayList<GuideTable>();
        var page = new ArrayList<Block>();
        int used = 0;
        for (var block : blocks) {
            var rows = new ArrayList<Row>();
            int head = block.captionHeight() + (block.rows.isEmpty() ? 0 : block.rows.getFirst().height), start = used == 0 ? 0 : used + BLOCK_GAP;
            int height = start + block.captionHeight();
            for (int r = 0; r < block.rows.size(); r++) {
                var row = block.rows.get(r);
                // A header never stands alone at the bottom.
                int needed = row.height + (r == 0 && block.rows.size() > 1 ? block.rows.get(1).height : 0);
                if (height + needed > limit && (r == 0 ? !page.isEmpty() : rows.size() > 1)) {
                    if (r > 0) page.add(new Block(block.caption, List.copyOf(rows), block.widths, block.gap));
                    pages.add(new GuideTable(List.copyOf(page)));
                    page.clear();
                    rows.clear();
                    height = r == 0 ? block.captionHeight() : head;
                    if (r > 0) rows.add(block.rows.getFirst());
                }
                rows.add(row);
                height += row.height;
            }
            page.add(new Block(block.caption, List.copyOf(rows), block.widths, block.gap));
            used = height;
        }
        pages.add(new GuideTable(List.copyOf(page)));
        return List.copyOf(pages);
    }

    /** Draws the tables with their text in {@code ink} and captions in {@code heading}. */
    public void draw(FontRenderer font, int left, int top, int width, int heading, int ink, boolean shadow) {
        int y = top;
        for (var block : blocks) {
            if (block.caption != null) {
                font.drawString(block.caption, left, y, heading, shadow);
                y += block.captionHeight();
            }
            for (int r = 0; r < block.rows.size(); r++) {
                var row = block.rows.get(r);
                int x = left;
                for (int c = 0; c < block.widths.length; c++) {
                    var lines = row.cells.get(c);
                    for (int i = 0; i < lines.size(); i++)
                        font.drawString(lines.get(i), x, y + PADDING + i * LINE_HEIGHT, ink, shadow);
                    x += block.widths[c] + block.gap;
                }
                y += row.height;
                Gui.drawRect(left, y - 1, left + width, y, r == 0 ? 0xaa4c686b : 0x554c686b);
            }
            y += BLOCK_GAP;
        }
    }

    /** The width the widest table needs. */
    public int width() { return blocks.stream().mapToInt(Block::width).max().orElse(0); }
}
