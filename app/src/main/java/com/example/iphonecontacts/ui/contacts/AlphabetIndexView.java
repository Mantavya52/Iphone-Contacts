package com.example.iphonecontacts.ui.contacts;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.util.AttributeSet;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.example.iphonecontacts.R;

/**
 * Interactive A-Z + # quick-scroll index bar matching iOS Contacts right-edge strip,
 * with a subtle Liquid Glass pill track when scrubbing.
 */
public class AlphabetIndexView extends View {

    public interface OnLetterSelectedListener {
        void onLetterSelected(String letter);
        void onTouchEnd();
    }

    private static final String[] LETTERS = {
            "A", "B", "C", "D", "E", "F", "G", "H", "I", "J", "K", "L", "M",
            "N", "O", "P", "Q", "R", "S", "T", "U", "V", "W", "X", "Y", "Z", "#"
    };

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint activePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float baseTextSizePx;
    private float activeTextSizePx;
    private OnLetterSelectedListener listener;
    private int lastIndex = -1;
    private boolean isTouching = false;

    public AlphabetIndexView(Context context) {
        super(context);
        init(context);
    }

    public AlphabetIndexView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init(context);
    }

    public AlphabetIndexView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init(context);
    }

    private void init(Context context) {
        float scaled = context.getResources().getDisplayMetrics().scaledDensity;
        baseTextSizePx = 10.5f * scaled;
        activeTextSizePx = 12.5f * scaled;
        paint.setColor(ContextCompat.getColor(context, R.color.ios_blue));
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        paint.setTextSize(baseTextSizePx);

        activePaint.setColor(ContextCompat.getColor(context, R.color.ios_blue));
        activePaint.setTextAlign(Paint.Align.CENTER);
        activePaint.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        activePaint.setTextSize(activeTextSizePx);
    }

    public void setOnLetterSelectedListener(OnLetterSelectedListener listener) {
        this.listener = listener;
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        super.onDraw(canvas);
        int height = getHeight();
        int width = getWidth();
        if (height <= 0 || width <= 0) {
            return;
        }
        float cellHeight = (float) height / LETTERS.length;
        float centerX = width / 2f;
        float maxFitSize = Math.max(6f, cellHeight * 0.85f);
        paint.setTextSize(Math.min(baseTextSizePx, maxFitSize));
        activePaint.setTextSize(Math.min(activeTextSizePx, maxFitSize * 1.15f));

        for (int i = 0; i < LETTERS.length; i++) {
            Paint p = (isTouching && i == lastIndex) ? activePaint : paint;
            Paint.FontMetrics fm = p.getFontMetrics();
            float textOffset = (fm.descent + fm.ascent) / 2f;
            float centerY = cellHeight * i + cellHeight / 2f;
            canvas.drawText(LETTERS[i], centerX, centerY - textOffset, p);
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_MOVE) {
            if (!isTouching) {
                isTouching = true;
                setBackgroundResource(R.drawable.bg_glass_index_track);
            }
            float y = Math.max(0, Math.min(event.getY(), getHeight() - 1));
            int index = (int) ((y / getHeight()) * LETTERS.length);
            index = Math.max(0, Math.min(index, LETTERS.length - 1));
            if (index != lastIndex) {
                lastIndex = index;
                performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                if (listener != null) {
                    listener.onLetterSelected(LETTERS[index]);
                }
                invalidate();
            }
            return true;
        } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            isTouching = false;
            lastIndex = -1;
            setBackground(null);
            invalidate();
            if (listener != null) {
                listener.onTouchEnd();
            }
            return true;
        }
        return super.onTouchEvent(event);
    }
}
