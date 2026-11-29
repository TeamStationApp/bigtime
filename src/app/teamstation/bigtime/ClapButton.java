package app.teamstation.bigtime;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.view.View;

/**
 * The clapperboard toggle in the bottom-right corner. Off by default, drawn dimmed with a red
 * slash through it; tapping turns the claps on and shows it at full strength.
 */
public class ClapButton extends View {

    /** Clapper board, U+1F3AC. */
    private static final String GLYPH = "🎬";

    private final Paint glyph = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint slash = new Paint(Paint.ANTI_ALIAS_FLAG);
    private boolean on;

    public ClapButton(Context context) {
        super(context);
        glyph.setTextAlign(Paint.Align.CENTER);
        slash.setColor(Color.rgb(230, 40, 40));
        slash.setStrokeCap(Paint.Cap.ROUND);
        setClickable(true);
        updateDescription();
    }

    public void setOn(boolean value) {
        on = value;
        updateDescription();
        invalidate();
    }

    public boolean isOn() {
        return on;
    }

    private void updateDescription() {
        setContentDescription(on ? "Clapperboard on" : "Clapperboard off");
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float w = getWidth();
        float h = getHeight();
        float size = Math.min(w, h) * 0.7f;
        glyph.setTextSize(size);
        glyph.setAlpha(on ? 255 : 110);
        Paint.FontMetrics fm = glyph.getFontMetrics();
        float baseline = h / 2f - (fm.ascent + fm.descent) / 2f;
        canvas.drawText(GLYPH, w / 2f, baseline, glyph);
        if (!on) {
            slash.setStrokeWidth(size * 0.09f);
            float inset = Math.min(w, h) * 0.18f;
            canvas.drawLine(inset, inset, w - inset, h - inset, slash);
        }
    }
}
