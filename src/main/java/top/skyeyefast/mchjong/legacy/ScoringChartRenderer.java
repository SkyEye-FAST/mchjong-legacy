package top.skyeyefast.mchjong.legacy;

import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.entity.Render;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.client.resources.I18n;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import org.lwjgl.opengl.GL11;
import top.skyeyefast.mchjong.engine.RiichiScoringTable;

/** Renders the wall-hung Riichi mahjong scoring chart with a dark-oak frame and localized table text. */
final class ScoringChartRenderer extends Render<ScoringChartEntity> {
    private static final ResourceLocation FRAME_TEXTURE =
        new ResourceLocation(MchjongLegacy.ID, "textures/furniture/wood_dark_oak.png");
    private static final ResourceLocation BRASS_TEXTURE =
        new ResourceLocation(MchjongLegacy.ID, "textures/furniture/brass.png");
    private static final ResourceLocation PAPER_TEXTURE =
        new ResourceLocation(MchjongLegacy.ID, "textures/gui/sprites/paper.png");

    private static final float HALF_DEPTH = 0.03125f;
    private static final float PAPER_Z = 0.016f;
    private static final float FILL_Z = 0.017f;
    private static final float GRID_Z = 0.018f;
    private static final float TEXT_Z = 0.020f;

    private static final int COLOR_TITLE_BG = 0xff1f4d42;
    private static final int COLOR_BRASS_RULE = 0xffc89c4c;
    private static final int COLOR_NONDEALER_BG = 0xff235347;
    private static final int COLOR_DEALER_BG = 0xff9e2a22;
    private static final int COLOR_SUBHEAD_BG = 0xffe0d6be;
    private static final int COLOR_ALT_ROW = 0xffe7dfd0;
    private static final int COLOR_MANGAN_BG = 0xfff3dfd8;
    private static final int COLOR_LIMIT_HEAD = 0xffe8d2c6;
    private static final int COLOR_LIMIT_BODY = 0xfff7f1e3;
    private static final int COLOR_GRID = 0xff8b7d65;
    private static final int COLOR_BORDER = 0xff3a2f22;

    private static final int INK = 0xff2b2218;
    private static final int INK_MUTED = 0xff5a4a3a;
    private static final int INK_FAINT = 0xff9a8e7a;
    private static final int INK_RED = 0xffb22c24;
    private static final int INK_HEADER = 0xfff5eedc;
    private static final int INK_GOLD = 0xfff0d48a;

    ScoringChartRenderer(RenderManager manager) {
        super(manager);
    }

    @Override protected ResourceLocation getEntityTexture(ScoringChartEntity entity) {
        return FRAME_TEXTURE;
    }

    @Override public void doRender(ScoringChartEntity entity, double x, double y, double z, float yaw, float partialTicks) {
        var size = entity.chartSize();
        float w = size.width();
        float h = size.height();
        float hw = w / 2f;
        float hh = h / 2f;
        float frameW = size == ScoringChartSize.COMPACT ? 0.0625f : size == ScoringChartSize.LARGE ? 0.085f : 0.075f;
        float innerW = w - 2f * frameW;
        float innerH = h - 2f * frameW;
        var layout = Layout.forSize(size);
        float scale = Math.min((innerW - 0.04f) / layout.canvasW, (innerH - 0.04f) / layout.canvasH);
        float originX = -(layout.canvasW * scale) / 2f;
        float originY = (layout.canvasH * scale) / 2f;

        EnumFacing facing = entity.facingDirection == null ? EnumFacing.SOUTH : entity.facingDirection;
        int light = entity.world.getCombinedLight(new BlockPos(entity.posX, entity.posY, entity.posZ), 0);
        OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, light % 65536, light / 65536);

        GlStateManager.pushMatrix();
        GlStateManager.translate(x, y, z);
        GlStateManager.rotate(-facing.getHorizontalAngle(), 0f, 1f, 0f);
        GlStateManager.disableLighting();
        GlStateManager.enableRescaleNormal();
        GlStateManager.color(1f, 1f, 1f, 1f);

        drawFrameAndBacking(hw, hh, frameW, innerW, innerH);
        GlStateManager.disableTexture2D();
        drawBoardGeometry(layout, originX, originY, scale);
        GlStateManager.enableTexture2D();

        GlStateManager.pushMatrix();
        GlStateManager.translate(originX, originY, TEXT_Z);
        GlStateManager.scale(scale, -scale, scale);
        GlStateManager.depthMask(false);
        drawBoardText(Minecraft.getMinecraft().fontRenderer, layout);
        GlStateManager.depthMask(true);
        GlStateManager.popMatrix();

        GlStateManager.disableRescaleNormal();
        GlStateManager.enableLighting();
        GlStateManager.color(1f, 1f, 1f, 1f);
        GlStateManager.popMatrix();
        super.doRender(entity, x, y, z, yaw, partialTicks);
    }

    private void drawFrameAndBacking(float hw, float hh, float frameW, float innerW, float innerH) {
        bindTexture(FRAME_TEXTURE);
        box(-hw, -hh, -HALF_DEPTH, hw, hh, -HALF_DEPTH + 0.016f, 0xffd8cec2);
        box(-hw, hh - frameW, -HALF_DEPTH, hw, hh, HALF_DEPTH, 0xffffffff);
        box(-hw, -hh, -HALF_DEPTH, hw, -hh + frameW, HALF_DEPTH, 0xffece6de);
        box(-hw, -hh + frameW, -HALF_DEPTH, -hw + frameW, hh - frameW, HALF_DEPTH, 0xfff0ebe4);
        box(hw - frameW, -hh + frameW, -HALF_DEPTH, hw, hh - frameW, HALF_DEPTH, 0xffe0d8ce);

        bindTexture(BRASS_TEXTURE);
        float corner = frameW * 1.15f;
        float lip = frameW * 0.22f;
        float bz0 = HALF_DEPTH - 0.002f;
        float bz1 = HALF_DEPTH + 0.001f;
        for (int sx : new int[]{-1, 1}) {
            for (int sy : new int[]{-1, 1}) {
                float ox = sx < 0 ? -hw : hw - corner;
                float oy = sy < 0 ? -hh : hh - lip;
                box(ox, oy, bz0, ox + corner, oy + lip, bz1, 0xffffffff);
                float vx = sx < 0 ? -hw : hw - lip;
                float vy = sy < 0 ? -hh : hh - corner;
                box(vx, vy, bz0, vx + lip, vy + corner, bz1, 0xffffffff);
            }
        }

        bindTexture(PAPER_TEXTURE);
        float x0 = -hw + frameW, y0 = -hh + frameW, x1 = hw - frameW, y1 = hh - frameW;
        float uMax = innerW * 2f, vMax = innerH * 2f;
        var tess = Tessellator.getInstance();
        var buf = tess.getBuffer();
        buf.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX_COLOR);
        buf.pos(x0, y0, PAPER_Z).tex(0, vMax).color(255, 255, 255, 255).endVertex();
        buf.pos(x1, y0, PAPER_Z).tex(uMax, vMax).color(255, 255, 255, 255).endVertex();
        buf.pos(x1, y1, PAPER_Z).tex(uMax, 0).color(255, 255, 255, 255).endVertex();
        buf.pos(x0, y1, PAPER_Z).tex(0, 0).color(255, 255, 255, 255).endVertex();
        tess.draw();
    }

    private static void box(float x0, float y0, float z0, float x1, float y1, float z1, int argb) {
        int r = (argb >> 16) & 255, g = (argb >> 8) & 255, b = argb & 255;
        var tess = Tessellator.getInstance();
        var buf = tess.getBuffer();
        buf.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX_COLOR);
        // Front (+Z)
        buf.pos(x0, y0, z1).tex(0, 1).color(r, g, b, 255).endVertex();
        buf.pos(x1, y0, z1).tex(1, 1).color(r, g, b, 255).endVertex();
        buf.pos(x1, y1, z1).tex(1, 0).color(r, g, b, 255).endVertex();
        buf.pos(x0, y1, z1).tex(0, 0).color(r, g, b, 255).endVertex();
        // Back (-Z)
        buf.pos(x1, y0, z0).tex(0, 1).color(r, g, b, 255).endVertex();
        buf.pos(x0, y0, z0).tex(1, 1).color(r, g, b, 255).endVertex();
        buf.pos(x0, y1, z0).tex(1, 0).color(r, g, b, 255).endVertex();
        buf.pos(x1, y1, z0).tex(0, 0).color(r, g, b, 255).endVertex();
        // Top (+Y)
        buf.pos(x0, y1, z1).tex(0, 1).color(r, g, b, 255).endVertex();
        buf.pos(x1, y1, z1).tex(1, 1).color(r, g, b, 255).endVertex();
        buf.pos(x1, y1, z0).tex(1, 0).color(r, g, b, 255).endVertex();
        buf.pos(x0, y1, z0).tex(0, 0).color(r, g, b, 255).endVertex();
        // Bottom (-Y)
        buf.pos(x0, y0, z0).tex(0, 1).color(r, g, b, 255).endVertex();
        buf.pos(x1, y0, z0).tex(1, 1).color(r, g, b, 255).endVertex();
        buf.pos(x1, y0, z1).tex(1, 0).color(r, g, b, 255).endVertex();
        buf.pos(x0, y0, z1).tex(0, 0).color(r, g, b, 255).endVertex();
        // Left (-X)
        buf.pos(x0, y0, z0).tex(0, 1).color(r, g, b, 255).endVertex();
        buf.pos(x0, y0, z1).tex(1, 1).color(r, g, b, 255).endVertex();
        buf.pos(x0, y1, z1).tex(1, 0).color(r, g, b, 255).endVertex();
        buf.pos(x0, y1, z0).tex(0, 0).color(r, g, b, 255).endVertex();
        // Right (+X)
        buf.pos(x1, y0, z1).tex(0, 1).color(r, g, b, 255).endVertex();
        buf.pos(x1, y0, z0).tex(1, 1).color(r, g, b, 255).endVertex();
        buf.pos(x1, y1, z0).tex(1, 0).color(r, g, b, 255).endVertex();
        buf.pos(x1, y1, z1).tex(0, 0).color(r, g, b, 255).endVertex();
        tess.draw();
    }

    private static void drawBoardGeometry(Layout l, float ox, float oy, float s) {
        var tess = Tessellator.getInstance();
        var buf = tess.getBuffer();
        buf.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_COLOR);
        rect(buf, ox, oy, s, 0, 0, l.canvasW, l.titleH, FILL_Z, COLOR_TITLE_BG);
        rect(buf, ox, oy, s, 0, l.titleH, l.canvasW, 2, GRID_Z, COLOR_BRASS_RULE);
        drawHanTableGeometry(buf, l, ox, oy, s, l.leftX, l.tablesY, l.tableW, COLOR_NONDEALER_BG);
        drawHanTableGeometry(buf, l, ox, oy, s, l.rightX, l.tablesY, l.tableW, COLOR_DEALER_BG);
        if (l.stackedLimits) drawStackedLimitsGeometry(buf, l, ox, oy, s);
        else drawStripLimitsGeometry(buf, l, ox, oy, s);
        tess.draw();
    }

    private static void drawHanTableGeometry(BufferBuilder buf, Layout l, float ox, float oy, float s,
                                             float x, float y, float w, int headColor) {
        float tableH = l.secH + l.colH + l.fuRows.size() * l.rowH;
        rect(buf, ox, oy, s, x, y, w, l.secH, FILL_Z, headColor);
        rect(buf, ox, oy, s, x, y + l.secH, w, l.colH, FILL_Z, COLOR_SUBHEAD_BG);
        float bodyY = y + l.secH + l.colH;
        for (int r = 0; r < l.fuRows.size(); r++) {
            int fu = l.fuRows.get(r);
            float ry = bodyY + r * l.rowH;
            if (r % 2 == 1) rect(buf, ox, oy, s, x, ry, w, l.rowH, FILL_Z, COLOR_ALT_ROW);
            for (int c = 0; c < 4; c++) {
                if (RiichiScoringTable.cell(c + 1, fu, false).mangan()) {
                    rect(buf, ox, oy, s, x + l.fuColW + c * l.hanColW, ry, l.hanColW, l.rowH, FILL_Z + 0.0002f, COLOR_MANGAN_BG);
                }
            }
        }
        rect(buf, ox, oy, s, x, y + l.secH, w, 1, GRID_Z, COLOR_BORDER);
        rect(buf, ox, oy, s, x, bodyY, w, 1, GRID_Z, COLOR_BORDER);
        for (int r = 1; r < l.fuRows.size(); r++) {
            rect(buf, ox, oy, s, x, bodyY + r * l.rowH, w, 0.7f, GRID_Z, COLOR_GRID);
        }
        for (int c = 0; c < 4; c++) {
            float vx = x + l.fuColW + c * l.hanColW;
            rect(buf, ox, oy, s, vx, y + l.secH, 0.7f, l.colH + l.fuRows.size() * l.rowH, GRID_Z,
                c == 0 ? COLOR_BORDER : COLOR_GRID);
        }
        border(buf, ox, oy, s, x, y, w, tableH, 1.2f, COLOR_BORDER);
    }

    private static void drawStripLimitsGeometry(BufferBuilder buf, Layout l, float ox, float oy, float s) {
        var limits = RiichiScoringTable.limits();
        float x = l.leftX, y = l.limitsY, w = l.canvasW - 2f * l.pad, colW = w / limits.size();
        rect(buf, ox, oy, s, x, y, w, l.limitHeadH, FILL_Z, COLOR_LIMIT_HEAD);
        rect(buf, ox, oy, s, x, y + l.limitHeadH, w, l.limitBodyH, FILL_Z, COLOR_LIMIT_BODY);
        rect(buf, ox, oy, s, x, y + l.limitHeadH, w, 0.9f, GRID_Z, COLOR_BORDER);
        for (int i = 1; i < limits.size(); i++) {
            rect(buf, ox, oy, s, x + i * colW, y, 0.8f, l.limitHeadH + l.limitBodyH, GRID_Z, COLOR_GRID);
        }
        border(buf, ox, oy, s, x, y, w, l.limitHeadH + l.limitBodyH, 1.2f, COLOR_BORDER);
    }

    private static void drawStackedLimitsGeometry(BufferBuilder buf, Layout l, float ox, float oy, float s) {
        var limits = RiichiScoringTable.limits();
        float x = l.leftX, y = l.limitsY, w = l.canvasW - 2f * l.pad;
        float h = l.limitHeadH + limits.size() * l.limitRowH;
        rect(buf, ox, oy, s, x, y, w, l.limitHeadH, FILL_Z, COLOR_TITLE_BG);
        for (int r = 0; r < limits.size(); r++) {
            if (r % 2 == 1) rect(buf, ox, oy, s, x, y + l.limitHeadH + r * l.limitRowH, w, l.limitRowH, FILL_Z, COLOR_ALT_ROW);
            if (r > 0) rect(buf, ox, oy, s, x, y + l.limitHeadH + r * l.limitRowH, w, 0.7f, GRID_Z, COLOR_GRID);
        }
        for (float cx : new float[]{w * 0.28f, w * 0.44f, w * 0.72f}) {
            rect(buf, ox, oy, s, x + cx, y, 0.8f, h, GRID_Z, COLOR_GRID);
        }
        border(buf, ox, oy, s, x, y, w, h, 1.2f, COLOR_BORDER);
    }

    private static void drawBoardText(FontRenderer font, Layout l) {
        drawTextCentered(font, I18n.format("chart.mchjong.title"),
            l.canvasW / 2f, l.titleH / 2f, l.canvasW - 24f, l.titleH * 0.62f, INK_HEADER);
        drawHanTableText(font, l, l.leftX, l.tablesY, l.tableW, false);
        drawHanTableText(font, l, l.rightX, l.tablesY, l.tableW, true);
        if (l.stackedLimits) drawStackedLimitsText(font, l);
        else drawStripLimitsText(font, l);
        drawTextCentered(font, I18n.format("chart.mchjong.footnote"),
            l.canvasW / 2f, l.footY + l.footH / 2f, l.canvasW - 2f * l.pad, l.footH * 0.68f, INK_MUTED);
    }

    private static void drawHanTableText(FontRenderer font, Layout l, float x, float y, float w, boolean dealer) {
        drawTextCentered(font, I18n.format(dealer ? "chart.mchjong.dealer" : "chart.mchjong.nondealer"),
            x + w / 2f, y + l.secH / 2f, w - 8f, l.secH * 0.62f, INK_HEADER);
        float colY = y + l.secH;
        drawTextCentered(font, I18n.format("chart.mchjong.fu"),
            x + l.fuColW / 2f, colY + l.colH / 2f, l.fuColW - 4f, l.colH * 0.62f, INK);
        for (int c = 0; c < 4; c++) {
            drawTextCentered(font, I18n.format("chart.mchjong.han", c + 1),
                x + l.fuColW + (c + 0.5f) * l.hanColW, colY + l.colH / 2f, l.hanColW - 4f, l.colH * 0.62f, INK);
        }
        float bodyY = colY + l.colH;
        for (int r = 0; r < l.fuRows.size(); r++) {
            int fu = l.fuRows.get(r);
            float ry = bodyY + r * l.rowH;
            drawTextCentered(font, Integer.toString(fu),
                x + l.fuColW / 2f, ry + l.rowH / 2f, l.fuColW - 4f, l.rowH * 0.48f, INK);
            for (int c = 0; c < 4; c++) {
                var cell = RiichiScoringTable.cell(c + 1, fu, false);
                float cx = x + l.fuColW + (c + 0.5f) * l.hanColW;
                if (cell.mangan()) {
                    String ron = Integer.toString(dealer ? cell.dealerRon() : cell.childRon());
                    String tsumo = dealer
                        ? I18n.format("chart.mchjong.dealer_tsumo", cell.dealerTsumoEach())
                        : cell.childTsumoChild() + "/" + cell.childTsumoDealer();
                    drawTextCentered(font, I18n.format("chart.mchjong.mangan"),
                        cx, ry + l.rowH * 0.33f, l.hanColW - 5f, l.rowH * 0.38f, INK_RED);
                    drawTextCentered(font, ron + " (" + tsumo + ")",
                        cx, ry + l.rowH * 0.72f, l.hanColW - 4f, l.rowH * 0.28f, INK_MUTED);
                } else {
                    String ron = cell.ronAllowed()
                        ? (dealer ? cell.dealerRon() : cell.childRon()) + (cell.kiriageCandidate() ? "*" : "")
                        : "-";
                    String tsumo = cell.tsumoAllowed()
                        ? (dealer ? I18n.format("chart.mchjong.dealer_tsumo", cell.dealerTsumoEach())
                            : cell.childTsumoChild() + "/" + cell.childTsumoDealer())
                        : "-";
                    drawTextCentered(font, ron, cx, ry + l.rowH * 0.34f, l.hanColW - 5f, l.rowH * 0.40f,
                        cell.ronAllowed() ? (cell.kiriageCandidate() ? INK_RED : INK) : INK_FAINT);
                    drawTextCentered(font, tsumo, cx, ry + l.rowH * 0.73f, l.hanColW - 4f, l.rowH * 0.31f,
                        cell.tsumoAllowed() ? INK_MUTED : INK_FAINT);
                }
            }
        }
    }

    private static void drawStripLimitsText(FontRenderer font, Layout l) {
        var limits = RiichiScoringTable.limits();
        float x = l.leftX, y = l.limitsY, colW = (l.canvasW - 2f * l.pad) / limits.size();
        for (int i = 0; i < limits.size(); i++) {
            var limit = limits.get(i);
            float cx = x + (i + 0.5f) * colW;
            drawTextCentered(font, I18n.format("chart.mchjong." + limit.id()),
                cx, y + l.limitHeadH * 0.36f, colW - 6f, l.limitHeadH * 0.46f, INK_RED);
            drawTextCentered(font, I18n.format(ScoringChartScreen.hanRangeKey(limit.id())),
                cx, y + l.limitHeadH * 0.77f, colW - 6f, l.limitHeadH * 0.32f, INK_MUTED);
            String child = limit.childRon() + " (" + limit.childTsumoChild() + "/" + limit.childTsumoDealer() + ")";
            String dealer = limit.dealerRon() + " (" + I18n.format("chart.mchjong.dealer_tsumo", limit.dealerTsumoEach()) + ")";
            drawTextCentered(font, child, cx, y + l.limitHeadH + l.limitBodyH * 0.33f, colW - 6f, l.limitBodyH * 0.34f, INK);
            drawTextCentered(font, dealer, cx, y + l.limitHeadH + l.limitBodyH * 0.72f, colW - 6f, l.limitBodyH * 0.34f, INK_RED);
        }
    }

    private static void drawStackedLimitsText(FontRenderer font, Layout l) {
        var limits = RiichiScoringTable.limits();
        float x = l.leftX, y = l.limitsY, w = l.canvasW - 2f * l.pad;
        float c1 = w * 0.28f, c2 = w * 0.44f, c3 = w * 0.72f;
        drawTextCentered(font, I18n.format("chart.mchjong.limits"),
            x + c1 / 2f, y + l.limitHeadH / 2f, c1 - 6f, l.limitHeadH * 0.56f, INK_HEADER);
        drawTextCentered(font, I18n.format("chart.mchjong.han_range"),
            x + (c1 + c2) / 2f, y + l.limitHeadH / 2f, c2 - c1 - 6f, l.limitHeadH * 0.56f, INK_HEADER);
        drawTextCentered(font, I18n.format("chart.mchjong.nondealer"),
            x + (c2 + c3) / 2f, y + l.limitHeadH / 2f, c3 - c2 - 6f, l.limitHeadH * 0.56f, INK_GOLD);
        drawTextCentered(font, I18n.format("chart.mchjong.dealer"),
            x + (c3 + w) / 2f, y + l.limitHeadH / 2f, w - c3 - 6f, l.limitHeadH * 0.56f, INK_GOLD);
        for (int r = 0; r < limits.size(); r++) {
            var limit = limits.get(r);
            float cy = y + l.limitHeadH + (r + 0.5f) * l.limitRowH;
            drawTextCentered(font, I18n.format("chart.mchjong." + limit.id()),
                x + c1 / 2f, cy, c1 - 8f, l.limitRowH * 0.58f, INK_RED);
            drawTextCentered(font, I18n.format(ScoringChartScreen.hanRangeKey(limit.id())),
                x + (c1 + c2) / 2f, cy, c2 - c1 - 6f, l.limitRowH * 0.50f, INK_MUTED);
            String child = limit.childRon() + " (" + limit.childTsumoChild() + "/" + limit.childTsumoDealer() + ")";
            String dealer = limit.dealerRon() + " (" + I18n.format("chart.mchjong.dealer_tsumo", limit.dealerTsumoEach()) + ")";
            drawTextCentered(font, child, x + (c2 + c3) / 2f, cy, c3 - c2 - 6f, l.limitRowH * 0.54f, INK);
            drawTextCentered(font, dealer, x + (c3 + w) / 2f, cy, w - c3 - 6f, l.limitRowH * 0.54f, INK_RED);
        }
    }

    private static void drawTextCentered(FontRenderer font, String text, float cx, float cy,
                                         float maxWidth, float maxHeight, int color) {
        int rawW = Math.max(1, font.getStringWidth(text));
        float textScale = Math.min(maxHeight / font.FONT_HEIGHT, maxWidth / rawW);
        GlStateManager.pushMatrix();
        GlStateManager.translate(cx, cy, 0f);
        GlStateManager.scale(textScale, textScale, 1f);
        font.drawString(text, -rawW / 2, -font.FONT_HEIGHT / 2, color);
        GlStateManager.popMatrix();
    }

    private static void rect(BufferBuilder buf, float ox, float oy, float s,
                             float x, float y, float w, float h, float z, int argb) {
        int r = (argb >> 16) & 255, g = (argb >> 8) & 255, b = argb & 255;
        float x0 = ox + x * s, x1 = ox + (x + w) * s;
        float yTop = oy - y * s, yBot = oy - (y + h) * s;
        buf.pos(x0, yBot, z).color(r, g, b, 255).endVertex();
        buf.pos(x1, yBot, z).color(r, g, b, 255).endVertex();
        buf.pos(x1, yTop, z).color(r, g, b, 255).endVertex();
        buf.pos(x0, yTop, z).color(r, g, b, 255).endVertex();
    }

    private static void border(BufferBuilder buf, float ox, float oy, float s,
                               float x, float y, float w, float h, float t, int color) {
        rect(buf, ox, oy, s, x, y, w, t, GRID_Z, color);
        rect(buf, ox, oy, s, x, y + h - t, w, t, GRID_Z, color);
        rect(buf, ox, oy, s, x, y, t, h, GRID_Z, color);
        rect(buf, ox, oy, s, x + w - t, y, t, h, GRID_Z, color);
    }

    private record Layout(
        float canvasW, float canvasH, float pad, float titleH,
        float tablesY, float leftX, float rightX, float tableW,
        float secH, float colH, float rowH, float fuColW, float hanColW,
        boolean stackedLimits, float limitsY, float limitHeadH, float limitBodyH, float limitRowH,
        float footY, float footH, List<Integer> fuRows
    ) {
        static Layout forSize(ScoringChartSize size) {
            return switch (size) {
                case COMPACT -> make(560, 260, 8, 22, 16, 13, 18.5f, 28, false, 20, 24, 0, 14, RiichiScoringTable.COMPACT_FU_ROWS);
                case MEDIUM -> make(490, 490, 10, 28, 20, 16, 22f, 26, true, 20, 0, 21, 18, RiichiScoringTable.FU_ROWS);
                case STANDARD, LARGE -> make(570, 370, 10, 26, 19, 15, 21f, 30, false, 24, 28, 0, 16, RiichiScoringTable.FU_ROWS);
            };
        }

        private static Layout make(float cw, float ch, float pad, float titleH, float secH, float colH, float rowH,
                                   float fuColW, boolean stackedLimits, float limitHeadH, float limitBodyH,
                                   float limitRowH, float footH, List<Integer> fuRows) {
            float gap = 10f;
            float tableW = (cw - 2f * pad - gap) / 2f;
            float hanColW = (tableW - fuColW) / 4f;
            float tablesY = titleH + 6f;
            float tablesBottom = tablesY + secH + colH + fuRows.size() * rowH;
            float limitsY = tablesBottom + 8f;
            float limitsH = stackedLimits ? limitHeadH + RiichiScoringTable.limits().size() * limitRowH : limitHeadH + limitBodyH;
            float footY = limitsY + limitsH + 4f;
            return new Layout(cw, ch, pad, titleH, tablesY, pad, pad + tableW + gap, tableW,
                secH, colH, rowH, fuColW, hanColW, stackedLimits, limitsY, limitHeadH, limitBodyH, limitRowH,
                footY, footH, fuRows);
        }
    }
}
