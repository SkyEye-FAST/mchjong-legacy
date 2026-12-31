package top.skyeyefast.mchjong.legacy;

import java.util.List;
import java.util.UUID;

/** One outstanding action per authoritative choice set; heartbeats are not acknowledgements. */
final class ActionDecision {
    private UUID incarnation;
    private int viewer = -1;
    private long decision;
    private List<TableView.Action> actions;
    private boolean pending;

    boolean pending() { return pending; }

    /**
     * Accepts a snapshot. Returns whether local selection and pending state must reset.
     * An unchanged choice set keeps the outstanding request pending across heartbeat updates.
     */
    boolean receive(TableView next) {
        if (next == null || next.game() == null) {
            boolean had = actions != null;
            incarnation = null;
            viewer = -1;
            decision = 0;
            actions = null;
            pending = false;
            return had;
        }
        boolean changed = !sameDecision(next);
        if (changed) {
            pending = false;
            incarnation = next.incarnation();
            viewer = next.viewer();
            decision = next.game().decision();
            actions = List.copyOf(next.game().actions());
        }
        return changed;
    }

    /** Marks one request pending if the offered choice set is current and the index is valid. */
    boolean submit(TableView offered, int index) {
        if (pending || offered == null || offered.game() == null || !sameDecision(offered)
                || index < 0 || index >= offered.game().actions().size()) {
            return false;
        }
        pending = true;
        return true;
    }

    private boolean sameDecision(TableView view) {
        return actions != null && view != null && view.game() != null
            && incarnation.equals(view.incarnation())
            && viewer == view.viewer()
            && decision == view.game().decision()
            && actions.equals(view.game().actions());
    }
}
