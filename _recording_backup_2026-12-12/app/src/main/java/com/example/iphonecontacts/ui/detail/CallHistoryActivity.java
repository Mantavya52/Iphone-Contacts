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
import com.example.iphonecontacts.data.model.CallRecording;
import com.example.iphonecontacts.data.repository.CallRecordingRepository;
import com.example.iphonecontacts.databinding.ActivityCallHistoryBinding;
import com.example.iphonecontacts.databinding.ItemCallHistoryRowBinding;
import com.example.iphonecontacts.util.IosAnimHelper;
import com.example.iphonecontacts.util.LiquidGlassHelper;
import com.example.iphonecontacts.util.PhoneFormatUtils;

import java.util.ArrayList;
import java.util.List;

/**
 * Full-screen iOS 26 style Call History screen pushed from ContactDetailActivity.
 * Uses {@link CallRecordingPlayerController} for Google Phone style playback, speaker routing,
 * sharing, and deletion.
 */
public class CallHistoryActivity extends AppCompatActivity implements CallRecordingPlayerController.Listener {

    public static final String EXTRA_CONTACT_NAME = "extra_contact_name";
    public static final String EXTRA_PHOTO_URI = "extra_photo_uri";
    public static final String EXTRA_CALL_TYPES = "extra_call_types";
    public static final String EXTRA_CALL_DATES = "extra_call_dates";
    public static final String EXTRA_CALL_DURATIONS = "extra_call_durations";
    public static final String EXTRA_CALL_NUMBERS = "extra_call_numbers";

    private static final class HistoryRowHolder {
        final int index;
        final ItemCallHistoryRowBinding binding;
        @Nullable
        CallRecording recording;
        boolean expanded = false;

        HistoryRowHolder(
                int index,
                @NonNull ItemCallHistoryRowBinding binding,
                @Nullable CallRecording recording) {
            this.index = index;
            this.binding = binding;
            this.recording = recording;
        }
    }

    private ActivityCallHistoryBinding binding;
    private CallRecordingPlayerController playerController;
    private String contactName = "Unknown";
    private final List<HistoryRowHolder> rowHolders = new ArrayList<>();
    @Nullable
    private HistoryRowHolder expandedHolder;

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

        playerController = new CallRecordingPlayerController(this, this);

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

    @Override
    protected void onStop() {
        if (playerController != null) {
            playerController.stopPlayback();
        }
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        if (playerController != null) {
            playerController.stopPlayback();
        }
        super.onDestroy();
    }

    @Override
    public void onRecordingDeleted(@NonNull CallRecording recording, @Nullable Object rowKey) {
        if (rowKey instanceof Integer) {
            int idx = (Integer) rowKey;
            if (idx >= 0 && idx < rowHolders.size()) {
                HistoryRowHolder holder = rowHolders.get(idx);
                holder.recording = null;
                holder.expanded = false;
                if (expandedHolder == holder) {
                    expandedHolder = null;
                }
                bindRecordingRow(holder);
            }
        }
    }

    private void setupInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.getRoot(), (v, insets) -> {
            Insets sys = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            int horizPad = getResources().getDimensionPixelSize(R.dimen.ios_screen_horizontal_padding);
            int topBarPad = getResources().getDimensionPixelSize(R.dimen.detail_top_bar_vertical_padding);
            binding.historyTopBar.setPadding(
                    sys.left + horizPad,
                    sys.top + topBarPad,
                    sys.right + horizPad,
                    topBarPad);
            int scrollTopPad = sys.top + getResources().getDimensionPixelSize(R.dimen.detail_history_scroll_top_padding);
            int scrollBottomPad = sys.bottom + getResources().getDimensionPixelSize(R.dimen.detail_scroll_bottom_padding);
            binding.historyScroll.setPadding(
                    sys.left + horizPad,
                    scrollTopPad,
                    sys.right + horizPad,
                    scrollBottomPad);
            return insets;
        });
    }

    private void setupHeaderAndBackdrop() {
        String name = getIntent().getStringExtra(EXTRA_CONTACT_NAME);
        contactName = TextUtils.isEmpty(name) ? "Unknown" : name;
        binding.tvHistoryContactName.setText(contactName);

        applyDefaultGradient();
        String photoUri = getIntent().getStringExtra(EXTRA_PHOTO_URI);
        if (!TextUtils.isEmpty(photoUri)) {
            sampleBackdropFromPhoto(photoUri);
        }
    }

    private void renderCallHistoryRows() {
        if (playerController != null) {
            playerController.stopPlayback();
        }
        expandedHolder = null;
        rowHolders.clear();

        int[] types = getIntent().getIntArrayExtra(EXTRA_CALL_TYPES);
        long[] dates = getIntent().getLongArrayExtra(EXTRA_CALL_DATES);
        long[] durations = getIntent().getLongArrayExtra(EXTRA_CALL_DURATIONS);
        String[] numbers = getIntent().getStringArrayExtra(EXTRA_CALL_NUMBERS);

        binding.historyCardContainer.removeAllViews();
        if (types == null || dates == null || durations == null) {
            return;
        }
        int count = Math.min(types.length, Math.min(dates.length, durations.length));
        CallRecording[] matchedRecordings = CallRecordingRepository.getInstance(this)
                .matchRecordingsToCalls(numbers, dates, durations);

        LayoutInflater inflater = LayoutInflater.from(this);
        for (int i = 0; i < count; i++) {
            ItemCallHistoryRowBinding row = ItemCallHistoryRowBinding.inflate(
                    inflater, binding.historyCardContainer, false);
            row.tvRowCallType.setText(PhoneFormatUtils.describeCallType(types[i]));
            row.tvRowTimestamp.setText(PhoneFormatUtils.formatDetailTimestamp(dates[i]));
            row.tvRowDuration.setText(PhoneFormatUtils.formatDuration(durations[i], types[i]));
            row.rowDivider.setVisibility(i < count - 1 ? View.VISIBLE : View.GONE);

            CallRecording recording = i < matchedRecordings.length ? matchedRecordings[i] : null;
            HistoryRowHolder holder = new HistoryRowHolder(i, row, recording);
            rowHolders.add(holder);
            bindRecordingRow(holder);

            binding.historyCardContainer.addView(row.getRoot());
        }
    }

    private void bindRecordingRow(@NonNull HistoryRowHolder holder) {
        ItemCallHistoryRowBinding row = holder.binding;
        CallRecording recording = holder.recording;
        if (recording == null) {
            row.ivRowRecordingBadge.setVisibility(View.GONE);
            row.layoutRecordingControls.setVisibility(View.GONE);
            row.rowContentContainer.setClickable(false);
            row.rowContentContainer.setFocusable(false);
            row.rowContentContainer.setOnClickListener(null);
            return;
        }

        row.ivRowRecordingBadge.setVisibility(View.VISIBLE);
        row.layoutRecordingControls.setVisibility(holder.expanded ? View.VISIBLE : View.GONE);
        row.rowContentContainer.setClickable(true);
        row.rowContentContainer.setFocusable(true);
        row.rowContentContainer.setOnClickListener(v -> toggleRowExpanded(holder));

        CallRecordingPlayerController.PlayerViews views = new CallRecordingPlayerController.PlayerViews(
                row.btnRecordingPlay,
                row.ivRecordingPlay,
                row.tvRecordingPlay,
                row.btnRecordingSpeaker,
                row.ivRecordingSpeaker,
                row.btnRecordingShare,
                row.btnRecordingDelete,
                row.seekRecordingProgress,
                row.tvRecordingElapsed,
                row.tvRecordingTotal);
        playerController.bindPlayerViews(
                views,
                recording,
                holder.index,
                contactName,
                Color.WHITE,
                0xFF14151A,
                Color.WHITE);
    }

    private void toggleRowExpanded(@NonNull HistoryRowHolder holder) {
        if (holder.recording == null) {
            return;
        }
        if (expandedHolder != null && expandedHolder != holder) {
            if (playerController.isActiveRecording(expandedHolder.recording, expandedHolder.index)) {
                playerController.stopPlayback();
            }
            expandedHolder.expanded = false;
            expandedHolder.binding.layoutRecordingControls.setVisibility(View.GONE);
        }

        holder.expanded = !holder.expanded;
        if (!holder.expanded && playerController.isActiveRecording(holder.recording, holder.index)) {
            playerController.stopPlayback();
        }
        holder.binding.layoutRecordingControls.setVisibility(
                holder.expanded ? View.VISIBLE : View.GONE);
        expandedHolder = holder.expanded ? holder : null;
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
        if (playerController != null) {
            playerController.stopPlayback();
        }
        finish();
        IosAnimHelper.applyCloseTransition(this);
    }
}
