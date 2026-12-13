package top.skyeyefast.mchjong.engine;

/** Exposes the engine's persisted advancement eligibility flag to the Legacy archive boundary. */
public final class LegacyDebug {
    private LegacyDebug() {}

    public static boolean tainted(TableSession session) { return session.debugTainted; }
}
