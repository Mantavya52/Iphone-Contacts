package com.example.iphonecontacts.ui.settings;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

import androidx.annotation.Nullable;

import com.example.iphonecontacts.R;

/** Draws a waveform with a highlighted selection window the user can drag to choose the start. */
public class WaveformTrimView extends View {

    public interface Listener {
        void onSelectionChanged(long startMs);
    }

    private final Paint barPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint selectedBarPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint windowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();

    private float[] peaks = new float[0];
    private long totalMs = 1;
    private long startMs = 0;
    private long lengthMs = 300;
    private Listener listener;

    public WaveformTrimView(Context c) {
        this(c, null);
    }

    public WaveformTrimView(Context c, @Nullable AttributeSet a) {
        super(c, a);
        barPaint.setColor(c.getColor(R.color.ios_text_secondary));
        barPaint.setAlpha(110);
        selectedBarPaint.setColor(c.getColor(R.color.ios_blue));
        windowPaint.setColor(c.getColor(R.color.ios_blue));
        windowPaint.setAlpha(40);
    }

    public void setListener(Listener l) {
        listener = l;
    }

    /** {@code samples} is the whole clip; it is reduced to one peak per drawn bar. */
    public void setAudio(short[] samples, long totalMs) {
        this.totalMs = Math.max(1, totalMs);
        int bars = 120;
        peaks = new float[bars];
        int per = Math.max(1, samples.length / bars);
        float max = 1f;
        for (int b = 0; b < bars; b++) {
            int from = b * per;
            int to = Math.min(samples.length, from + per);
            int peak = 0;
            for (int i = from; i < to; i++) {
                peak = Math.max(peak, Math.abs(samples[i]));
            }
            peaks[b] = peak;
            max = Math.max(max, peak);
        }
        for (int b = 0; b < bars; b++) {
            peaks[b] /= max;
        }
        invalidate();
    }

    public void setSelection(long startMs, long lengthMs) {
        this.lengthMs = lengthMs;
        this.startMs = Math.max(0, Math.min(startMs, Math.max(0, totalMs - lengthMs)));
        invalidate();
    }

    public long getStartMs() {
        return startMs;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        if (peaks.length == 0 || w == 0) {
            return;
        }
        float selLeft = (float) startMs / totalMs * w;
        float selRight = (float) (startMs + lengthMs) / totalMs * w;
        rect.set(selLeft, 0, selRight, h);
        canvas.drawRoundRect(rect, 8, 8, windowPaint);

        float slot = (float) w / peaks.length;
        float barW = slot * 0.6f;
        for (int i = 0; i < peaks.length; i++) {
            float cx = slot * i + slot / 2f;
            float bh = Math.max(4f, peaks[i] * (h - 16f));
            rect.set(cx - barW / 2f, (h - bh) / 2f, cx + barW / 2f, (h + bh) / 2f);
            boolean inside = cx >= selLeft && cx <= selRight;
            canvas.drawRoundRect(rect, barW / 2f, barW / 2f,
                    inside ? selectedBarPaint : barPaint);
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        int action = e.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_MOVE) {
            getParent().requestDisallowInterceptTouchEvent(true);
            float frac = Math.max(0f, Math.min(1f, e.getX() / Math.max(1, getWidth())));
            // Centre the window on the finger.
            long start = (long) (frac * totalMs) - lengthMs / 2;
            setSelection(start, lengthMs);
            if (listener != null) {
                listener.onSelectionChanged(startMs);
            }
            return true;
        }
        return super.onTouchEvent(e);
    }
}
