package top.skyeyefast.mchjong.legacy;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.resources.I18n;
import net.minecraft.util.text.TextFormatting;
import org.lwjgl.input.Keyboard;
import top.skyeyefast.mchjong.engine.RiichiScoringTable;

/** Interactive close-up viewer for the complete Riichi mahjong scoring chart. */
final class ScoringChartScreen extends GuiScreen {
    private static final int MAX_PANEL_W = 560;
    private static final int WIDE_THRESHOLD = 450;
    private static final int HEADER_H = 16;
    private static final int TAB_H = 18;
    private static final int FOOTER_H = 18;

    private static final int INK = 0xff2b2218;
    private static final int INK_RED = 0xffb22c24;
    private static final int INK_MUTED = 0xff5a4a3a;
    private static final int INK_FAINT = 0xff9a8e7a;
    private static final int INK_HEADER = 0xfff5eedc;
    private static final int NONDEALER_BG = 0xff235347;
    private static final int DEALER_BG = 0xff9e2a22;
    private static final int SUBHEAD_BG = 0xffe0d6be;
    private static final int ALT_ROW_BG = 0xffe6ddca;
    private static final int MANGAN_BG = 0xfff3dfd8;
    private static final int KIRIAGE_BG = 0xfff6ecc9;
    private static final int LIMIT_HEAD_BG = 0xffe8d2c6;
    private static final int GRID_COLOR = 0xff8b7d65;
    private static final int BORDER_COLOR = 0xff3a2f22;

    private record CellBox(int x, int y, int w, int h, List<String> tooltip) {
        boolean contains(int mx, int my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    private final List<CellBox> hitBoxes = new ArrayList<>();
    private boolean kiriageMangan;
    private int compactTab;
    private boolean wide;
    private int panelX, panelY, panelW, panelH;
    private int sheetX, sheetY, sheetW, sheetH;

    static void open() {
        Minecraft.getMinecraft().displayGuiScreen(new ScoringChartScreen());
    }

    @Override public boolean doesGuiPauseGame() { return false; }

    @Override public void initGui() {
        buttonList.clear();
        panelW = Math.min(MAX_PANEL_W, width - 24);
        panelH = Math.min(340, height - 24);
        panelX = (width - panelW) / 2;
        panelY = (height - panelH) / 2;
        wide = panelW >= WIDE_THRESHOLD;

        int innerX = panelX + 8;
        int innerW = panelW - 16;
        int headerY = panelY + 8;
        String toggleLabel = I18n.format("chart.mchjong.kiriage_toggle");
        int toggleW = Math.min(innerW / 2, fontRenderer.getStringWidth(toggleLabel) + 22);
        addButton(new CheckButton(1, innerX + innerW - toggleW, headerY, toggleW, HEADER_H, toggleLabel, kiriageMangan));

        int contentTop = headerY + HEADER_H + 4;
        if (!wide) {
            int gap = 4;
            int tabW = (innerW - 2 * gap) / 3;
            String[] keys = {"chart.mchjong.nondealer", "chart.mchjong.dealer", "chart.mchjong.limits"};
            for (int i = 0; i < 3; i++) {
                addButton(new MahjongUi.Button(10 + i, innerX + i * (tabW + gap), contentTop, tabW, TAB_H,
                    I18n.format(keys[i]), compactTab == i ? MahjongUi.Style.SELECTED : MahjongUi.Style.DOWN));
            }
            contentTop += TAB_H + 4;
        }

        int footerY = panelY + panelH - 8 - FOOTER_H;
        sheetX = innerX;
        sheetY = contentTop;
        sheetW = innerW;
        sheetH = Math.max(80, footerY - 5 - sheetY);

        int btnW = Math.min(100, (innerW - 6) / 2);
        int btnX = panelX + (panelW - (btnW * 2 + 6)) / 2;
        addButton(new MahjongUi.Button(2, btnX, footerY, btnW, FOOTER_H, I18n.format("gui.done"), MahjongUi.Style.PRIMARY));
        addButton(new MahjongUi.Button(3, btnX + btnW + 6, footerY, btnW, FOOTER_H, I18n.format("rules.mchjong.manual")));
    }

    @Override protected void actionPerformed(GuiButton button) {
        if (button.id == 1) {
            kiriageMangan = !kiriageMangan;
            initGui();
        } else if (button.id == 2) {
            mc.displayGuiScreen(null);
        } else if (button.id == 3) {
            mc.displayGuiScreen(new ManualPage(() -> mc.displayGuiScreen(this), "riichi_points#chart"));
        } else if (button.id >= 10 && button.id <= 12) {
            compactTab = button.id - 10;
            initGui();
        }
    }

    @Override protected void keyTyped(char typedChar, int keyCode) {
        if (keyCode == Keyboard.KEY_ESCAPE) mc.displayGuiScreen(null);
    }

    @Override public void drawScreen(int mx, int my, float partialTicks) {
        drawDefaultBackground();
        MahjongUi.panel(panelX, panelY, panelW, panelH);

        int innerX = panelX + 8;
        int innerW = panelW - 16;
        int headerY = panelY + 8;
        String toggleLabel = I18n.format("chart.mchjong.kiriage_toggle");
        int toggleW = Math.min(innerW / 2, fontRenderer.getStringWidth(toggleLabel) + 22);
        String title = I18n.format("chart.mchjong.title");
        fontRenderer.drawString(fontRenderer.trimStringToWidth(title, innerW - toggleW - 8),
            innerX, headerY + (HEADER_H - fontRenderer.FONT_HEIGHT) / 2, MahjongUi.GOLD);

        MahjongUi.receipt(sheetX, sheetY, sheetW, sheetH);
        hitBoxes.clear();
        if (wide) renderWideSheet();
        else renderCompactSheet();

        super.drawScreen(mx, my, partialTicks);
        for (var box : hitBoxes) {
            if (box.contains(mx, my)) {
                drawHoveringText(box.tooltip, mx, my);
                break;
            }
        }
    }

    private void renderWideSheet() {
        int pad = 5, gap = 6;
        int x = sheetX + pad, y = sheetY + pad, w = sheetW - 2 * pad, h = sheetH - 2 * pad;
        int legendH = 10;
        int limitsH = Math.clamp(h / 5, 32, 42);
        int tablesH = h - limitsH - legendH - 6;
        int tableW = (w - gap) / 2;

        renderHanTable(x, y, tableW, tablesH, false);
        renderHanTable(x + tableW + gap, y, w - tableW - gap, tablesH, true);
        renderLimitStrip(x, y + tablesH + 3, w, limitsH);
        String legend = I18n.format(kiriageMangan ? "chart.mchjong.legend_kiriage" : "chart.mchjong.footnote");
        drawScaledCentered(legend, x + w / 2f, y + h - legendH / 2f, w - 4, legendH - 1, INK_MUTED);
    }

    private void renderCompactSheet() {
        int pad = 4;
        int x = sheetX + pad, y = sheetY + pad, w = sheetW - 2 * pad, h = sheetH - 2 * pad;
        int legendH = 10;
        if (compactTab == 2) renderStackedLimits(x, y, w, h - legendH - 2);
        else renderHanTable(x, y, w, h - legendH - 2, compactTab == 1);
        String legend = I18n.format(kiriageMangan ? "chart.mchjong.legend_kiriage" : "chart.mchjong.footnote");
        drawScaledCentered(legend, x + w / 2f, y + h - legendH / 2f, w - 4, legendH - 1, INK_MUTED);
    }

    private void renderHanTable(int x, int y, int w, int h, boolean dealer) {
        var fuRows = RiichiScoringTable.FU_ROWS;
        int secH = Math.clamp(h / 12, 11, 14);
        int colH = Math.clamp(h / 14, 9, 12);
        int bodyY = y + secH + colH;
        int bodyH = h - secH - colH;
        float rowH = bodyH / (float) fuRows.size();
        int fuW = Math.clamp(w / 9, 20, 32);
        float hanW = (w - fuW) / 4f;

        Gui.drawRect(x, y, x + w, y + secH, dealer ? DEALER_BG : NONDEALER_BG);
        Gui.drawRect(x, y + secH, x + w, bodyY, SUBHEAD_BG);
        drawScaledCentered(I18n.format(dealer ? "chart.mchjong.dealer" : "chart.mchjong.nondealer"),
            x + w / 2f, y + secH / 2f, w - 6, secH - 2, INK_HEADER);
        drawScaledCentered(I18n.format("chart.mchjong.fu"),
            x + fuW / 2f, y + secH + colH / 2f, fuW - 3, colH - 2, INK);
        for (int c = 0; c < 4; c++) {
            drawScaledCentered(I18n.format("chart.mchjong.han", c + 1),
                x + fuW + (c + 0.5f) * hanW, y + secH + colH / 2f, hanW - 4, colH - 2, INK);
        }

        for (int r = 0; r < fuRows.size(); r++) {
            int fu = fuRows.get(r);
            int ry0 = Math.round(bodyY + r * rowH);
            int ry1 = Math.round(bodyY + (r + 1) * rowH);
            int rh = ry1 - ry0;
            if (r % 2 == 1) Gui.drawRect(x, ry0, x + w, ry1, ALT_ROW_BG);
            drawScaledCentered(Integer.toString(fu), x + fuW / 2f, ry0 + rh / 2f, fuW - 3, Math.min(8f, rh - 2f), INK);

            for (int c = 0; c < 4; c++) {
                int cx0 = Math.round(x + fuW + c * hanW);
                int cx1 = Math.round(x + fuW + (c + 1) * hanW);
                int cw = cx1 - cx0;
                var cell = RiichiScoringTable.cell(c + 1, fu, kiriageMangan);
                if (cell.mangan()) {
                    Gui.drawRect(cx0, ry0, cx1, ry1, cell.kiriageCandidate() && kiriageMangan ? KIRIAGE_BG : MANGAN_BG);
                } else if (cell.kiriageCandidate()) {
                    Gui.drawRect(cx0, ry0, cx1, ry1, KIRIAGE_BG);
                }
                float centerX = cx0 + cw / 2f;
                boolean stacked = rh >= 13;
                if (cell.mangan()) {
                    String ron = Integer.toString(dealer ? cell.dealerRon() : cell.childRon());
                    String tsumo = dealer
                        ? I18n.format("chart.mchjong.dealer_tsumo", cell.dealerTsumoEach())
                        : cell.childTsumoChild() + "/" + cell.childTsumoDealer();
                    if (stacked) {
                        drawScaledCentered(I18n.format("chart.mchjong.mangan"), centerX, ry0 + rh * 0.32f, cw - 3, rh * 0.44f, INK_RED);
                        drawScaledCentered(ron + " (" + tsumo + ")", centerX, ry0 + rh * 0.72f, cw - 3, rh * 0.36f, INK_MUTED);
                    } else {
                        drawScaledCentered(I18n.format("chart.mchjong.mangan"), centerX, ry0 + rh / 2f, cw - 3, rh - 2f, INK_RED);
                    }
                } else if (!cell.ronAllowed() && !cell.tsumoAllowed()) {
                    drawScaledCentered("-", centerX, ry0 + rh / 2f, cw - 3, Math.min(8f, rh - 2f), INK_FAINT);
                } else {
                    String ron = cell.ronAllowed()
                        ? (dealer ? cell.dealerRon() : cell.childRon()) + (cell.kiriageCandidate() ? "*" : "")
                        : "-";
                    String tsumo = cell.tsumoAllowed()
                        ? (dealer ? I18n.format("chart.mchjong.dealer_tsumo", cell.dealerTsumoEach())
                            : cell.childTsumoChild() + "/" + cell.childTsumoDealer())
                        : "-";
                    if (stacked) {
                        drawScaledCentered(ron, centerX, ry0 + rh * 0.33f, cw - 3, rh * 0.45f,
                            cell.ronAllowed() ? (cell.kiriageCandidate() ? INK_RED : INK) : INK_FAINT);
                        drawScaledCentered(tsumo, centerX, ry0 + rh * 0.73f, cw - 3, rh * 0.36f,
                            cell.tsumoAllowed() ? INK_MUTED : INK_FAINT);
                    } else {
                        drawScaledCentered(ron + " / " + tsumo, centerX, ry0 + rh / 2f, cw - 3, Math.min(8f, rh - 2f),
                            cell.kiriageCandidate() ? INK_RED : INK);
                    }
                }
                hitBoxes.add(new CellBox(cx0, ry0, cw, rh, buildTooltip(cell, dealer)));
            }
            if (r > 0) Gui.drawRect(x, ry0, x + w, ry0 + 1, GRID_COLOR);
        }

        Gui.drawRect(x, y + secH, x + w, y + secH + 1, BORDER_COLOR);
        Gui.drawRect(x, bodyY, x + w, bodyY + 1, BORDER_COLOR);
        for (int c = 0; c < 4; c++) {
            int vx = Math.round(x + fuW + c * hanW);
            Gui.drawRect(vx, y + secH, vx + 1, y + h, c == 0 ? BORDER_COLOR : GRID_COLOR);
        }
        outline(x, y, w, h, BORDER_COLOR);
    }

    private void renderLimitStrip(int x, int y, int w, int h) {
        var limits = RiichiScoringTable.limits();
        int headH = Math.clamp(h / 2, 16, 20);
        int bodyH = h - headH;
        float colW = w / (float) limits.size();
        Gui.drawRect(x, y, x + w, y + headH, LIMIT_HEAD_BG);
        for (int i = 0; i < limits.size(); i++) {
            var limit = limits.get(i);
            int cx0 = Math.round(x + i * colW);
            int cx1 = Math.round(x + (i + 1) * colW);
            int cw = cx1 - cx0;
            float centerX = cx0 + cw / 2f;
            drawScaledCentered(I18n.format("chart.mchjong." + limit.id()), centerX, y + headH * 0.34f, cw - 4, headH * 0.48f, INK_RED);
            drawScaledCentered(I18n.format(hanRangeKey(limit.id())), centerX, y + headH * 0.76f, cw - 4, headH * 0.36f, INK_MUTED);
            String child = limit.childRon() + " (" + limit.childTsumoChild() + "/" + limit.childTsumoDealer() + ")";
            String dealer = limit.dealerRon() + " (" + I18n.format("chart.mchjong.dealer_tsumo", limit.dealerTsumoEach()) + ")";
            drawScaledCentered(child, centerX, y + headH + bodyH * 0.32f, cw - 4, bodyH * 0.40f, INK);
            drawScaledCentered(dealer, centerX, y + headH + bodyH * 0.74f, cw - 4, bodyH * 0.40f, INK_RED);
            if (i > 0) Gui.drawRect(cx0, y, cx0 + 1, y + h, GRID_COLOR);
            hitBoxes.add(new CellBox(cx0, y, cw, h, buildLimitTooltip(limit)));
        }
        Gui.drawRect(x, y + headH, x + w, y + headH + 1, BORDER_COLOR);
        outline(x, y, w, h, BORDER_COLOR);
    }

    private void renderStackedLimits(int x, int y, int w, int h) {
        var limits = RiichiScoringTable.limits();
        int headH = Math.clamp(h / 7, 14, 18);
        float rowH = (h - headH) / (float) limits.size();
        int c1 = Math.round(w * 0.27f), c2 = Math.round(w * 0.43f), c3 = Math.round(w * 0.72f);
        Gui.drawRect(x, y, x + w, y + headH, NONDEALER_BG);
        drawScaledCentered(I18n.format("chart.mchjong.limits"), x + c1 / 2f, y + headH / 2f, c1 - 4, headH - 3, INK_HEADER);
        drawScaledCentered(I18n.format("chart.mchjong.han_range"), x + (c1 + c2) / 2f, y + headH / 2f, c2 - c1 - 4, headH - 3, INK_HEADER);
        drawScaledCentered(I18n.format("chart.mchjong.nondealer"), x + (c2 + c3) / 2f, y + headH / 2f, c3 - c2 - 4, headH - 3, MahjongUi.GOLD);
        drawScaledCentered(I18n.format("chart.mchjong.dealer"), x + (c3 + w) / 2f, y + headH / 2f, w - c3 - 4, headH - 3, MahjongUi.GOLD);
        for (int r = 0; r < limits.size(); r++) {
            var limit = limits.get(r);
            int ry0 = Math.round(y + headH + r * rowH);
            int ry1 = Math.round(y + headH + (r + 1) * rowH);
            int rh = ry1 - ry0;
            if (r % 2 == 1) Gui.drawRect(x, ry0, x + w, ry1, ALT_ROW_BG);
            if (r > 0) Gui.drawRect(x, ry0, x + w, ry0 + 1, GRID_COLOR);
            drawScaledCentered(I18n.format("chart.mchjong." + limit.id()), x + c1 / 2f, ry0 + rh / 2f, c1 - 6, Math.min(9f, rh - 4f), INK_RED);
            drawScaledCentered(I18n.format(hanRangeKey(limit.id())), x + (c1 + c2) / 2f, ry0 + rh / 2f, c2 - c1 - 4, Math.min(8f, rh - 4f), INK_MUTED);
            String child = limit.childRon() + " (" + limit.childTsumoChild() + "/" + limit.childTsumoDealer() + ")";
            String dealer = limit.dealerRon() + " (" + I18n.format("chart.mchjong.dealer_tsumo", limit.dealerTsumoEach()) + ")";
            drawScaledCentered(child, x + (c2 + c3) / 2f, ry0 + rh / 2f, c3 - c2 - 4, Math.min(8f, rh - 4f), INK);
            drawScaledCentered(dealer, x + (c3 + w) / 2f, ry0 + rh / 2f, w - c3 - 4, Math.min(8f, rh - 4f), INK_RED);
            hitBoxes.add(new CellBox(x, ry0, w, rh, buildLimitTooltip(limit)));
        }
        for (int vx : new int[]{x + c1, x + c2, x + c3}) Gui.drawRect(vx, y, vx + 1, y + h, GRID_COLOR);
        outline(x, y, w, h, BORDER_COLOR);
    }

    private static List<String> buildTooltip(RiichiScoringTable.Cell cell, boolean dealer) {
        var lines = new ArrayList<String>();
        String role = I18n.format(dealer ? "chart.mchjong.dealer" : "chart.mchjong.nondealer");
        lines.add(TextFormatting.GOLD + I18n.format("chart.mchjong.tooltip.header", role, cell.han(), cell.fu()));
        if (!cell.ronAllowed() && !cell.tsumoAllowed()) {
            lines.add(TextFormatting.GRAY + I18n.format("chart.mchjong.tooltip.impossible"));
            return lines;
        }
        if (cell.mangan()) lines.add(TextFormatting.RED + I18n.format("chart.mchjong.tooltip.mangan_note"));
        if (cell.ronAllowed()) {
            lines.add(I18n.format("chart.mchjong.tooltip.ron", dealer ? cell.dealerRon() : cell.childRon()));
        } else {
            lines.add(TextFormatting.GRAY + I18n.format("chart.mchjong.tooltip.ron_impossible"));
        }
        if (cell.tsumoAllowed()) {
            lines.add(dealer
                ? I18n.format("chart.mchjong.tooltip.dealer_tsumo", cell.dealerTsumoEach())
                : I18n.format("chart.mchjong.tooltip.child_tsumo", cell.childTsumoDealer(), cell.childTsumoChild()));
        } else {
            lines.add(TextFormatting.GRAY + I18n.format("chart.mchjong.tooltip.tsumo_impossible"));
        }
        if (cell.kiriageCandidate()) lines.add(TextFormatting.YELLOW + I18n.format("chart.mchjong.tooltip.kiriage_note"));
        return lines;
    }

    private static List<String> buildLimitTooltip(RiichiScoringTable.Limit limit) {
        return List.of(
            TextFormatting.GOLD + I18n.format("chart.mchjong." + limit.id())
                + TextFormatting.GRAY + " (" + I18n.format(hanRangeKey(limit.id())) + ")",
            I18n.format("chart.mchjong.tooltip.limit_nondealer", limit.childRon(), limit.childTsumoDealer(), limit.childTsumoChild()),
            I18n.format("chart.mchjong.tooltip.limit_dealer", limit.dealerRon(), limit.dealerTsumoEach())
        );
    }

    private static void outline(int x, int y, int w, int h, int color) {
        Gui.drawRect(x, y, x + w, y + 1, color);
        Gui.drawRect(x, y + h - 1, x + w, y + h, color);
        Gui.drawRect(x, y, x + 1, y + h, color);
        Gui.drawRect(x + w - 1, y, x + w, y + h, color);
    }

    private void drawScaledCentered(String text, float cx, float cy, float maxW, float maxH, int color) {
        int rawW = Math.max(1, fontRenderer.getStringWidth(text));
        float scale = Math.min(1f, Math.min(maxH / fontRenderer.FONT_HEIGHT, maxW / rawW));
        GlStateManager.pushMatrix();
        GlStateManager.translate(cx - rawW * scale / 2f, cy - fontRenderer.FONT_HEIGHT * scale / 2f, 0f);
        GlStateManager.scale(scale, scale, 1f);
        fontRenderer.drawString(text, 0, 0, color);
        GlStateManager.popMatrix();
    }

    static String hanRangeKey(String id) {
        return switch (id) {
            case "mangan" -> "chart.mchjong.han_5";
            case "haneman" -> "chart.mchjong.han_6_7";
            case "baiman" -> "chart.mchjong.han_8_10";
            case "sanbaiman" -> "chart.mchjong.han_11_12";
            default -> "chart.mchjong.han_13_plus";
        };
    }

    private static final class CheckButton extends GuiButton {
        private final boolean checked;

        CheckButton(int id, int x, int y, int w, int h, String label, boolean checked) {
            super(id, x, y, w, h, label);
            this.checked = checked;
        }

        @Override public void drawButton(Minecraft client, int mouseX, int mouseY, float partialTicks) {
            if (!visible) return;
            hovered = mouseX >= x && mouseY >= y && mouseX < x + width && mouseY < y + height;
            if (hovered && enabled) Gui.drawRect(x, y, x + width, y + height, MahjongUi.HOVER);
            MahjongUi.checkbox(x + 3, y + (height - 10) / 2, checked, enabled);
            String text = client.fontRenderer.trimStringToWidth(displayString, Math.max(0, width - 20));
            client.fontRenderer.drawStringWithShadow(text, x + 17, y + (height - client.fontRenderer.FONT_HEIGHT) / 2,
                enabled ? MahjongUi.IVORY : MahjongUi.DISABLED);
        }
    }
}
