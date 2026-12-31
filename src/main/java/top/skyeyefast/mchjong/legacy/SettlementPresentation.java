package top.skyeyefast.mchjong.legacy;

import net.minecraft.client.resources.I18n;
import top.skyeyefast.mchjong.engine.SettlementTiming;

/** Runs the shared local page sequence and single auto-acknowledge across all variants. */
final class SettlementPresentation {
    private final ResultReadout readout;
    private final boolean draw;
    private final long started;
    private TableResults.Page page;
    private long pageStarted;
    private boolean selected;
    private boolean acknowledged;
    private boolean standings;

    SettlementPresentation(ResultReadout readout, boolean draw, long now) {
        this.readout = readout;
        this.draw = draw;
        started = pageStarted = now;
        page = draw ? TableResults.Page.POINTS : TableResults.Page.HAND;
    }

    ResultReadout readout() { return readout; }
    TableResults.Page page() { return page; }
    long pageStarted() { return pageStarted; }
    long started() { return started; }
    boolean acknowledged() { return acknowledged; }

    private void show(TableResults.Page next, long now) {
        if (page == next) return;
        page = next;
        pageStarted = now;
    }

    private void acknowledge(Runnable send) {
        if (acknowledged) return;
        acknowledged = true;
        send.run();
    }

    void select(TableResults.Page next, long now, Runnable stopAudio, Runnable send) {
        readout.finish(now);
        stopAudio.run();
        selected = true;
        show(next, now);
        if (next == TableResults.Page.POINTS) acknowledge(send);
    }

    void showDraw(long now) { pageStarted = now; }

    boolean tick(SettlementTiming.View server, boolean revealing, long now, Runnable send) {
        if (server == null || revealing) return false;
        var before = page;
        if (server.standings() && !standings) {
            standings = true;
            if (!selected) show(TableResults.Page.MATCH, now);
        } else if (!acknowledged && (draw || readout.complete()
            && now - readout.pointsAt() >= SettlementTiming.DETAILS_HOLD_TICKS * 50L)) {
            if (!selected) show(TableResults.Page.POINTS, now);
            acknowledge(send);
        }
        return before != page;
    }

    void skip(long now, Runnable stopAudio, Runnable sendAck, Runnable sendVote) {
        if (standings || page == TableResults.Page.POINTS && acknowledged) {
            sendVote.run();
        } else if (!readout.complete()) {
            readout.finish(now);
            stopAudio.run();
        } else {
            selected = false;
            show(TableResults.Page.POINTS, now);
            acknowledge(sendAck);
        }
    }

    static String action(SettlementTiming.View server, boolean finished, boolean skipped) {
        if (skipped) return I18n.format("ui.mchjong.confirmed");
        if (server == null || server.stage() == SettlementTiming.Stage.PRESENTATION)
            return I18n.format("action.mchjong.skip_settlement");
        String key = server.standings() ? "ui.mchjong.lobby"
            : finished ? "ui.mchjong.final_scores" : "ui.mchjong.next_hand";
        return I18n.format(key, (server.ticks() + 19) / 20);
    }
}
