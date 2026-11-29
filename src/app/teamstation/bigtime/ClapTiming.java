package app.teamstation.bigtime;

/**
 * The arithmetic that places a clap on an audio sample. It has no Android dependencies, so it can be
 * exercised on a desktop JVM.
 *
 * Every value here is small and relative: how much audio is queued ahead of the speaker, and how
 * long until the clap. None of it grows with how long the clock has been running, so nothing can
 * wrap or overflow however many days the clapper stays on.
 */
final class ClapTiming {

    private static final long NANOS_PER_SECOND = 1_000_000_000L;

    private ClapTiming() {
    }

    /**
     * When the next frame written to the track will reach the speaker, on the
     * {@link System#nanoTime()} clock.
     *
     * @param framesWritten frames written so far, kept as an {@code int} that is allowed to wrap
     * @param stampFramePosition {@code AudioTimestamp.framePosition}: the frame at the speaker at
     *     {@code stampNanos}. Only its low 32 bits are meaningful, as the platform documents.
     */
    static long nextFramePlaysAt(int framesWritten, long stampFramePosition, long stampNanos,
            int rate) {
        // Both counts wrap at 32 bits, but their difference is the audio queued ahead of the
        // speaker, a fraction of a second, so the wrapped subtraction gives it exactly.
        int queued = Math.max(0, framesWritten - (int) stampFramePosition);
        return stampNanos + framesToNanos(queued, rate);
    }

    /** Frames in {@code nanos}, rounded down. {@code nanos} must be under a few seconds. */
    static int nanosToFrames(long nanos, int rate) {
        return (int) (nanos * rate / NANOS_PER_SECOND);
    }

    static long framesToNanos(int frames, int rate) {
        return frames * NANOS_PER_SECOND / rate;
    }
}
