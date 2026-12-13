package top.skyeyefast.mchjong.legacy;

import static top.skyeyefast.mchjong.legacy.MahjongUi.*;

import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.resources.I18n;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

/** The last human to leave may clear the room or retain it for a later return. Escape always retains it. */
@SideOnly(Side.CLIENT)
final class TableLeaveScreen extends GuiScreen {
    private final TableLeave.Prompt prompt;
    private boolean answered;
    private int age;
    private int left, top, span;

    TableLeaveScreen(TableLeave.Prompt prompt) { this.prompt = prompt; }

    @Override public void initGui() {
        span = Math.min(320, width - 32);
        left = (width - span) / 2;
        top = height / 2 - 41;
        int half = (span - 6) / 2;
        buttonList.add(new Button(0, left, top + 61, half, 20, I18n.format("ui.mchjong.leave_match_keep"), Style.PRIMARY));
        buttonList.add(new Button(1, left + span - half, top + 61, half, 20,
            I18n.format("ui.mchjong.leave_match_end"), Style.DANGER));
    }

    @Override public void drawScreen(int x, int y, float partialTicks) {
        drawDefaultBackground();
        panel(left - 12, top - 12, span + 24, 106);
        centered(I18n.format("ui.mchjong.leave_match_title"), width / 2, top + 5, span, IVORY);
        int lineY = top + 26;
        for (String line : fontRenderer.listFormattedStringToWidth(I18n.format("ui.mchjong.leave_match_note"), span)) {
            drawString(fontRenderer, line, left, lineY, MUTED);
            lineY += fontRenderer.FONT_HEIGHT + 1;
        }
        super.drawScreen(x, y, partialTicks);
    }

    @Override protected void actionPerformed(GuiButton button) {
        if (answered) return;
        answered = true;
        TableLeave.answer(prompt, button.id == 0);
        mc.displayGuiScreen(null);
    }

    @Override public void updateScreen() {
        if (++age >= TableLeave.LIFETIME || mc.player == null || !mc.player.isEntityAlive() || age > 5 && mc.player.isRiding())
            mc.displayGuiScreen(null);
    }

    @Override public void onGuiClosed() {
        if (!answered && mc.getConnection() != null) TableLeave.answer(prompt, true);
        answered = true;
    }

    @Override public boolean doesGuiPauseGame() { return false; }
}
