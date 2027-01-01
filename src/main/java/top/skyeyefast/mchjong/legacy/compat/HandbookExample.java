package top.skyeyefast.mchjong.legacy.compat;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.resources.I18n;
import net.minecraft.util.text.TextFormatting;
import top.skyeyefast.mchjong.legacy.TileDiagram;
import vazkii.patchouli.api.IComponentRenderContext;
import vazkii.patchouli.api.ICustomComponent;
import vazkii.patchouli.api.VariableHolder;

/** Two facing Patchouli pages share one explanation and its row of tiles. */
public final class HandbookExample implements ICustomComponent {
    private static final int TEXT_WIDTH = 108, TILE_WIDTH = 100;

    @VariableHolder public String text, tiles, face;
    private transient TileDiagram diagram;
    private transient int side;
    private transient List<String> lines = List.of();

    @Override public void build(int x, int y, int pageNum) {
        side = pageNum % 2;
        diagram = TileDiagram.parse(tiles, face);
    }

    @Override public void onDisplayed(IComponentRenderContext context) {
        String plain = text.replace("$(br2)", "\n\n").replace("$(br)", "\n").replace("$(li)", "\n• ")
            .replaceAll("\\$\\([^)]*\\)", "").strip();
        int heading = plain.indexOf('\n');
        if (heading > 0) plain = TextFormatting.BOLD + plain.substring(0, heading) + TextFormatting.RESET + plain.substring(heading);
        var font = context.getFont();
        boolean unicode = font.getUnicodeFlag();
        font.setUnicodeFlag(true);
        lines = new ArrayList<>(font.listFormattedStringToWidth(plain, TEXT_WIDTH));
        font.setUnicodeFlag(unicode);
        for (int i = 1; i < lines.size(); i++) {
            // A closing mark never begins a line.
            String current = TextFormatting.getTextWithoutFormattingCodes(lines.get(i)), previous = lines.get(i - 1);
            if (current != null && current.matches("[。，、！？：；）】」』]+") && !previous.isBlank()) {
                int last = previous.offsetByCodePoints(previous.length(), -1);
                lines.set(i - 1, previous.substring(0, last));
                lines.set(i, previous.substring(last) + current);
            }
        }
    }

    @Override public void render(IComponentRenderContext context, float ticks, int mouseX, int mouseY) {
        var font = context.getFont();
        boolean unicode = font.getUnicodeFlag();
        font.setUnicodeFlag(true);
        var spread = diagram.spread(TILE_WIDTH);
        boolean wrapped = wrapsTiles(spread);
        int textRows = wrapped ? 7 : 9, leftRows = leftRows(textRows), offset = side == 0 ? 0 : leftRows;
        int count = side == 0 ? leftRows : Math.min(textRows, lines.size() - leftRows);
        for (int row = 0; row < count; row++) font.drawString(lines.get(offset + row), 4, 4 + row * 10, context.getTextColor());
        if (spread.across() || side == 1) {
            int start = side == 0 ? 0 : spread.split(), end = side == 0 ? spread.split() : diagram.parts().size();
            int captionY = wrapped ? 79 : 99, y = wrapped ? 100 : 122;
            Gui.drawRect(8, captionY - 3, 108, captionY - 2, 0x554c686b);
            font.drawString(I18n.format("rules.mchjong.example"), 8, captionY, context.getHeaderColor());
            while (start < end) {
                int rowEnd = diagram.rowEnd(start, end, spread.tileWidth(), TILE_WIDTH);
                diagram.draw(8 + (TILE_WIDTH - diagram.width(start, rowEnd, spread.tileWidth())) / 2, y, spread.tileWidth(), start, rowEnd);
                start = rowEnd;
                y += 30;
            }
        }
        font.setUnicodeFlag(unicode);
    }

    private boolean wrapsTiles(TileDiagram.Spread spread) {
        return diagram.width(0, spread.split(), spread.tileWidth()) > TILE_WIDTH
            || diagram.width(spread.split(), diagram.parts().size(), spread.tileWidth()) > TILE_WIDTH;
    }

    private int leftRows(int rows) {
        return lines.size() > rows ? Math.min(rows, (lines.size() + 1) / 2) : lines.size();
    }
}
