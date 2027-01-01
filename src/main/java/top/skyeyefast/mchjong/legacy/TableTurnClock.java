package top.skyeyefast.mchjong.legacy;

import static top.skyeyefast.mchjong.legacy.MahjongUi.*;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.I18n;
import top.skyeyefast.mchjong.engine.TimeControl;

/** Two-part move allowance and shared reserve clock with urgency color and tooltip. */
final class TableTurnClock {
    private static final int HEIGHT = 24;

    private TableTurnClock() {}

    static boolean active(TimeControl.Clock clock) { return clock != null && clock.active(); }

    private static String move(TimeControl.Clock clock) {
        return Integer.toString(clock.moveTicks() == 0 ? clock.reserveSeconds() : clock.moveSeconds());
    }

    private static String reserve(TimeControl.Clock clock) {
        return clock.moveTicks() == 0 || clock.reserveTicks() == 0 ? "" : "+" + clock.reserveSeconds();
    }

    /** As wide as the figures, so its tooltip does not answer over empty table. */
    private static int width(TimeControl.Clock clock) {
        var font = Minecraft.getMinecraft().fontRenderer;
        String reserve = reserve(clock);
        return font.getStringWidth(move(clock)) * 2 + (reserve.isEmpty() ? 0 : font.getStringWidth(reserve) + 3) + 6;
    }

    static void draw(TableScreen screen, TimeControl.Clock clock, int right, int bottom) {
        if (!active(clock)) return;
        var font = Minecraft.getMinecraft().fontRenderer;
        boolean usingReserve = clock.moveTicks() == 0, urgent = clock.moveTicks() + clock.reserveTicks() <= 100;
        String reserve = reserve(clock);
        int width = width(clock), y = bottom - HEIGHT, reserveX = right - 5 - font.getStringWidth(reserve);
        font.drawStringWithShadow(reserve, reserveX, y + 12, urgent ? NEGATIVE : GOLD);
        big(true, move(clock), reserveX - (reserve.isEmpty() ? 0 : 3), y + 4,
            urgent ? NEGATIVE : usingReserve ? GOLD : IVORY, 2, 1);
        if (screen.cover(right - width, y, width, HEIGHT))
            screen.hint(I18n.format("ui.mchjong.clock", clock.moveSeconds(), clock.reserveSeconds()));
    }

    /** Beside the actions, or above them where they reach to the controls at the left. */
    static void drawImmersive(TableScreen screen, TimeControl.Clock clock, ActionGrid actions, int actionsLeft, int leftClearance) {
        if (!active(clock)) return;
        int width = width(clock), right = actionsLeft - 4;
        if (right - width >= leftClearance + 4) {
            draw(screen, clock, right, actions.bottom());
            return;
        }
        // Above the strip, keep the clock between the center panel and the right-hand tile rail.
        int margin = screen.renderer.margin(), canvas = screen.width - 2 * margin;
        int x = Math.max(margin + canvas * 2 / 3 - width / 2, Math.max(leftClearance + 4, actionsLeft));
        draw(screen, clock, Math.min(screen.width - margin - 4, x + width), actions.top() - 4);
    }
}
