package top.skyeyefast.mchjong.legacy.compat;

import top.skyeyefast.mchjong.legacy.GuideTable;
import vazkii.patchouli.api.IComponentRenderContext;
import vazkii.patchouli.api.ICustomComponent;
import vazkii.patchouli.api.VariableHolder;

/** A Patchouli page of handbook tables, which the author keeps within one page. */
public final class HandbookTable implements ICustomComponent {
    private static final int LEFT = 4, TOP = 4, WIDTH = 108, GAP = 6;

    @VariableHolder public String text;
    private transient GuideTable table;

    @Override public void build(int x, int y, int pageNum) {}

    @Override public void onDisplayed(IComponentRenderContext context) {
        var font = context.getFont();
        boolean unicode = font.getUnicodeFlag();
        font.setUnicodeFlag(true);
        table = GuideTable.layout(text, font, WIDTH, GAP);
        font.setUnicodeFlag(unicode);
    }

    @Override public void render(IComponentRenderContext context, float ticks, int mouseX, int mouseY) {
        var font = context.getFont();
        boolean unicode = font.getUnicodeFlag();
        font.setUnicodeFlag(true);
        table.draw(font, LEFT, TOP, WIDTH, context.getHeaderColor(), context.getTextColor(), false);
        font.setUnicodeFlag(unicode);
    }

    /** The occupied height after layout. */
    public int height() { return TOP + table.height(); }
}
