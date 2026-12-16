package com.example.iphonecontacts.ui.settings;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.os.Build;
import android.view.LayoutInflater;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.TextView;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;

import com.example.iphonecontacts.R;

/**
 * Custom color picker dialog matching Reference Image 5 (gear icon, "Select color",
 * circular HSV color wheel, alpha checkerboard slider, brightness slider, DISMISS / CHOOSE)
 * wrapped in the app's Liquid Glass dialog window styling.
 */
public final class LedColorPickerDialog {

    public interface OnColorSelectedListener {
        void onColorSelected(@ColorInt int color);
    }

    private LedColorPickerDialog() {
    }

    public static void show(
            @NonNull Context context,
            @ColorInt int initialColor,
            @NonNull OnColorSelectedListener listener) {
        Dialog dialog = new Dialog(context, R.style.Theme_IphoneContacts_GlassDialog);
        View root = LayoutInflater.from(context).inflate(R.layout.dialog_led_color_picker, null, false);
        dialog.setContentView(root);

        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawableResource(android.R.color.transparent);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND);
                WindowManager.LayoutParams attrs = window.getAttributes();
                attrs.setBlurBehindRadius(44);
                window.setAttributes(attrs);
            }
            int maxDialogWidth = context.getResources().getDimensionPixelSize(R.dimen.ios_dialog_max_width);
            int widthPx = Math.min(
                    maxDialogWidth,
                    Math.round(context.getResources().getDisplayMetrics().widthPixels * 0.88f));
            window.setLayout(widthPx, WindowManager.LayoutParams.WRAP_CONTENT);
        }

        ColorWheelView colorWheel = root.findViewById(R.id.led_color_wheel);
        float density = context.getResources().getDisplayMetrics().density;
        int dialogWidthPx = Math.min(
                context.getResources().getDimensionPixelSize(R.dimen.ios_dialog_max_width),
                Math.round(context.getResources().getDisplayMetrics().widthPixels * 0.88f));
        int wheelSize = Math.min(
                context.getResources().getDimensionPixelSize(R.dimen.led_color_wheel_size),
                Math.max(Math.round(140f * density), dialogWidthPx - Math.round(44f * density)));
        if (colorWheel.getLayoutParams() != null) {
            colorWheel.getLayoutParams().width = wheelSize;
            colorWheel.getLayoutParams().height = wheelSize;
        }
        ColorSliderView alphaSlider = root.findViewById(R.id.led_alpha_slider);
        ColorSliderView valueSlider = root.findViewById(R.id.led_value_slider);
        TextView btnDismiss = root.findViewById(R.id.btn_color_picker_dismiss);
        TextView btnChoose = root.findViewById(R.id.btn_color_picker_choose);

        float[] hsv = new float[3];
        Color.colorToHSV(initialColor, hsv);
        final float[] currentHsv = new float[]{hsv[0], hsv[1], hsv[2]};
        final float[] currentAlpha = new float[]{Color.alpha(initialColor) / 255f};

        alphaSlider.setMode(ColorSliderView.Mode.ALPHA);
        valueSlider.setMode(ColorSliderView.Mode.VALUE);

        Runnable syncUi = () -> {
            int fullBright = Color.HSVToColor(new float[]{currentHsv[0], currentHsv[1], 1f});
            int withValue = Color.HSVToColor(currentHsv);
            valueSlider.setBaseColor(fullBright);
            alphaSlider.setBaseColor(withValue);
        };

        colorWheel.setHueSaturationValue(currentHsv[0], currentHsv[1], currentHsv[2]);
        alphaSlider.setProgress(currentAlpha[0]);
        valueSlider.setProgress(currentHsv[2]);
        syncUi.run();

        colorWheel.setOnHueSaturationChangedListener((hue, saturation) -> {
            currentHsv[0] = hue;
            currentHsv[1] = saturation;
            syncUi.run();
        });

        alphaSlider.setOnProgressChangedListener(progress -> currentAlpha[0] = progress);

        valueSlider.setOnProgressChangedListener(progress -> {
            currentHsv[2] = progress;
            colorWheel.setValue(progress);
            syncUi.run();
        });

        btnDismiss.setOnClickListener(v -> dialog.dismiss());
        btnChoose.setOnClickListener(v -> {
            int alphaInt = Math.max(0, Math.min(255, Math.round(currentAlpha[0] * 255f)));
            int chosen = Color.HSVToColor(alphaInt, currentHsv);
            listener.onColorSelected(chosen);
            dialog.dismiss();
        });

        dialog.show();
    }
}
