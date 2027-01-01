package top.skyeyefast.mchjong.legacy;

import static net.minecraft.client.resources.I18n.format;
import static top.skyeyefast.mchjong.legacy.MahjongUi.*;
import static top.skyeyefast.mchjong.legacy.TableNetwork.Kind.*;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.settings.KeyBinding;
import top.skyeyefast.mchjong.engine.MatchAutomation;

/** Buttons always reflect the preferences returned for this seat; a request is not an optimistic toggle. */
final class TableAutomation extends Gui {
    private record Option(String key, boolean enabled, KeyBinding keybind, TableNetwork.Kind kind, int index, long token) {}

    private final TableScreen screen;
    private boolean expanded;
    private long pendingUntil;

    TableAutomation(TableScreen screen) { this.screen = screen; }

    void received() { pendingUntil = 0; }

    int occupiedWidth(TableView view) {
        if (options(view).isEmpty()) return 0;
        boolean immersive = screen.renderer.controller.immersive();
        return (expanded ? Math.clamp((screen.width - 28) / 3, 96, 124) : (immersive ? 20 : 24)) + 8;
    }

    int immersiveRight(TableView view) {
        int base = screen.renderer.margin() + 4;
        if (options(view).isEmpty()) return base;
        return base + (expanded ? Math.clamp((screen.width - 28) / 3, 96, 124) : 20);
    }

    private List<Option> options(TableView view) {
        if (!screen.showsPlay() || view.viewer() < 0) return List.of();
        if (view.freePlay() != null)
            return List.of(new Option("ui.mchjong.auto_sort", screen.freePlayOrder.autoSort(), null, null, -1, 0));
        var result = new ArrayList<Option>(5);
        // Chinese hands are sorted by the client alone, so the toggle is also there at ordinary tables and during a pause.
        if (view.scored() != null)
            result.add(new Option("ui.mchjong.auto_sort", screen.chineseOrder.autoSort(), null, null, -1, 0));
        if (view.automation() == null || view.paused()) return result;
        var riichi = view.riichi();
        var auto = riichi == null ? null : riichi.autoPlay();
        if (auto != null) result.add(new Option("ui.mchjong.auto_sort", auto.sort(), null, RIICHI_CONTROL, 0, riichi.decision()));
        for (var option : MatchAutomation.Option.values()) {
            var binding = switch (option) {
                case WIN -> TableKeys.WIN;
                case NO_CALLS -> TableKeys.NO_CALLS;
                case DISCARD -> TableKeys.DISCARD;
            };
            String key = switch (option) {
                case WIN -> "ui.mchjong.auto_win";
                case NO_CALLS -> "ui.mchjong.no_calls";
                case DISCARD -> "ui.mchjong.auto_discard";
            };
            result.add(new Option(key, view.automation().enabled(option), binding, AUTOMATION, option.ordinal(), view.matchDecision()));
        }
        if (auto != null && riichi.rules().sanma())
            result.add(new Option("ui.mchjong.auto_kita", auto.kita(), null, RIICHI_CONTROL, 1, riichi.decision()));
        return result;
    }

    boolean shortcut(TableView view, int key) {
        for (var option : options(view)) {
            if (option.keybind() != null && option.keybind().isActiveAndMatches(key)) {
                send(view, option);
                return true;
            }
        }
        return false;
    }

    private void send(TableView view, Option option) {
        if (option.kind() == null) {
            screen.toggleAutoSort();
            return;
        }
        if (!screen.acceptsKeys()) return;
        if (Minecraft.getSystemTime() < pendingUntil) return;
        pendingUntil = Minecraft.getSystemTime() + 1500;
        TableNetwork.choose(screen.inventorySlots.windowId, view.incarnation(), option.kind(), option.token(),
            option.index(), List.of(option.enabled() ? 0 : 1));
    }

    /** Returns where the column ends. */
    int draw(TableView view) {
        var options = options(view);
        if (options.isEmpty()) return 0;
        boolean immersive = screen.renderer.controller.immersive();
        int x = immersive ? screen.renderer.margin() + 4 : 8;
        int width = expanded ? Math.clamp((screen.width - 28) / 3, 96, 124) : immersive ? 20 : 24;
        boolean labels = screen.renderer.controller.settings.faceViewer;
        boolean seatCards = screen.renderer.controller.settings.show(TableSettings.Information.SEAT_CARDS);
        int anchor = !seatCards ? (immersive ? screen.renderer.top() + 52 : 42)
            : TableHud.leftSeatTop(screen.renderer, labels) + (labels ? 38 : 28) + 6;
        int limit = immersive ? screen.renderer.top() + (int) (626 * screen.renderer.scale()) - 4 : screen.height - 17;
        int step = Math.clamp((limit - (immersive ? anchor : 105)) / (options.size() + 1), 11, 15);
        int total = step * (options.size() + 1);
        int top = immersive ? Math.min(anchor, limit - total) : limit - total;
        int bottom = top + total;
        groove(x, top - 2, width, total + 4, false, false);
        String tip = null;
        for (int i = 0; i < options.size(); i++) {
            var option = options.get(i);
            int y = top + i * step;
            if (screen.toggle(x + 2, y, width - 4, step, () -> send(view, option))) {
                drawRect(x + 2, y, x + width - 2, y + step, HOVER);
                tip = format(option.key()) + "   " + format(option.enabled() ? "options.on" : "options.off");
                if (option.keybind() != null && option.keybind().getKeyCode() != 0)
                    tip += "\n" + format("ui.mchjong.shortcut", option.keybind().getDisplayName());
            }
            centered(format(option.key() + (expanded ? "" : ".short")), x + width / 2, y + (step - 8) / 2,
                width - 6, option.enabled() ? POSITIVE : MUTED);
        }
        int strip = bottom - step;
        if (screen.toggle(x + 2, strip, width - 4, step, () -> expanded = !expanded)) {
            drawRect(x + 2, strip, x + width - 2, bottom, HOVER);
            tip = format(expanded ? "ui.mchjong.automation_hide" : "ui.mchjong.automation_show");
        }
        (expanded ? Icon.LEFT : Icon.RIGHT).draw(x + width / 2 - 2, strip + (step - 7) / 2, MUTED);
        if (tip != null) screen.hint(tip);
        return bottom + 2;
    }
}
