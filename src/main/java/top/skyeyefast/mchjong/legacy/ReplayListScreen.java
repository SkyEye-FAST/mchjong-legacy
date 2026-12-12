package top.skyeyefast.mchjong.legacy;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.resources.I18n;
import top.skyeyefast.mchjong.engine.ReplayMatch;

final class ReplayListScreen extends GuiScreen {
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
        .withZone(ZoneId.systemDefault());
    private final ReplayMatch.Index index;

    ReplayListScreen(ReplayMatch.Index index) { this.index = index; }

    @Override public boolean doesGuiPauseGame() { return false; }

    @Override public void initGui() {
        int w = Math.min(480, width - 24);
        int row = Math.min(26, (height - 58) / Math.max(1, index.matches().size()));
        for (int i = 0; i < index.matches().size(); i++) {
            var match = index.matches().get(i);
            String title = I18n.format("replay.mchjong.entry." + (match.hands() == 1 ? "one" : "other"),
                I18n.format("variant.mchjong." + match.variant().key()), match.hands(),
                DATE.format(Instant.ofEpochMilli(match.updatedAt())));
            String names = String.join(", ", match.names());
            String entry = fontRenderer.trimStringToWidth(title + "   " + names, w - 10);
            addButton(new GuiButton(i, (width - w) / 2, 27 + i * row, w, row - 2, entry) {
                @Override public void drawButton(Minecraft client, int mouseX, int mouseY, float partialTicks) {
                    hovered = mousePressed(client, mouseX, mouseY);
                    drawRect(x, y, x + width, y + height, hovered ? 0xff376f60 : 0xe50c241f);
                    drawRect(x, y, x + 2, y + height, 0xffffd476);
                    drawString(client.fontRenderer, displayString, x + 6, y + (height - 8) / 2, 0xfff9efd4);
                }
            });
        }
        if (index.page() > 0) addButton(new GuiButton(12, width / 2 - 88, height - 27, 38, 20, "<"));
        if (index.more()) addButton(new GuiButton(13, width / 2 + 50, height - 27, 38, 20, ">"));
        addButton(new GuiButton(14, width / 2 - 46, height - 27, 92, 20, I18n.format("gui.done")));
    }

    @Override protected void actionPerformed(GuiButton button) {
        switch (button.id) {
            case 12 -> mc.player.sendChatMessage("/mchjong replays " + index.page());
            case 13 -> mc.player.sendChatMessage("/mchjong replays " + (index.page() + 2));
            case 14 -> mc.displayGuiScreen(null);
            default -> mc.player.sendChatMessage("/mchjong replay " + index.matches().get(button.id).id());
        }
    }

    @Override public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        drawDefaultBackground();
        drawCenteredString(fontRenderer, I18n.format("replay.mchjong.archive_note", index.page() + 1),
            width / 2, 10, 0xffffd476);
        if (index.matches().isEmpty())
            drawCenteredString(fontRenderer, I18n.format("replay.mchjong.empty"), width / 2, height / 2, 0xfff9efd4);
        super.drawScreen(mouseX, mouseY, partialTicks);
        for (var button : buttonList) {
            if (button.id < 12 && button.isMouseOver()) {
                drawHoveringText(index.matches().get(button.id).names(), mouseX, mouseY);
            }
        }
    }
}
