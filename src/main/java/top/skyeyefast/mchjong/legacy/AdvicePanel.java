package top.skyeyefast.mchjong.legacy;

import java.util.List;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import top.skyeyefast.mchjong.engine.ExternalBot;
import top.skyeyefast.mchjong.engine.RiichiAction;

/** Client-only advice of an external bot. A suggestion never sends a move on behalf of a player. */
final class AdvicePanel {
    private final TableScreen screen;
    private TableView view;
    private ExternalBot bot;
    private UUID pending;
    private int suggested = -1;
    private boolean requested, failed;

    AdvicePanel(TableScreen screen) { this.screen = screen; }

    static void receive(int window, UUID request, int index) {
        var mc = Minecraft.getMinecraft();
        mc.addScheduledTask(() -> {
            if (mc.currentScreen instanceof TableScreen screen && screen.inventorySlots.windowId == window)
                screen.advice.accept(request, index);
        });
    }

    void sync(TableView next) {
        var candidate = available(next);
        boolean same = view != null && view.riichi() != null && next.riichi() != null
            && next.incarnation().equals(view.incarnation())
            && next.riichi().tableId().equals(view.riichi().tableId())
            && next.riichi().decision() == view.riichi().decision();
        if (!same) requested = false;
        if (!same || candidate == null || !candidate.equals(bot)
                || !next.riichi().actions().equals(view.riichi().actions())) clear();
        view = next;
        bot = candidate;
    }

    private static ExternalBot available(TableView view) {
        var game = view.riichi();
        var service = view.botService();
        if (game == null || service == null || !service.adviceEnabled() || !service.advicePositionReady()
                || game.viewerSeat() < 0 || game.actions().isEmpty() || game.exitVote() != null
                || game.seats().get(game.viewerSeat()).bot() || view.paused() || view.settlement()) return null;
        return game.externalBots().stream().filter(bot -> bot.supports(game.rules())).findFirst().orElse(null);
    }

    private void accept(UUID request, int index) {
        if (!request.equals(pending) || bot == null) return;
        pending = null;
        if (index >= 0 && index < view.riichi().actions().size()) suggested = index;
        else failed = true;
        screen.renderer.invalidate();
    }

    void clear() {
        pending = null;
        suggested = -1;
        failed = false;
    }

    boolean offered() { return bot != null; }
    boolean showing() { return pending != null || suggested >= 0; }
    boolean failed() { return failed; }
    /** A decision is put to the bot only once. */
    boolean requested() { return requested; }

    void toggle() {
        if (showing()) {
            clear();
            return;
        }
        if (bot == null || requested) return;
        requested = true;
        pending = UUID.randomUUID();
        BotAdvice.request(screen.inventorySlots.windowId, view, pending, bot.id());
    }

    boolean recommends(int index) { return index >= 0 && suggested == index; }

    /** The hand tiles of a suggested discard or riichi, which stand out in the hand itself. */
    List<Integer> tiles() {
        if (suggested < 0) return List.of();
        var action = view.riichi().actions().get(suggested);
        return action.type() == RiichiAction.Type.DISCARD || action.type() == RiichiAction.Type.RIICHI ? action.tiles() : List.of();
    }
}
