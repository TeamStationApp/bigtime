package app.teamstation.bigtime;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.ViewConfiguration;
import android.widget.FrameLayout;

/**
 * The screen's root, and the invisible clap-volume slider on it. While the claps are on, a vertical
 * drag that starts in the middle 75% of the width sets the volume and shows a slider for it against
 * the left edge; once started, the drag can wander anywhere.
 * The knob moves twice as far as the finger. A drag that starts on the clap button takes over from
 * the tap, so the button does not toggle on release.
 */
public class SliderLayout extends FrameLayout {

    public interface Listener {
        void onVolumeChanged(int percent);
    }

    /** Width of the centred band a drag has to start in, so edge swipes still belong to the system. */
    private static final float START_BAND = 0.75f;
    /** Knob travel per unit of finger travel. */
    private static final float KNOB_SPEED = 2f;
    /** Slider length as a fraction of the screen height. */
    private static final float TRACK_FRACTION = 0.7f;
    private static final long HIDE_DELAY_MS = 1000;
    private static final long FADE_IN_MS = 120;
    private static final long FADE_OUT_MS = 250;
    /** Gap between the slider's backdrop and the left edge of the screen. */
    private static final float EDGE_MARGIN_DP = 16;

    private final float density;
    private final int touchSlop;
    private final Paint backdrop = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint knob = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint label = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();

    private Listener listener;
    /** Volume is only useful while the claps are on. */
    private boolean enabled;
    /** 0 to 100, kept fractional so a slow drag still accumulates. */
    private float value = 100f;
    private int reported = 100;
    /** 0 hidden, 1 fully shown. */
    private float alpha;
    private ValueAnimator fade;
    private boolean candidate;
    private boolean dragging;
    private float downX;
    private float downY;
    private float lastY;

    private final Runnable hide = new Runnable() {
        @Override
        public void run() {
            fadeTo(0f);
        }
    };

    public SliderLayout(Context context) {
        super(context);
        density = context.getResources().getDisplayMetrics().density;
        touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();

        backdrop.setColor(Color.BLACK);
        track.setColor(Color.GRAY);
        track.setStrokeCap(Paint.Cap.ROUND);
        track.setStrokeWidth(8 * density);
        fill.setColor(Color.WHITE);
        fill.setStrokeCap(Paint.Cap.ROUND);
        fill.setStrokeWidth(8 * density);
        knob.setColor(Color.WHITE);
        label.setColor(Color.WHITE);
        label.setTextAlign(Paint.Align.CENTER);
        label.setTextSize(18 * density);
    }

    public void setListener(Listener value) {
        listener = value;
    }

    /** Moves the slider to {@code percent} without telling the listener. */
    public void setVolume(int percent) {
        value = Math.max(0, Math.min(100, percent));
        reported = Math.round(value);
        invalidate();
    }

    /** Only while the claps are on; turning them off hides the slider at once. */
    public void setVolumeGestureEnabled(boolean on) {
        enabled = on;
        if (on) return;
        candidate = false;
        dragging = false;
        removeCallbacks(hide);
        fadeTo(0f);
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent ev) {
        return track(ev);
    }

    @Override
    public boolean onTouchEvent(MotionEvent ev) {
        boolean handled = track(ev);
        // Claim the stream on the down, or the moves that could start a drag never arrive here.
        return handled || (ev.getActionMasked() == MotionEvent.ACTION_DOWN && candidate);
    }

    private boolean track(MotionEvent ev) {
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                candidate = enabled && inStartBand(ev.getX());
                dragging = false;
                downX = ev.getX();
                downY = ev.getY();
                return false;
            }
            case MotionEvent.ACTION_MOVE: {
                if (!candidate) return false;
                if (!dragging) {
                    float dx = Math.abs(ev.getX() - downX);
                    float dy = Math.abs(ev.getY() - downY);
                    if (dy <= touchSlop || dy <= dx) return false;
                    dragging = true;
                    // Measure from here, so the slop does not land as a jump.
                    lastY = ev.getY();
                    removeCallbacks(hide);
                    fadeTo(1f);
                    return true;
                }
                float up = lastY - ev.getY();
                lastY = ev.getY();
                setValue(value + up * KNOB_SPEED / trackLength() * 100f);
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL: {
                boolean wasDragging = dragging;
                candidate = false;
                dragging = false;
                if (wasDragging) postDelayed(hide, HIDE_DELAY_MS);
                return wasDragging;
            }
            default:
                return dragging;
        }
    }

    private boolean inStartBand(float x) {
        float margin = getWidth() * (1f - START_BAND) / 2f;
        return x >= margin && x <= getWidth() - margin;
    }

    private void setValue(float next) {
        value = Math.max(0f, Math.min(100f, next));
        invalidate();
        int percent = Math.round(value);
        if (percent == reported) return;
        reported = percent;
        if (listener != null) listener.onVolumeChanged(percent);
    }

    private float trackLength() {
        return getHeight() * TRACK_FRACTION;
    }

    private void fadeTo(float target) {
        if (fade != null) fade.cancel();
        if (alpha == target) return;
        fade = ValueAnimator.ofFloat(alpha, target);
        fade.setDuration(target > 0f ? FADE_IN_MS : FADE_OUT_MS);
        fade.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator animation) {
                alpha = (Float) animation.getAnimatedValue();
                invalidate();
            }
        });
        fade.start();
    }

    /** Drawn over the children, so the slider sits on top of the clock digits. */
    @Override
    protected void dispatchDraw(Canvas canvas) {
        super.dispatchDraw(canvas);
        drawSlider(canvas);
    }

    private void drawSlider(Canvas canvas) {
        if (alpha <= 0f) return;

        float length = trackLength();
        float top = (getHeight() - length) / 2f;
        float bottom = top + length;
        float knobY = bottom - length * value / 100f;
        float knobRadius = 16 * density;
        float pad = 12 * density;
        String text = Math.round(value) + "%";
        Paint.FontMetrics fm = label.getFontMetrics();
        float labelBaseline = top - knobRadius - pad - fm.descent;

        // Sized for the widest label, "100%", so the slider does not shift as the number changes.
        float halfWidth = Math.max(knobRadius + pad, label.measureText("100%") / 2f + pad);
        float cx = EDGE_MARGIN_DP * density + halfWidth;
        box.set(cx - halfWidth, labelBaseline + fm.ascent - pad,
                cx + halfWidth, bottom + knobRadius + pad);
        backdrop.setAlpha((int) (170 * alpha));
        canvas.drawRoundRect(box, halfWidth, halfWidth, backdrop);

        track.setAlpha((int) (255 * alpha));
        canvas.drawLine(cx, top, cx, bottom, track);
        fill.setAlpha((int) (255 * alpha));
        canvas.drawLine(cx, knobY, cx, bottom, fill);
        knob.setAlpha((int) (255 * alpha));
        canvas.drawCircle(cx, knobY, knobRadius, knob);
        label.setAlpha((int) (255 * alpha));
        canvas.drawText(text, cx, labelBaseline, label);
    }
}
