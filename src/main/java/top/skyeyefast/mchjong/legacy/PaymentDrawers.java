package top.skyeyefast.mchjong.legacy;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import top.skyeyefast.mchjong.engine.FreePlaySession;
import top.skyeyefast.mchjong.engine.PaymentMedium;

/** A match owns its kit. The last row holds only deposits of 1,000-point sticks. */
final class PaymentDrawers {
    record View(long revision, List<Integer> values, List<Integer> counts) {}

    private final List<Integer> values;
    private final int[] counts;
    private final int seats;
    private long revision;

    PaymentDrawers(FreePlaySession session, int[] saved) {
        var kit = session.paymentMedium().startingKit(session.startingPaymentBalance(), false);
        values = kit.keySet().stream().sorted().toList();
        seats = session.capacity();
        counts = new int[(seats + 1) * values.size()];
        if (saved.length == 0) {
            for (int i = 0; i < seats * values.size(); i++) counts[i] = kit.get(values.get(i % values.size()));
        } else {
            if (saved.length != counts.length) throw new IllegalArgumentException("Incorrect payment drawer size");
            for (int i = 0; i < values.size(); i++) {
                long total = 0;
                for (int slot = i; slot < counts.length; slot += values.size()) {
                    if (saved[slot] < 0 || slot / values.size() == seats && values.get(i) != 1000 && saved[slot] != 0)
                        throw new IllegalArgumentException("Invalid payment stack");
                    total += saved[slot];
                }
                if (total != (long) seats * kit.get(values.get(i)))
                    throw new IllegalArgumentException("Unbalanced payment drawers");
            }
            System.arraycopy(saved, 0, counts, 0, counts.length);
        }
        publish(session);
    }

    int[] save() { return counts.clone(); }

    View view() { return new View(revision, values, Arrays.stream(counts).boxed().toList()); }

    boolean transfer(FreePlaySession session, int actor, long expected, int target, int column, int count) {
        if (expected != revision || actor < 0 || actor >= seats || target < 0 || target > seats
                || column < 0 || column >= values.size() || count <= 0) return false;
        // Selecting one's own seat withdraws from the shared centre.
        int source = target == actor ? seats : actor;
        if ((source == seats || target == seats) && values.get(column) != 1000) return false;
        int from = source * values.size() + column;
        if (counts[from] < count) return false;
        counts[from] -= count;
        counts[target * values.size() + column] += count;
        revision++;
        publish(session);
        return true;
    }

    private void publish(FreePlaySession session) {
        var balances = new ArrayList<Long>();
        for (int seat = 0; seat < seats; seat++) {
            long amount = 0;
            for (int i = 0; i < values.size(); i++) amount += (long) counts[seat * values.size() + i] * values.get(i);
            balances.add(amount);
        }
        session.updateHoldings(balances, session.paymentMedium() == PaymentMedium.POINT_STICKS
            ? counts[seats * values.size() + values.indexOf(1000)] : 0);
    }
}
