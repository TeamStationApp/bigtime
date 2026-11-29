package app.teamstation.bigtime;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTimestamp;
import android.media.AudioTrack;
import android.os.Process;
import android.util.Log;

import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.Random;

/**
 * Plays a single clap at random intervals of 5 to 10 seconds, like a clapperboard, so the
 * cameras filming this clock get an event that is both seen and heard at a known instant.
 *
 * The audio runs as one continuous stream of silence while enabled, and each clap is written
 * into it at the exact sample that the output hardware says will reach the speaker at the
 * chosen instant. That instant is what gets logged: when the sound actually comes out, not
 * when it was queued, which on a phone can differ by tens of milliseconds.
 */
public class ClapScheduler {

    /** Told when a clap is due, so the screen can flash on the same instant. */
    public interface Listener {
        /** {@code soundNanos} is on the {@link System#nanoTime()} clock. */
        void onClapScheduled(int index, long soundNanos);
    }

    public static final String TAG = "BigTimeClap";

    private static final long MIN_INTERVAL_MS = 5_000;
    private static final long MAX_INTERVAL_MS = 10_000;
    /** How far ahead a clap is placed, so it is still in the future when its samples are written. */
    private static final long LEAD_NANOS = 400_000_000L;
    private static final int CHUNK_MS = 10;

    private final Context context;
    private final Listener listener;
    private final Random random = new Random();

    private volatile boolean enabled;
    /** Sample gain for the clap, from the 0-100 volume. */
    private volatile float gain = 1f;
    private Thread thread;

    public ClapScheduler(Context context, Listener listener) {
        this.context = context.getApplicationContext();
        this.listener = listener;
    }

    public synchronized void setEnabled(boolean on) {
        if (on == enabled) return;
        enabled = on;
        if (on) {
            thread = new Thread(new Runnable() {
                @Override
                public void run() {
                    ClapScheduler.this.run();
                }
            }, "BigTimeClap");
            thread.start();
        } else if (thread != null) {
            thread.interrupt();
            thread = null;
        }
    }

    public boolean isEnabled() {
        return enabled;
    }

    /**
     * Sets the clap volume, 0 to 100. The gain is the square of it, so the slider's travel is
     * spread over what the ear hears; a linear gain would bunch the audible change near zero.
     */
    public void setVolume(int percent) {
        float v = Math.max(0, Math.min(100, percent)) / 100f;
        gain = v * v;
        Log.i(TAG, "clap volume " + percent + "%");
    }

    private void run() {
        Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO);
        int rate = AudioTrack.getNativeOutputSampleRate(AudioManager.STREAM_MUSIC);
        if (rate <= 0) rate = 48_000;
        int minBytes = AudioTrack.getMinBufferSize(
                rate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT);
        AudioTrack track = new AudioTrack(
                new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build(),
                new AudioFormat.Builder()
                        .setSampleRate(rate)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build(),
                Math.max(minBytes, rate / 10 * 2),
                AudioTrack.MODE_STREAM,
                AudioManager.AUDIO_SESSION_ID_GENERATE);

        short[] clap = synthesizeClap(rate);
        int chunkFrames = rate * CHUNK_MS / 1000;
        short[] chunk = new short[chunkFrames];
        AudioTimestamp stamp = new AudioTimestamp();

        long framesWritten = 0;
        int clapIndex = 0;
        // The first clap comes after a full interval, not the instant the button is pressed.
        long nextClapNanos = System.nanoTime() + randomIntervalNanos();
        long clapStartFrame = -1;
        int clapOffset = 0;

        track.play();
        try {
            while (enabled && !Thread.currentThread().isInterrupted()) {
                java.util.Arrays.fill(chunk, (short) 0);

                // Place the next clap once the hardware can say which sample plays when.
                if (clapStartFrame < 0 && System.nanoTime() >= nextClapNanos - LEAD_NANOS
                        && track.getTimestamp(stamp)) {
                    long frame = stamp.framePosition
                            + (nextClapNanos - stamp.nanoTime) * rate / 1_000_000_000L;
                    if (frame < framesWritten) {
                        // Too late for the planned instant: play it as soon as possible and
                        // log when that actually is.
                        frame = framesWritten;
                        nextClapNanos = stamp.nanoTime
                                + (frame - stamp.framePosition) * 1_000_000_000L / rate;
                    }
                    clapStartFrame = frame;
                    clapOffset = 0;
                    clapIndex++;
                    log(clapIndex, nextClapNanos);
                    if (listener != null) listener.onClapScheduled(clapIndex, nextClapNanos);
                }

                // Mix whatever part of the clap falls inside this chunk.
                if (clapStartFrame >= 0) {
                    long chunkEnd = framesWritten + chunkFrames;
                    if (clapStartFrame < chunkEnd) {
                        int at = (int) Math.max(0, clapStartFrame + clapOffset - framesWritten);
                        float g = gain;
                        while (at < chunkFrames && clapOffset < clap.length) {
                            chunk[at++] = (short) (clap[clapOffset++] * g);
                        }
                        if (clapOffset >= clap.length) {
                            clapStartFrame = -1;
                            nextClapNanos += randomIntervalNanos();
                        }
                    }
                }

                int written = track.write(chunk, 0, chunkFrames);
                if (written < 0) break;
                framesWritten += written;
            }
        } finally {
            track.stop();
            track.release();
        }
    }

    private long randomIntervalNanos() {
        long ms = MIN_INTERVAL_MS + (long) (random.nextDouble() * (MAX_INTERVAL_MS - MIN_INTERVAL_MS));
        return ms * 1_000_000L;
    }

    /**
     * A hand clap: a few very short noise bursts a few milliseconds apart, then a fast-decaying
     * tail. The first sample is already at full level, so the onset is unambiguous in a waveform.
     */
    private static short[] synthesizeClap(int rate) {
        int length = rate * 180 / 1000;
        short[] out = new short[length];
        Random noise = new Random(7);
        int[] burstStartsMs = { 0, 9, 19 };
        double burstMs = 4.0;
        double previousIn = 0;
        double previousOut = 0;
        for (int i = 0; i < length; i++) {
            double tMs = i * 1000.0 / rate;
            double level = 0;
            for (int start : burstStartsMs) {
                if (tMs >= start && tMs < start + burstMs) level = Math.max(level, 1.0);
            }
            if (tMs >= burstStartsMs[burstStartsMs.length - 1]) {
                level = Math.max(level, Math.exp(-(tMs - burstStartsMs[burstStartsMs.length - 1]) / 30.0));
            }
            double white = noise.nextDouble() * 2 - 1;
            // One-pole high-pass so the clap is bright rather than a thud.
            double high = 0.85 * (previousOut + white - previousIn);
            previousIn = white;
            previousOut = high;
            double sample = (i == 0 ? 1.0 : high) * level * 0.9;
            out[i] = (short) Math.max(-32767, Math.min(32767, sample * 32767));
        }
        return out;
    }

    private void log(int index, long soundNanos) {
        long wallMs = wallMillis(soundNanos);
        String line = index + "," + wallMs + "," + formatLocal(wallMs);
        Log.i(TAG, "clap " + index + " sound at " + formatLocal(wallMs) + " (epoch ms " + wallMs + ")");
        append("clap," + line);
    }

    /** The screen flash, logged separately because it lands on a display frame, not a sample. */
    public void logFlash(int index, long flashNanos) {
        long wallMs = wallMillis(flashNanos);
        Log.i(TAG, "clap " + index + " flash at " + formatLocal(wallMs) + " (epoch ms " + wallMs + ")");
        append("flash," + index + "," + wallMs + "," + formatLocal(wallMs));
    }

    static long wallMillis(long nanos) {
        long offsetNanos = System.currentTimeMillis() * 1_000_000L - System.nanoTime();
        return (nanos + offsetNanos) / 1_000_000L;
    }

    static String formatLocal(long wallMs) {
        return new SimpleDateFormat("HH:mm:ss.SSS", Locale.US).format(new Date(wallMs));
    }

    private synchronized void append(String line) {
        File dir = context.getExternalFilesDir(null);
        if (dir == null) dir = context.getFilesDir();
        File file = new File(dir, "claps.csv");
        boolean fresh = !file.exists();
        try (FileWriter writer = new FileWriter(file, true)) {
            if (fresh) writer.write("event,index,epoch_ms,local_time\n");
            writer.write(line + "\n");
        } catch (IOException e) {
            Log.w(TAG, "could not write " + file, e);
        }
    }
}
