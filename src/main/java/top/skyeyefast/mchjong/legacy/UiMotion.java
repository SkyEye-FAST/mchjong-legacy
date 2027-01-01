package top.skyeyefast.mchjong.legacy;

import net.minecraft.client.Minecraft;

/**
 * Short interface motion: entrances slide and fade over at most 250 ms, lists stagger by about 55 ms. When animations
 * are turned off in the personal settings every progress value is complete, so content appears in its final state.
 */
final class UiMotion {
    static final long SLIDE = 240, STAGGER = 55;

    private UiMotion() {}

    /** Progress from 0 to 1 of a motion that started at {@code start} (Minecraft.getSystemTime). */
    static float progress(long start, long duration) {
        return TableSettings.get().animations ? progress(Minecraft.getSystemTime(), start, duration) : 1;
    }

    static float progress(long now, long start, long duration) {
        return duration <= 0 ? 1 : Math.clamp((now - start) / (float) duration, 0, 1);
    }

    /** Start time of the {@code index}th item in a list that enters one item after another. */
    static long stagger(long start, int index, long step) { return start + index * step; }

    /** Quintic deceleration: launches briskly and settles gently without a linear tail. */
    static float easeOut(float t) {
        float u = 1 - Math.clamp(t, 0, 1), square = u * u;
        return 1 - square * square * u;
    }

    /** Overshoots slightly before settling, for impacts such as stamps. */
    static float easeOutBack(float t) {
        float c = 1.70158f, u = Math.clamp(t, 0, 1) - 1;
        return 1 + (c + 1) * u * u * u + c * u * u;
    }

    /** Remaining sub-pixel offset of an element that travels {@code distance} while decelerating. */
    static float slideOffset(float progress, float distance) { return (1 - easeOut(progress)) * distance; }

    /** Eased fade-in factor that reaches full opacity before the slide finishes settling. */
    static float alpha(float progress) {
        float u = 1 - Math.min(1, Math.clamp(progress, 0, 1) * 1.35f);
        return 1 - u * u * u;
    }
}
