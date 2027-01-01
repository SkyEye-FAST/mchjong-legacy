package top.skyeyefast.mchjong.legacy;

import java.util.Arrays;
import java.util.List;
import top.skyeyefast.mchjong.engine.RiichiView;
import top.skyeyefast.mchjong.engine.ScoreAnnouncements;
import top.skyeyefast.mchjong.engine.SettlementTiming;

/** Client presentation timeline: one scoring row/recording at a time, then points, then limit seal. */
public final class ResultReadout {
    public enum Stage { YAKU, POINTS, LIMIT, NEXT_WINNER, COMPLETE }
    public record Event(Stage stage, int winner, String voice) {}
    public static final long POINTS_HOLD_MILLIS = 750;
    private static final long YAKU_PAUSE_MILLIS = 300;
    /** The Riichi hand this belongs to; null for the silent readout of another settlement. */
    private final RiichiView source;
    private final List<List<String>> rows;
    private final List<String> limits;
    private final int[] visible;
    private final long[] scored;
    private final long[][] shown;
    private final long[] gradedAt;
    private final boolean[] graded;
    private int winner;
    private Stage stage = Stage.YAKU;
    private boolean complete;
    private long next, quietSince = -1, pointsAt = -1, winnerReadyAt = -1;

    ResultReadout(RiichiView view, long now) {
        this(view, view.wins().stream().map(win -> ScoreAnnouncements.rows(view, win).stream().map(ScoreAnnouncements.Row::voice).toList()).toList(),
            view.wins().stream().map(win -> ScoreAnnouncements.limit(win.score(), win.seat() == view.dealer())).toList(), now);
    }

    ResultReadout(TableResultState state, long now) {
        this(state.wins().stream().map(w -> w.rows().stream().map(TableResultState.Row::voice).toList()).toList(),
            state.wins().stream().map(TableResultState.Win::limitVoice).toList(), now);
    }

    ResultReadout(List<List<String>> rows, List<String> limits, long now) { this(null, rows, limits, now); }

    private ResultReadout(RiichiView source, List<List<String>> rows, List<String> limits, long now) {
        this.source = source;
        this.rows = rows.stream().map(list -> list.stream().toList()).toList();
        this.limits = limits.stream().toList();
        visible = new int[rows.size()];
        scored = new long[rows.size()];
        graded = new boolean[rows.size()];
        shown = rows.stream().map(list -> new long[list.size()]).toArray(long[][]::new);
        gradedAt = new long[rows.size()];
        Arrays.fill(scored, -1);
        next = now + 400;
        if (rows.isEmpty()) finish(now);
    }

    public boolean matches(RiichiView view) {
        return source != null && view != null && source.tableId().equals(view.tableId()) && source.handNumber() == view.handNumber()
            && source.viewerSeat() == view.viewerSeat() && source.wins().equals(view.wins())
            && (view.phase() == RiichiView.Phase.HAND_END || view.phase() == RiichiView.Phase.MATCH_END);
    }

    public int winner() { return winner; }
    public boolean complete() { return complete; }
    public int visibleRows(int index) { return index >= 0 && index < visible.length ? visible[index] : 0; }
    public long scoredAt(int index) { return index >= 0 && index < scored.length ? scored[index] : -1; }
    public long pointsAt() { return pointsAt; }
    public Stage stage() { return stage; }
    public boolean limitVisible(int index) { return index >= 0 && index < graded.length && graded[index]; }

    /** When a scoring row appeared; 0 when shown without a reveal (for example after skipping). */
    public long rowShownAt(int index, int row) {
        return index >= 0 && index < shown.length && row >= 0 && row < shown[index].length ? shown[index][row] : 0;
    }

    /** When the limit grade appeared; 0 when shown without a reveal. */
    public long limitShownAt(int index) { return index >= 0 && index < gradedAt.length ? gradedAt[index] : 0; }

    /** One event per tick. Silence is measured after playback, including long recordings. */
    public Event tick(long now, boolean speaking) {
        if (complete) return null;
        if (speaking) { quietSince = -1; return null; }
        if (quietSince < 0) quietSince = now;
        if (now < next) return null;
        if (stage == Stage.YAKU || stage == Stage.NEXT_WINNER) {
            if (visible[winner] < rows.get(winner).size()) {
                stage = Stage.YAKU;
                next = now + 750;
                quietSince = -1;
                shown[winner][visible[winner]] = now;
                return new Event(stage, winner, rows.get(winner).get(visible[winner]++));
            }
            if (now - quietSince < YAKU_PAUSE_MILLIS) return null;
            scored[winner] = now;
            stage = Stage.POINTS;
            next = now + POINTS_HOLD_MILLIS;
            return new Event(stage, winner, null);
        }
        if (stage == Stage.POINTS && limits.get(winner) != null) {
            stage = Stage.LIMIT;
            graded[winner] = true;
            gradedAt[winner] = now;
            next = now + 900;
            quietSince = -1;
            return new Event(stage, winner, limits.get(winner));
        }
        if (stage == Stage.LIMIT && now - quietSince < 250) return null;
        if (winner + 1 < visible.length) {
            if (winnerReadyAt < 0) winnerReadyAt = now;
            if (now - winnerReadyAt < SettlementTiming.DETAILS_HOLD_TICKS * 50L) return null;
            winnerReadyAt = -1;
            winner++;
            stage = Stage.NEXT_WINNER;
            next = now + 350;
            return new Event(stage, winner, null);
        }
        finish(now);
        return new Event(Stage.COMPLETE, winner, null);
    }

    public void finish(long now) {
        if (complete) return;
        for (int i = 0; i < visible.length; i++) {
            visible[i] = rows.get(i).size();
            if (scored[i] < 0) scored[i] = now;
            graded[i] = limits.get(i) != null;
        }
        stage = Stage.COMPLETE;
        complete = true;
        pointsAt = now;
    }
}
