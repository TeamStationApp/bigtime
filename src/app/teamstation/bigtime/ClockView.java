package app.teamstation.bigtime;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.view.Choreographer;
import android.view.View;

import java.util.TimeZone;

/**
 * Draws HH:MM:SS.mmm on one line, scaled to fill the width, and repaints once
 * per display frame so the milliseconds actually move.
 */
public class ClockView extends View implements Choreographer.FrameCallback {

    /** Widest string the clock can ever show; monospace makes every digit equal. */
    private static final String WIDEST = "00:00:00.000";

    private static final long MS_PER_SECOND = 1000L;
    private static final long MS_PER_MINUTE = 60L * MS_PER_SECOND;
    private static final long MS_PER_HOUR = 60L * MS_PER_MINUTE;
    private static final long MS_PER_DAY = 24L * MS_PER_HOUR;

    /** Fraction of the width left empty so the text does not touch the edges. */
    private static final float SIDE_MARGIN = 0.02f;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

    /** Reused so a frame draw allocates nothing. */
    private final char[] buffer = "00:00:00.000".toCharArray();

    private float baselineY;
    private float centerX;
    private boolean running;

    /** Grey halfway between the black background and the white digits. */
    private static final int FLASH_COLOR = Color.rgb(128, 128, 128);
    private static final long FLASH_NANOS = 100_000_000L;
    /**
     * A frame drawn for vsync {@code t} reaches the glass about two refreshes later, so the flash
     * starts that far ahead of the clap to land on screen with the sound.
     */
    private static final int DISPLAY_LEAD_FRAMES = 2;

    public interface FlashListener {
        /** {@code shownNanos} estimates when the first grey frame reaches the screen. */
        void onFlashShown(int index, long shownNanos);
    }

    private volatile long flashAtNanos = Long.MIN_VALUE;
    private volatile int flashIndex;
    private int loggedFlashIndex;
    private long frameTimeNanos;
    private long frameIntervalNanos = 16_666_667L;
    private FlashListener flashListener;

    public void setFlashListener(FlashListener listener) {
        flashListener = listener;
    }

    /** Flash the background so it is on screen at {@code soundNanos}, on the nanoTime clock. */
    public void flashAt(int index, long soundNanos) {
        flashIndex = index;
        flashAtNanos = soundNanos;
    }

    public ClockView(Context context) {
        super(context);
        // Transparent over the black root, so a flash can be drawn over the whole screen.
        setBackgroundColor(Color.TRANSPARENT);
        setKeepScreenOn(true);

        paint.setColor(Color.WHITE);
        paint.setTypeface(Typeface.create(Typeface.MONOSPACE, Typeface.BOLD));
        paint.setTextAlign(Paint.Align.CENTER);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (w == 0 || h == 0) return;

        // Scale linearly off a probe size: text advance is proportional to text size.
        final float probe = 100f;
        paint.setTextSize(probe);
        float target = w * (1f - 2f * SIDE_MARGIN);
        float size = probe * target / paint.measureText(WIDEST);

        // Do not let a short, wide screen push the glyphs past the top or bottom.
        paint.setTextSize(size);
        Paint.FontMetrics fm = paint.getFontMetrics();
        float textHeight = fm.descent - fm.ascent;
        if (textHeight > h) {
            size *= h / textHeight;
            paint.setTextSize(size);
            fm = paint.getFontMetrics();
        }

        centerX = w / 2f;
        baselineY = (h - (fm.ascent + fm.descent)) / 2f;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        long shownAt = frameTimeNanos + DISPLAY_LEAD_FRAMES * frameIntervalNanos;
        long flashStart = flashAtNanos;
        if (frameTimeNanos != 0 && shownAt >= flashStart && shownAt < flashStart + FLASH_NANOS) {
            canvas.drawColor(FLASH_COLOR);
            int index = flashIndex;
            if (index != loggedFlashIndex) {
                loggedFlashIndex = index;
                if (flashListener != null) flashListener.onFlashShown(index, shownAt);
            }
        }
        long now = System.currentTimeMillis();

        // getOffset() covers the zone's DST rules at that instant, so this is
        // the wall-clock time the device would show.
        long local = now + TimeZone.getDefault().getOffset(now);
        long msOfDay = (local % MS_PER_DAY + MS_PER_DAY) % MS_PER_DAY;

        int hours = (int) (msOfDay / MS_PER_HOUR);
        int minutes = (int) (msOfDay % MS_PER_HOUR / MS_PER_MINUTE);
        int seconds = (int) (msOfDay % MS_PER_MINUTE / MS_PER_SECOND);
        int millis = (int) (msOfDay % MS_PER_SECOND);

        writeTwoDigits(hours, 0);
        writeTwoDigits(minutes, 3);
        writeTwoDigits(seconds, 6);
        buffer[9] = (char) ('0' + millis / 100);
        buffer[10] = (char) ('0' + millis / 10 % 10);
        buffer[11] = (char) ('0' + millis % 10);

        canvas.drawText(buffer, 0, buffer.length, centerX, baselineY, paint);
    }

    private void writeTwoDigits(int value, int at) {
        buffer[at] = (char) ('0' + value / 10);
        buffer[at + 1] = (char) ('0' + value % 10);
    }

    @Override
    public void doFrame(long frameTimeNanos) {
        if (!running) return;
        if (this.frameTimeNanos != 0) {
            long step = frameTimeNanos - this.frameTimeNanos;
            // Smoothed, and ignoring skipped frames, so one hitch does not move the lead.
            if (step > 4_000_000L && step < 40_000_000L) {
                frameIntervalNanos += (step - frameIntervalNanos) / 8;
            }
        }
        this.frameTimeNanos = frameTimeNanos;
        invalidate();
        Choreographer.getInstance().postFrameCallback(this);
    }

    /** Repaint every frame while visible; stop when the activity is not. */
    public void setRunning(boolean shouldRun) {
        if (shouldRun == running) return;
        running = shouldRun;
        if (shouldRun) {
            Choreographer.getInstance().postFrameCallback(this);
        } else {
            Choreographer.getInstance().removeFrameCallback(this);
        }
    }
}
