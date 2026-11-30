package app.teamstation.bigtime;

import android.app.Activity;
import android.graphics.Color;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;

public class MainActivity extends Activity {

    /** Clap volume on every fresh launch, 0 to 100. Not saved: a drag lasts until the next one. */
    private static final int LAUNCH_VOLUME = 50;

    private ClockView clock;
    private ClapButton clapButton;
    private ClapScheduler claps;
    private SliderLayout root;
    private final Runnable rehideSystemBars = new Runnable() {
        @Override
        public void run() {
            hideSystemBars();
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        clock = new ClockView(this);
        claps = new ClapScheduler(this, new ClapScheduler.Listener() {
            @Override
            public void onClapScheduled(int index, long soundNanos) {
                clock.flashAt(index, soundNanos);
            }
        });
        clock.setFlashListener(new ClockView.FlashListener() {
            @Override
            public void onFlashShown(int index, long shownNanos) {
                claps.logFlash(index, shownNanos);
            }
        });

        clapButton = new ClapButton(this);
        clapButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                setClapsOn(!clapButton.isOn());
            }
        });

        root = new SliderLayout(this);
        root.setBackgroundColor(Color.BLACK);
        root.setListener(new SliderLayout.Listener() {
            @Override
            public void onVolumeChanged(int percent) {
                claps.setVolume(percent);
            }
        });
        root.setVolume(LAUNCH_VOLUME);
        claps.setVolume(LAUNCH_VOLUME);
        root.addView(clock, matchParent());

        int size = (int) (72 * getResources().getDisplayMetrics().density);
        int margin = (int) (12 * getResources().getDisplayMetrics().density);
        FrameLayout.LayoutParams corner = new FrameLayout.LayoutParams(size, size, Gravity.BOTTOM | Gravity.END);
        corner.setMargins(margin, margin, margin, margin);
        root.addView(clapButton, corner);

        setContentView(root);
        hideSystemBars();

        // On at every launch, so the bench clock claps without a tap. `--ez claps false` over adb
        // starts it silent. onResume starts the scheduler.
        boolean clapsOn = getIntent() == null || getIntent().getBooleanExtra("claps", true);
        clapButton.setOn(clapsOn);
        root.setVolumeGestureEnabled(clapsOn);

        // The system can drop the hide flags and leave the navigation bar over the clock and the
        // clap button. Put them back shortly after; an edge swipe still shows the bars briefly.
        final View decor = getWindow().getDecorView();
        decor.setOnSystemUiVisibilityChangeListener(new View.OnSystemUiVisibilityChangeListener() {
            @Override
            public void onSystemUiVisibilityChange(int visibility) {
                if ((visibility & View.SYSTEM_UI_FLAG_FULLSCREEN) == 0) {
                    decor.removeCallbacks(rehideSystemBars);
                    decor.postDelayed(rehideSystemBars, 2000);
                }
            }
        });
    }

    private void setClapsOn(boolean on) {
        clapButton.setOn(on);
        claps.setEnabled(on);
        root.setVolumeGestureEnabled(on);
    }

    private static FrameLayout.LayoutParams matchParent() {
        return new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT);
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) hideSystemBars();
    }

    @Override
    protected void onResume() {
        super.onResume();
        hideSystemBars();
        clock.setRunning(true);
        if (clapButton.isOn()) claps.setEnabled(true);
    }

    @Override
    protected void onPause() {
        super.onPause();
        clock.setRunning(false);
        claps.setEnabled(false);
    }

    /** Full width for the digits, and the bars stay gone after a swipe. */
    private void hideSystemBars() {
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
    }
}
