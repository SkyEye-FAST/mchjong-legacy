package top.skyeyefast.mchjong.legacy;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.resources.I18n;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;
import top.skyeyefast.mchjong.engine.Tile;

/** Compact paginated help sheet sharing rule help topics and manual jumps with the live and replay UIs. */
final class TableHelpPage extends ReplayPage {
    private static final int INSET = 10, TEXT_TOP = 18, LINE_STEP = 11, SECTION_GAP = 6, FOOTER_HEIGHT = 20;
    private final String title;
    private final String description;
    private final RuleHelp.Topic topic;
    private final Runnable onClose;
    private final java.util.function.Consumer<String> openManual;
    private final List<String> lines = new ArrayList<>();
    private int page, pages, rows, left, top, span, panelHeight, exampleHeight;

    TableHelpPage(String title, String description, RuleHelp.Topic topic, Runnable onClose,
                  java.util.function.Consumer<String> openManual) {
        this.title = title;
        this.description = description == null ? "" : description;
        this.topic = topic;
        this.onClose = onClose;
        this.openManual = openManual;
    }

    @Override public boolean doesGuiPauseGame() { return false; }

    @Override public void initGui() {
        buttonList.clear();
        span = Math.min(360, width - 32);
        int maxHeight = Math.min(224, height - 32);
        left = (width - span) / 2;
        int textWidth = span - 2 * INSET;
        lines.clear();
        for (String paragraph : description.split("\n\n")) {
            String trimmed = paragraph.trim();
            if (trimmed.isEmpty()) continue;
            if (!lines.isEmpty()) lines.add("");
            for (String line : trimmed.split("\n")) lines.addAll(fontRenderer.listFormattedStringToWidth(line, textWidth));
        }
        boolean hasExample = topic != null && !topic.tiles().isEmpty();
        exampleHeight = hasExample ? 56 : 0;
        int chrome = 2 * INSET + TEXT_TOP + SECTION_GAP + exampleHeight + FOOTER_HEIGHT;
        int textHeight = lines.isEmpty() ? 0 : (lines.size() - 1) * LINE_STEP + fontRenderer.FONT_HEIGHT;
        panelHeight = Math.min(maxHeight, Math.max(100, textHeight + chrome));
        top = (height - panelHeight) / 2;
        rows = Math.max(1, (panelHeight - chrome) / LINE_STEP);
        pages = Math.max(1, Math.ceilDiv(lines.size(), rows));
        page = Math.clamp(page, 0, pages - 1);
        int footer = top + panelHeight - INSET - FOOTER_HEIGHT;
        if (pages > 1) {
            var prev = addButton(new MahjongUi.Button(0, left + INSET, footer, 24, FOOTER_HEIGHT, MahjongUi.Icon.LEFT));
            prev.enabled = page > 0;
            var next = addButton(new MahjongUi.Button(1, left + span - INSET - 24, footer, 24, FOOTER_HEIGHT, MahjongUi.Icon.RIGHT));
            next.enabled = page + 1 < pages;
        }
        boolean hasManual = topic != null && openManual != null;
        int buttonWidth = hasManual ? Math.min(100, (span - 80) / 2) : 100;
        int buttonLeft = left + (span - buttonWidth * (hasManual ? 2 : 1) - (hasManual ? 4 : 0)) / 2;
        addButton(new MahjongUi.Button(2, buttonLeft, footer, buttonWidth, FOOTER_HEIGHT, I18n.format("gui.back")));
        if (hasManual) {
            addButton(new MahjongUi.Button(3, buttonLeft + buttonWidth + 4, footer, buttonWidth, FOOTER_HEIGHT,
                I18n.format("rules.mchjong.manual")));
        }
    }

    @Override protected void actionPerformed(GuiButton button) {
        switch (button.id) {
            case 0 -> { if (page > 0) { page--; initGui(); } }
            case 1 -> { if (page + 1 < pages) { page++; initGui(); } }
            case 2 -> onClose.run();
            case 3 -> { if (topic != null && openManual != null) openManual.accept(topic.manualTarget()); }
        }
    }

    @Override protected void keyTyped(char character, int key) {
        switch (key) {
            case Keyboard.KEY_ESCAPE, Keyboard.KEY_BACK -> onClose.run();
            case Keyboard.KEY_LEFT, Keyboard.KEY_PRIOR -> { if (page > 0) { page--; initGui(); } }
            case Keyboard.KEY_RIGHT, Keyboard.KEY_NEXT -> { if (page + 1 < pages) { page++; initGui(); } }
        }
    }

    void scroll(int wheel) {
        if (wheel > 0 && page > 0) { page--; initGui(); }
        else if (wheel < 0 && page + 1 < pages) { page++; initGui(); }
    }

    @Override public void handleMouseInput() throws java.io.IOException {
        super.handleMouseInput();
        scroll(Mouse.getEventDWheel());
    }

    @Override public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        drawDefaultBackground();
        MahjongUi.panel(left, top, span, panelHeight);
        int textX = left + INSET, textWidth = span - 2 * INSET;
        String header = fontRenderer.trimStringToWidth(title, textWidth);
        fontRenderer.drawStringWithShadow(header, textX, top + INSET, MahjongUi.GOLD);
        for (int i = 0; i < rows && page * rows + i < lines.size(); i++) {
            fontRenderer.drawString(lines.get(page * rows + i), textX,
                top + INSET + TEXT_TOP + i * LINE_STEP, MahjongUi.IVORY);
        }
        if (topic != null && !topic.tiles().isEmpty()) {
            int footer = top + panelHeight - INSET - FOOTER_HEIGHT;
            int y = footer - exampleHeight;
            fontRenderer.drawString(I18n.format("rules.mchjong.example"), textX, y, MahjongUi.MUTED);
            var tiles = topic.tiles();
            int tileW = Math.min(20, Math.max(8, (textWidth - tiles.size()) / tiles.size()));
            int totalW = tiles.size() * (tileW + 1) - 1;
            int x = left + (span - totalW) / 2;
            TileFaces face = TileFaces.KANTO;
            if (topic.face() != null) {
                try {
                    face = TileFaces.valueOf(topic.face().toUpperCase(Locale.ROOT));
                } catch (IllegalArgumentException ignored) {}
            }
            for (String code : tiles) {
                int kind = Tile.parseKind(code);
                if (kind >= 0) {
                    int id = Tile.id(kind, 0, false);
                    drawRect(x, y + 15, x + tileW, y + 14 + Math.round(tileW * 1.5f), 0xffa48e67);
                    face.draw(id, x, y + 14, tileW, Math.round(tileW * 1.5f) - 2);
                }
                x += tileW + 1;
            }
        }
        super.drawScreen(mouseX, mouseY, partialTicks);
    }
}
