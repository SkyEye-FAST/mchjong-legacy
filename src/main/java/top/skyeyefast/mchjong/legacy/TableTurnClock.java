package top.skyeyefast.mchjong.legacy;

import static top.skyeyefast.mchjong.legacy.MahjongUi.*;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.resources.I18n;
import top.skyeyefast.mchjong.engine.TimeControl;

/** Two-part move allowance and shared reserve clock with urgency color and tooltip. */
final class TableTurnClock {
    private TableTurnClock() {}

    static void draw(TableScreen screen, TimeControl.Clock clock, int right, int bottom) {
        if (clock == null || !clock.active()) return;
        var font = Minecraft.getMinecraft().fontRenderer;
        boolean usingReserve = clock.moveTicks() == 0;
        String move = Integer.toString(usingReserve ? clock.reserveSeconds() : clock.moveSeconds());
        String reserve = usingReserve || clock.reserveTicks() == 0 ? "" : "+" + clock.reserveSeconds();
        boolean urgent = clock.moveTicks() + clock.reserveTicks() <= 100;
        int reserveW = reserve.isEmpty() ? 0 : font.getStringWidth(reserve) + 3;
        int w = font.getStringWidth(move) * 2 + reserveW + 6;
        int h = 24;
        int x = right - w;
        int y = bottom - h;
        int reserveRight = x + w - 5;
        if (!reserve.isEmpty()) {
            font.drawStringWithShadow(reserve, reserveRight - font.getStringWidth(reserve), y + 12,
                urgent ? NEGATIVE : GOLD);
        }
        int moveRight = reserveRight - (reserve.isEmpty() ? 0 : font.getStringWidth(reserve) + 3);
        int moveW = font.getStringWidth(move) * 2;
        GlStateManager.pushMatrix();
        GlStateManager.translate(moveRight - moveW, y + 4, 0);
        GlStateManager.scale(2, 2, 1);
        font.drawStringWithShadow(move, 0, 0, urgent ? NEGATIVE : usingReserve ? GOLD : IVORY);
        GlStateManager.popMatrix();
        if (screen.hovering(x, y, w, h)) {
            screen.hint(I18n.format("ui.mchjong.clock", clock.moveSeconds(), clock.reserveSeconds()));
        }
    }

    static void drawImmersive(TableScreen screen, TimeControl.Clock clock, int actionsLeft,
                              int actionTop, int actionBottom, int leftClearance) {
        if (clock == null || !clock.active()) return;
        var font = Minecraft.getMinecraft().fontRenderer;
        boolean usingReserve = clock.moveTicks() == 0;
        String move = Integer.toString(usingReserve ? clock.reserveSeconds() : clock.moveSeconds());
        String reserve = usingReserve || clock.reserveTicks() == 0 ? "" : "+" + clock.reserveSeconds();
        int reserveW = reserve.isEmpty() ? 0 : font.getStringWidth(reserve) + 3;
        int w = font.getStringWidth(move) * 2 + reserveW + 6;
        int right = actionsLeft - 4;
        if (right - w < leftClearance + 4) {
            int maxRight = screen.width - screen.renderer.margin() - 8;
            int x = Math.min(maxRight - w, Math.max(leftClearance + 4, actionsLeft));
            draw(screen, clock, x + w, actionTop - 4);
        } else {
            draw(screen, clock, right, actionBottom);
        }
    }
}
