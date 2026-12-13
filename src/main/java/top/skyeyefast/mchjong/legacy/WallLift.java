package top.skyeyefast.mchjong.legacy;

import top.skyeyefast.mchjong.engine.TableSession;

/** Wall lift and packet timing from the main client's WallLift. */
final class WallLift implements TableDeal {
    static final double DEPTH = .32;
    static final long DURATION = 360;
    static final long FLIGHT_DURATION = 300;
    private static final long STAGGER_STEP = 8;
    private static final int STAGGER_SLOTS = 18;
    private static final long STANDARD_FIRST_FLIGHT = 480;
    private static final long STANDARD_PACKET_STEP = 110;
    private static final long QUICK_PACKET_STEP = 30;
    private static final long TILE_STEP = 12;

    record DealSchedule(long durationMillis, long firstFlightMillis, long packetStepMillis) {}

    static DealSchedule dealSchedule(int dealTicks) {
        long duration = Math.max(0L, dealTicks * 50L);
        if (duration <= 0) return new DealSchedule(0, 0, 0);
        if (duration <= TableSession.QUICK_DEAL_TICKS * 50L)
            return new DealSchedule(duration, DURATION, QUICK_PACKET_STEP);
        return new DealSchedule(duration, STANDARD_FIRST_FLIGHT, STANDARD_PACKET_STEP);
    }

    static long dealFlightStart(DealSchedule schedule, long started, int packets, int players, int offset, int index) {
        int count = packets * 4, last = (packets + 1) * players;
        int packet = index < count ? index / 4 * players + offset : index == count ? packets * players + offset : last;
        // Sixteen-tile hands need more packets; tighter spacing keeps the last flight inside the deal.
        long step = Math.min(schedule.packetStepMillis(),
            Math.max(0, schedule.durationMillis() - schedule.firstFlightMillis() - FLIGHT_DURATION) / last);
        return started + schedule.firstFlightMillis() + packet * step + (index < count ? index % 4 * TILE_STEP : 0);
    }

    static long delay(int index) {
        return index % STAGGER_SLOTS * STAGGER_STEP;
    }

    static long finish(long started) {
        return started + (STAGGER_SLOTS - 1) * STAGGER_STEP + DURATION;
    }

    static double offset(long started, long now) {
        return -DEPTH * (1 - ImmersiveMotion.smooth((now - started) / (double) DURATION));
    }


    final long started;
    private final DealSchedule schedule;
    private final TableBoardState state;

    WallLift(TableBoardState state, long now, int duration, int remaining) {
        this.state = state;
        started = now - (duration - remaining) * 50L;
        schedule = dealSchedule(duration);
    }

    @Override public boolean dealing(long now) { return now < started + schedule.durationMillis(); }

    @Override public double dealProgress(int seat, int index, long now) {
        if (!dealing(now)) return 1;
        int players = state.players(), offset = Math.floorMod(seat - state.dealer(), players);
        int packets = state.seats().get(seat).concealedHandSize() / 4;
        long start = dealFlightStart(schedule, started, packets, players, offset, index);
        return Math.clamp((now - start) / (double) FLIGHT_DURATION, 0, 1);
    }
}
