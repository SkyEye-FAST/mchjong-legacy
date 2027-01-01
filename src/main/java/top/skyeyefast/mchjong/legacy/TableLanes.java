package top.skyeyefast.mchjong.legacy;

import top.skyeyefast.mchjong.legacy.RiichiDrawReveal.Rect;

/**
 * Where the controls of a seated player stand around the hand on the table: the action buttons, below them the turn
 * clock, and above them the row of the calculator and the wait display.
 */
record TableLanes(int actions, int clock, int hints) {
    private static final int CLOCK = 28, HINTS = 22;

    /** @param information where the header and the seat cards end */
    static TableLanes riichi(Rect hand, int information, int actionHeight, boolean washizu, boolean calls, int height) {
        if (hand == null) hand = new Rect(0, height - 24, 0, 0);
        int bottom = hand.top() - 6;
        if (bottom - CLOCK - actionHeight < information + 4 && hand.bottom() + 6 + actionHeight + CLOCK <= height - 24)
            bottom = height - 24;
        // Keep a stable clock lane even between turns, so controls never jump as time expires.
        bottom = Math.max(bottom, information + 4 + actionHeight + CLOCK);
        int top = bottom - CLOCK - actionHeight;
        // Keep the call buttons below the seated hand so both glass rails and the focused discard stay in view.
        if (washizu && calls && hand.bottom() + 3 + actionHeight <= height - 4) top = height - 4 - actionHeight;
        int anchor = washizu && top >= hand.bottom() ? hand.top() - 34 : top;
        return new TableLanes(top, bottom, Math.max(information + 4, anchor - HINTS));
    }

    static TableLanes chinese(Rect hand, int information, int actionHeight, boolean clock, int height) {
        int bottom = hand == null || hand.top() < 196 && hand.bottom() + 90 <= height - 24 ? height - 24
            : Math.max(190, Math.min(height - 24, hand.top() - 6));
        int lane = clock ? CLOCK : 0;
        bottom = Math.max(bottom, information + 4 + actionHeight + lane);
        int top = bottom - lane - actionHeight;
        return new TableLanes(top, bottom, top - HINTS);
    }
}
