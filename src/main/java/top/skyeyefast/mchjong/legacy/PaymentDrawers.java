package top.skyeyefast.mchjong.legacy;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import top.skyeyefast.mchjong.engine.FreePlaySession;
import top.skyeyefast.mchjong.engine.PaymentMedium;
import top.skyeyefast.mchjong.engine.TableSession;

/**
 * Each count is a claim on a physical stick/card in a locked case. The original named stacks stay in that
 * case throughout the match: ending, unloading or breaking a table can never mint another copy of the kit.
 * Pre-equipment free-play saves keep their existing virtual kit and serialized row format.
 */
final class PaymentDrawers {
    record View(long revision, List<Integer> values, List<Integer> counts, PaymentMedium medium,
                List<Long> holdings, int centre, boolean reserve) {}

    private final PaymentMedium medium;
    private final List<Integer> values;
    private final int[] counts;
    private final int seats, reserveStart;
    private final boolean reserve;
    private long revision;

    PaymentDrawers(TableSession session, int[] saved) {
        this(session.paymentMedium(), session.startingPaymentBalance(), session.capacity(),
            !(session instanceof FreePlaySession) && session.requiresPaymentReserve(), saved);
        publish(session);
    }

    PaymentDrawers(PaymentMedium medium, int balance, int seats, boolean reserve, int[] saved) {
        this.medium = medium;
        this.seats = seats;
        this.reserve = reserve;
        var kit = medium.startingKit(balance, reserve);
        values = kit.keySet().stream().sorted().toList();
        reserveStart = (seats + 1) * values.size();
        counts = new int[reserveStart + (reserve ? seats : 0)];
        if (saved.length == 0) {
            for (int i = 0; i < seats * values.size(); i++) {
                int value = values.get(i % values.size());
                if (value > 0) counts[i] = kit.get(value);
            }
            if (reserve) Arrays.fill(counts, reserveStart, counts.length, 1);
            return;
        }
        if (saved.length != counts.length) throw new IllegalArgumentException("Incorrect payment drawer size");
        for (int i = 0; i < values.size(); i++) {
            long total = 0;
            for (int slot = i; slot < reserveStart; slot += values.size()) {
                if (saved[slot] < 0 || slot / values.size() == seats && values.get(i) != 1000 && saved[slot] != 0)
                    throw new IllegalArgumentException("Invalid payment stack");
                total += saved[slot];
            }
            if (values.get(i) < 0) for (int slot = reserveStart; slot < counts.length; slot++) {
                if (saved[slot] < 0 || saved[slot] > 1) throw new IllegalArgumentException("Invalid payment reserve");
                total += saved[slot];
            }
            if (total != (long) seats * kit.get(values.get(i)))
                throw new IllegalArgumentException("Unbalanced payment drawers");
        }
        System.arraycopy(saved, 0, counts, 0, counts.length);
    }

    int[] save() { return counts.clone(); }
    long revision() { return revision; }
    PaymentMedium medium() { return medium; }
    List<Integer> values() { return values; }
    int seatCount(int seat, int value) {
        int col = values.indexOf(value);
        if (col < 0 || seat < 0 || seat >= seats) return 0;
        return counts[seat * values.size() + col];
    }
    boolean hasReserve(int seat) {
        return reserve && seat >= 0 && seat < seats && counts[reserveStart + seat] != 0;
    }

    View view(int viewer) {
        // Opponents' balances are public, their exact denominations are not.
        int[] visible = new int[values.size()];
        boolean seated = viewer >= 0 && viewer < seats;
        if (seated) System.arraycopy(counts, viewer * values.size(), visible, 0, visible.length);
        return new View(revision, values, Arrays.stream(visible).boxed().toList(), medium, balances(), centre(),
            seated && reserve && counts[reserveStart + viewer] != 0);
    }

    boolean transfer(int actor, long expected, int target, int column, int count) {
        if (expected != revision || actor < 0 || actor >= seats || target < 0 || target > seats
                || column < 0 || column >= values.size() || count <= 0) return false;
        int value = values.get(column);
        int from = actor * values.size() + column;
        if (target == actor) {
            if (value == 1000) from = seats * values.size() + column;
            else if (reserve && value == medium.reserveValue()) from = reserveStart + actor;
            else return false;
        }
        if (target == seats && value != 1000 || counts[from] < count) return false;
        counts[from] -= count;
        counts[target * values.size() + column] += count;
        revision++;
        return true;
    }

    boolean payExact(int actor, long expected, int target, int amount) {
        if (expected != revision || actor < 0 || actor >= seats || target < 0 || target >= seats
                || actor == target || amount <= 0) return false;
        var owned = new ArrayList<Integer>(values.size());
        for (int i = 0; i < values.size(); i++) owned.add(counts[actor * values.size() + i]);
        int[] plan = exactPlan(values, owned, amount);
        if (plan == null) return false;
        for (int i = 0; i < values.size(); i++) {
            if (plan[i] <= 0) continue;
            counts[actor * values.size() + i] -= plan[i];
            counts[target * values.size() + i] += plan[i];
        }
        revision++;
        return true;
    }

    static int maxPayable(List<Integer> values, List<Integer> counts, int amount) {
        return exactPlan(values, counts, amount) != null ? amount : 0;
    }

    private static int[] exactPlan(List<Integer> values, List<Integer> counts, int amount) {
        if (amount <= 0 || values.size() != counts.size()) return null;
        int unit = 0;
        for (int v : values) {
            if (v > 0) unit = unit == 0 ? v : gcd(unit, v);
        }
        if (unit <= 0 || amount % unit != 0) return null;
        int target = amount / unit;
        if (target > 100_000) return null;
        int[] source = new int[target + 1];
        Arrays.fill(source, -1);
        source[0] = -2;
        for (int i = 0; i < values.size(); i++) {
            int val = values.get(i);
            int cnt = counts.get(i);
            if (val <= 0 || cnt <= 0) continue;
            int step = val / unit;
            for (int copy = 0; copy < cnt && source[target] < 0; copy++) {
                for (int sum = target; sum >= step; sum--) {
                    if (source[sum] == -1 && source[sum - step] != -1) source[sum] = i;
                }
            }
        }
        if (source[target] < 0) return null;
        int[] plan = new int[values.size()];
        for (int rem = target; rem > 0; ) {
            int i = source[rem];
            plan[i]++;
            rem -= values.get(i) / unit;
        }
        return plan;
    }

    private static int gcd(int a, int b) {
        while (b != 0) {
            int t = a % b;
            a = b;
            b = t;
        }
        return Math.abs(a);
    }

    int centre() {
        return medium == PaymentMedium.POINT_STICKS ? counts[seats * values.size() + values.indexOf(1000)] : 0;
    }

    private List<Long> balances() {
        var balances = new ArrayList<Long>();
        for (int seat = 0; seat < seats; seat++) {
            long amount = 0;
            for (int i = 0; i < values.size(); i++) amount += (long) counts[seat * values.size() + i] * values.get(i);
            balances.add(amount);
        }
        return balances;
    }

    void publish(TableSession session) {
        // Scored games own their points. Manual payments must never override an engine result.
        if (session instanceof FreePlaySession free) free.updateHoldings(balances(), centre());
    }
}
