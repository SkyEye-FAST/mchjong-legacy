package top.skyeyefast.mchjong.legacy;

import java.util.List;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.I18n;
import top.skyeyefast.mchjong.engine.ExternalBot;
import top.skyeyefast.mchjong.engine.RiichiAction;

/** Client-only advice display. A suggestion never sends a move on behalf of a player. */
final class AdvicePanel {
    private final TableScreen screen;
    private TableView view;
    private ExternalBot bot;
    private UUID pending;
    private int suggested = -1;
    private boolean failed;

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
        if (candidate == null || !candidate.equals(bot) || view == null || view.riichi() == null
                || !next.incarnation().equals(view.incarnation())
                || !next.riichi().tableId().equals(view.riichi().tableId())
                || next.riichi().decision() != view.riichi().decision()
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
    }

    boolean clear() {
        boolean active = pending != null || suggested >= 0 || failed;
        pending = null;
        suggested = -1;
        failed = false;
        return active;
    }

    private void toggle() {
        if (clear() || bot == null) return;
        pending = UUID.randomUUID();
        BotAdvice.request(screen.inventorySlots.windowId, view, pending, bot.id());
    }

    boolean recommends(int index) { return index >= 0 && suggested == index; }
    List<Integer> tiles() { return suggested < 0 ? List.of() : view.riichi().actions().get(suggested).tiles(); }

    void draw(int right, int y) {
        if (view == null || view.botService() == null) return;
        var service = view.botService();
        if (bot != null) {
            String label = I18n.format("ui.mchjong.bot_advice");
            if (pending != null) label += "...";
            else if (suggested >= 0) {
                RiichiAction action = view.riichi().actions().get(suggested);
                label += ": " + I18n.format(action.translationKey());
            } else if (failed) label += " !";
            int width = Math.min(screen.width / 3, Minecraft.getMinecraft().fontRenderer.getStringWidth(label) + 14);
            var style = failed ? MahjongUi.Style.DANGER : suggested >= 0 ? MahjongUi.Style.PRIMARY : MahjongUi.Style.TILE;
            boolean hover = screen.target(right - width, y, width, 19, this::toggle);
            MahjongUi.button(right - width, y, width, 19, label, style, hover);
            if (hover) {
                String tip = failed ? I18n.format("ui.mchjong.bot_advice_unavailable") : bot.name();
                screen.drawHoveringText(List.of(tip), right - width / 2, y + 20);
            }
            y += 22;
        }
        for (int seat = 0; seat < service.seatErrors().size(); seat++) {
            String error = service.seatErrors().get(seat);
            if (error == null) continue;
            String message = screen.name(seat) + ": " + I18n.format("bot.mchjong.service." + error);
            int width = screen.width / 3;
            MahjongUi.centered(message, right - width / 2, y, width, MahjongUi.NEGATIVE);
            break;
        }
    }
}
