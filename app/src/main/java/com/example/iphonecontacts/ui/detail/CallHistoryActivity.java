package com.example.iphonecontacts.ui.detail;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.palette.graphics.Palette;

import com.bumptech.glide.Glide;
import com.bumptech.glide.request.target.CustomTarget;
import com.bumptech.glide.request.transition.Transition;
import com.example.iphonecontacts.R;
import com.example.iphonecontacts.databinding.ActivityCallHistoryBinding;
import com.example.iphonecontacts.databinding.ItemCallHistoryRowBinding;
import com.example.iphonecontacts.util.IosAnimHelper;
import com.example.iphonecontacts.util.LiquidGlassHelper;
import com.example.iphonecontacts.util.PhoneFormatUtils;
import com.example.iphonecontacts.util.SimSelector;

/**
 * Full-screen iOS 26 style Call History screen pushed from ContactDetailActivity.
 */
public class CallHistoryActivity extends AppCompatActivity {

    public static final String EXTRA_CONTACT_NAME = "extra_contact_name";
    public static final String EXTRA_PHOTO_URI = "extra_photo_uri";
    public static final String EXTRA_CALL_TYPES = "extra_call_types";
    public static final String EXTRA_CALL_DATES = "extra_call_dates";
    public static final String EXTRA_CALL_DURATIONS = "extra_call_durations";
    public static final String EXTRA_CALL_NUMBERS = "extra_call_numbers";
    public static final String EXTRA_CALL_SIM_SLOTS = "extra_call_sim_slots";

    private ActivityCallHistoryBinding binding;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WindowCompat.enableEdgeToEdge(getWindow());
        WindowInsetsControllerCompat controller =
                WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
        controller.setAppearanceLightStatusBars(false);
        controller.setAppearanceLightNavigationBars(false);
        binding = ActivityCallHistoryBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        setupInsets();
        setupHeaderAndBackdrop();
        renderCallHistoryRows();

        IosAnimHelper.applySpringTouch(binding.btnHistoryBack);
        binding.btnHistoryBack.setOnClickListener(v -> finishScreen());

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                finishScreen();
            }
        });
    }

    private void setupInsets() {
        final int[] sysInsets = new int[4];
        ViewCompat.setOnApplyWindowInsetsListener(binding.getRoot(), (v, insets) -> {
            Insets sys = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            sysInsets[0] = sys.left;
            sysInsets[1] = sys.top;
            sysInsets[2] = sys.right;
            sysInsets[3] = sys.bottom;
            int horizPad = getResources().getDimensionPixelSize(R.dimen.ios_screen_horizontal_padding);
            int topBarPad = getResources().getDimensionPixelSize(R.dimen.detail_top_bar_vertical_padding);
            binding.historyTopBar.setPadding(
                    sys.left + horizPad,
                    sys.top + topBarPad,
                    sys.right + horizPad,
                    topBarPad);
            int minScrollTop = sys.top + getResources().getDimensionPixelSize(R.dimen.detail_history_scroll_top_padding);
            int scrollTopPad = Math.max(minScrollTop, binding.historyTopBar.getHeight() + topBarPad);
            int scrollBottomPad = sys.bottom + getResources().getDimensionPixelSize(R.dimen.detail_scroll_bottom_padding);
            binding.historyScroll.setPadding(
                    sys.left + horizPad,
                    scrollTopPad,
                    sys.right + horizPad,
                    scrollBottomPad);
            return insets;
        });
        binding.historyTopBar.addOnLayoutChangeListener((v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
            int barHeight = bottom - top;
            int oldHeight = oldBottom - oldTop;
            if (barHeight > 0 && barHeight != oldHeight) {
                int horizPad = getResources().getDimensionPixelSize(R.dimen.ios_screen_horizontal_padding);
                int topBarPad = getResources().getDimensionPixelSize(R.dimen.detail_top_bar_vertical_padding);
                int minScrollTop = sysInsets[1] + getResources().getDimensionPixelSize(R.dimen.detail_history_scroll_top_padding);
                int scrollTopPad = Math.max(minScrollTop, barHeight + topBarPad);
                int scrollBottomPad = sysInsets[3] + getResources().getDimensionPixelSize(R.dimen.detail_scroll_bottom_padding);
                binding.historyScroll.setPadding(
                        sysInsets[0] + horizPad,
                        scrollTopPad,
                        sysInsets[2] + horizPad,
                        scrollBottomPad);
            }
        });
    }

    private void setupHeaderAndBackdrop() {
        String name = getIntent().getStringExtra(EXTRA_CONTACT_NAME);
        binding.tvHistoryContactName.setText(TextUtils.isEmpty(name) ? getString(R.string.unknown) : name);

        applyDefaultGradient();
        String photoUri = getIntent().getStringExtra(EXTRA_PHOTO_URI);
        if (!TextUtils.isEmpty(photoUri)) {
            sampleBackdropFromPhoto(photoUri);
        }
    }

    private void renderCallHistoryRows() {
        int[] types = getIntent().getIntArrayExtra(EXTRA_CALL_TYPES);
        long[] dates = getIntent().getLongArrayExtra(EXTRA_CALL_DATES);
        long[] durations = getIntent().getLongArrayExtra(EXTRA_CALL_DURATIONS);
        String[] numbers = getIntent().getStringArrayExtra(EXTRA_CALL_NUMBERS);
        int[] simSlots = getIntent().getIntArrayExtra(EXTRA_CALL_SIM_SLOTS);

        binding.historyCardContainer.removeAllViews();
        if (types == null || dates == null || durations == null) {
            return;
        }
        int count = Math.min(types.length, Math.min(dates.length, durations.length));
        LayoutInflater inflater = LayoutInflater.from(this);
        for (int i = 0; i < count; i++) {
            ItemCallHistoryRowBinding row = ItemCallHistoryRowBinding.inflate(
                    inflater, binding.historyCardContainer, false);
            row.tvRowCallType.setText(PhoneFormatUtils.describeCallType(types[i]));
            row.tvRowTimestamp.setText(PhoneFormatUtils.formatDetailTimestamp(dates[i]));
            if (numbers != null && i < numbers.length && !TextUtils.isEmpty(numbers[i])) {
                row.tvRowNumber.setText(PhoneFormatUtils.formatPhoneDisplay(numbers[i]));
                row.tvRowNumber.setVisibility(View.VISIBLE);
            }
            int simSlot = (simSlots != null && i < simSlots.length) ? simSlots[i] : -1;
            SimSelector.bindSimBadge(row.tvRowSimBadge, simSlot);
            row.tvRowDuration.setText(PhoneFormatUtils.formatDuration(durations[i], types[i]));
            row.rowDivider.setVisibility(i < count - 1 ? View.VISIBLE : View.GONE);
            binding.historyCardContainer.addView(row.getRoot());
        }
    }

    private void sampleBackdropFromPhoto(String photoUri) {
        Glide.with(this)
                .asBitmap()
                .load(Uri.parse(photoUri))
                .into(new CustomTarget<Bitmap>(160, 160) {
                    @Override
                    public void onResourceReady(@NonNull Bitmap resource,
                                                @Nullable Transition<? super Bitmap> transition) {
                        if (isDestroyed() || isFinishing() || binding == null) {
                            return;
                        }
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            binding.ivHistoryPosterBackdrop.setImageBitmap(resource);
                            binding.ivHistoryPosterBackdrop.setVisibility(View.VISIBLE);
                            LiquidGlassHelper.applyBackdropBlur(binding.ivHistoryPosterBackdrop, true, 90f);
                        } else {
                            Bitmap softPoster = LiquidGlassHelper.createSoftPosterFallback(resource);
                            if (softPoster != null) {
                                binding.ivHistoryPosterBackdrop.setImageBitmap(softPoster);
                                binding.ivHistoryPosterBackdrop.setVisibility(View.VISIBLE);
                            }
                        }
                        binding.historyPosterScrim.setVisibility(View.VISIBLE);

                        Palette.from(resource).generate(palette -> {
                            if (palette == null || isDestroyed() || isFinishing()) {
                                return;
                            }
                            int fallback = ContextCompat.getColor(
                                    CallHistoryActivity.this, R.color.ios_detail_fallback_top);
                            int sampled = palette.getDominantColor(
                                    palette.getMutedColor(palette.getVibrantColor(fallback)));
                            int topColor = ColorUtils.blendARGB(sampled, Color.BLACK, 0.25f);
                            int midColor = ColorUtils.blendARGB(sampled, Color.BLACK, 0.35f);
                            int bottomColor = ColorUtils.blendARGB(sampled, Color.BLACK, 0.50f);
                            applyGradientColors(topColor, midColor, bottomColor);
                        });
                    }

                    @Override
                    public void onLoadCleared(@Nullable Drawable placeholder) {
                    }
                });
    }

    private void applyDefaultGradient() {
        int top = ContextCompat.getColor(this, R.color.ios_detail_history_top);
        int mid = ContextCompat.getColor(this, R.color.ios_detail_history_mid);
        int bottom = ContextCompat.getColor(this, R.color.ios_detail_history_bottom);
        int glow = ContextCompat.getColor(this, R.color.ios_detail_fallback_glow);
        LiquidGlassHelper.applyDetailGradient(binding.callHistoryRoot, top, mid, bottom, glow);
    }

    private void applyGradientColors(int top, int mid, int bottom) {
        int glow = ColorUtils.setAlphaComponent(Color.WHITE, 28);
        LiquidGlassHelper.applyDetailGradient(binding.callHistoryRoot, top, mid, bottom, glow);
    }

    private void finishScreen() {
        finish();
        IosAnimHelper.applyCloseTransition(this);
    }
}