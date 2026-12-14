package com.example.iphonecontacts.ui.settings;

import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

import com.example.iphonecontacts.R;
import com.example.iphonecontacts.databinding.ActivityWallpaperPreviewBinding;
import com.example.iphonecontacts.util.ButtonStyleHelper;
import com.example.iphonecontacts.util.CallerButtonsConfig;
import com.example.iphonecontacts.util.CallerButtonsConfig.ButtonLayoutStyle;
import com.example.iphonecontacts.util.CallerDisplayConfig;
import com.example.iphonecontacts.util.CallerDisplayConfig.DisplayStyle;
import com.example.iphonecontacts.util.CallerDisplayRenderer;
import com.example.iphonecontacts.util.IosAnimHelper;
import com.example.iphonecontacts.util.WallpaperCatalog;

/**
 * Full-screen wallpaper preview displaying a realistic incoming or outgoing call UI
 * over the selected wallpaper, using the user's Customize Call settings (Caller Display Info
 * and Caller Buttons). Both can be tweaked live from a glass bottom sheet. Nothing is persisted
 * until the user taps Apply.
 */
public class WallpaperPreviewActivity extends AppCompatActivity {

    public static final String EXTRA_WALLPAPER_ID = "extra_wallpaper_id";
    public static final String EXTRA_WALLPAPER_TITLE = "extra_wallpaper_title";
    public static final String EXTRA_WALLPAPER_URL = "extra_wallpaper_url";
    public static final String EXTRA_IS_INCOMING = "extra_is_incoming";

    private enum SheetMode { DISPLAY, BUTTONS }

    private ActivityWallpaperPreviewBinding binding;
    private WallpaperCatalog.WallpaperOption previewWallpaper =
            WallpaperCatalog.WallpaperOption.DEFAULT;
    private boolean isIncomingPreview = true;

    private CallerDisplayConfig draftDisplay;
    private CallerButtonsConfig draftButtons;
    private SheetMode sheetMode = SheetMode.DISPLAY;
    private boolean sheetVisible = false;
    private boolean isSyncingToggles = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WindowCompat.enableEdgeToEdge(getWindow());
        WindowInsetsControllerCompat controller =
                WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
        controller.setAppearanceLightStatusBars(false);
        controller.setAppearanceLightNavigationBars(false);

        binding = ActivityWallpaperPreviewBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        String wpId = getIntent().getStringExtra(EXTRA_WALLPAPER_ID);
        String wpTitle = getIntent().getStringExtra(EXTRA_WALLPAPER_TITLE);
        String wpUrl = getIntent().getStringExtra(EXTRA_WALLPAPER_URL);
        if (TextUtils.isEmpty(wpId) || WallpaperCatalog.WallpaperOption.DEFAULT_ID.equals(wpId)) {
            previewWallpaper = WallpaperCatalog.WallpaperOption.DEFAULT;
        } else {
            String safeTitle = !TextUtils.isEmpty(wpTitle)
                    ? wpTitle
                    : getString(R.string.wallpaper_screen_title);
            previewWallpaper = new WallpaperCatalog.WallpaperOption(wpId, safeTitle, safeTitle, wpUrl);
        }
        isIncomingPreview = getIntent().getBooleanExtra(EXTRA_IS_INCOMING, true);

        draftDisplay = ButtonStyleHelper.getCallerDisplayConfig(this);
        draftButtons = ButtonStyleHelper.getCallerButtonsConfig(this);
        binding.previewOutgoingControls.setInteractive(false);
        binding.previewOutgoingControls.setPreviewScale(0.92f);

        setupInsets();
        renderPreview();
        setupActions();

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (sheetVisible) {
                    hideSheet();
                } else {
                    finishScreen();
                }
            }
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!isIncomingPreview) {
            binding.previewOutgoingControls.startAnimation();
        }
    }

    @Override
    protected void onPause() {
        binding.previewOutgoingControls.stopAnimation();
        super.onPause();
    }

    private void setupInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.getRoot(), (v, insets) -> {
            Insets sys = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            float density = getResources().getDisplayMetrics().density;
            int horizPad = getResources().getDimensionPixelSize(R.dimen.ios_screen_horizontal_padding);
            binding.wallpaperPreviewTopBar.setPadding(
                    sys.left + horizPad,
                    sys.top + Math.round(14f * density),
                    sys.right + horizPad,
                    Math.round(14f * density));
            binding.wallpaperPreviewControlsContainer.setPadding(
                    sys.left + Math.round(24f * density),
                    0,
                    sys.right + Math.round(24f * density),
                    sys.bottom + Math.round(18f * density));
            binding.wpSheet.setPadding(
                    sys.left + Math.round(22f * density),
                    Math.round(10f * density),
                    sys.right + Math.round(22f * density),
                    sys.bottom + Math.round(20f * density));
            return insets;
        });
    }

    private void renderPreview() {
        WallpaperCatalog.applyCallScreenBackdrop(
                binding.wallpaperPreviewRoot,
                binding.ivWallpaperPreviewBg,
                binding.viewWallpaperPreviewScrim,
                previewWallpaper);

        binding.tvPreviewWallpaperName.setText(previewWallpaper.title);
        binding.tvWallpaperPreviewHeaderTitle.setText(
                isIncomingPreview
                        ? R.string.wallpaper_preview_incoming_title
                        : R.string.wallpaper_preview_outgoing_title);

        renderDisplayStage();

        ButtonStyleHelper.ButtonStyle buttonStyle = ButtonStyleHelper.getSavedStyle(this);
        if (isIncomingPreview) {
            binding.previewIncomingControls.setVisibility(View.VISIBLE);
            binding.previewOutgoingControls.setVisibility(View.GONE);
            binding.chipWpButtons.setVisibility(View.VISIBLE);
            if (buttonStyle == ButtonStyleHelper.ButtonStyle.SLIDE_TO_ANSWER) {
                binding.previewIncomingTwoButtonRow.setVisibility(View.GONE);
                binding.previewWpSlideToAnswer.setVisibility(View.VISIBLE);
                binding.previewWpSlideToAnswer.setOnSlideCompleteListener(() ->
                        binding.previewWpSlideToAnswer.postDelayed(
                                () -> binding.previewWpSlideToAnswer.reset(), 400L));
            } else {
                binding.previewIncomingTwoButtonRow.setVisibility(View.VISIBLE);
                binding.previewWpSlideToAnswer.setVisibility(View.GONE);
                ButtonStyleHelper.applyPreviewButtonPair(
                        binding.btnWpPreviewAccept,
                        binding.ivWpPreviewAccept,
                        binding.btnWpPreviewDecline,
                        binding.ivWpPreviewDecline,
                        buttonStyle,
                        32,
                        8f);
            }
        } else {
            binding.previewIncomingControls.setVisibility(View.GONE);
            binding.previewOutgoingControls.setVisibility(View.VISIBLE);
            binding.chipWpButtons.setVisibility(View.VISIBLE);
            renderButtonsStage();
        }

        refreshApplyState();
    }

    private void renderDisplayStage() {
        CallerDisplayRenderer.bind(
                binding.wallpaperPreviewDisplayStage.getRoot(),
                draftDisplay,
                getString(R.string.caller_display_sample_name),
                getString(isIncomingPreview
                        ? R.string.caller_display_sample_status
                        : R.string.in_call_calling),
                null,
                getString(R.string.caller_display_sample_number),
                getString(R.string.caller_display_sim_fallback),
                1.0f,
                true);
    }

    private void renderButtonsStage() {
        binding.previewOutgoingControls.setConfig(
                draftButtons, ButtonStyleHelper.getSavedStyle(this));
        binding.previewOutgoingControls.startAnimation();
    }

    private boolean hasUnsavedCallSettings() {
        return !draftDisplay.configEquals(ButtonStyleHelper.getCallerDisplayConfig(this))
                || !draftButtons.configEquals(ButtonStyleHelper.getCallerButtonsConfig(this));
    }

    private void refreshApplyState() {
        WallpaperCatalog.WallpaperOption currentlyApplied =
                WallpaperCatalog.getSavedWallpaper(this, isIncomingPreview);
        boolean alreadyApplied = currentlyApplied.id.equals(previewWallpaper.id)
                && !hasUnsavedCallSettings();
        binding.badgeWallpaperPreviewApplied.setVisibility(alreadyApplied ? View.VISIBLE : View.GONE);
        binding.btnApplyWallpaper.setText(
                alreadyApplied ? R.string.wallpaper_applied : R.string.wallpaper_apply);
    }

    private void setupActions() {
        IosAnimHelper.applySpringTouch(binding.btnWallpaperPreviewBack);
        IosAnimHelper.applySpringTouch(binding.btnWpPreviewAccept);
        IosAnimHelper.applySpringTouch(binding.btnWpPreviewDecline);
        IosAnimHelper.applySpringTouch(binding.btnApplyWallpaper);
        IosAnimHelper.applySpringTouch(binding.chipWpDisplayInfo);
        IosAnimHelper.applySpringTouch(binding.chipWpButtons);

        binding.btnWallpaperPreviewBack.setOnClickListener(v -> finishScreen());
        binding.chipWpDisplayInfo.setOnClickListener(v -> showSheet(SheetMode.DISPLAY));
        binding.chipWpButtons.setOnClickListener(v -> showSheet(SheetMode.BUTTONS));
        binding.wpSheetDim.setOnClickListener(v -> hideSheet());

        binding.wpSwitchShowPhoto.setOnCheckedChangeListener((b, checked) -> {
            if (isSyncingToggles) return;
            draftDisplay = draftDisplay.withShowPhoto(checked);
            onDisplayChanged();
        });
        binding.wpSwitchShowNumber.setOnCheckedChangeListener((b, checked) -> {
            if (isSyncingToggles) return;
            draftDisplay = draftDisplay.withShowNumber(checked);
            onDisplayChanged();
        });
        binding.wpSwitchShowSim.setOnCheckedChangeListener((b, checked) -> {
            if (isSyncingToggles) return;
            draftDisplay = draftDisplay.withShowSim(checked);
            onDisplayChanged();
        });
        binding.wpSwitchLedBorder.setOnCheckedChangeListener((b, checked) -> {
            if (isSyncingToggles) return;
            draftButtons = draftButtons.withLedBorderEnabled(checked);
            onButtonsChanged();
        });

        // Confirmation / Apply button: saves wallpaper independently for incoming or outgoing calls,
        // plus any Caller Display Info / Caller Buttons changes made here.
        binding.btnApplyWallpaper.setOnClickListener(v -> {
            WallpaperCatalog.saveWallpaper(this, isIncomingPreview, previewWallpaper);
            if (!draftDisplay.configEquals(ButtonStyleHelper.getCallerDisplayConfig(this))) {
                ButtonStyleHelper.saveCallerDisplayConfig(this, draftDisplay);
            }
            if (!draftButtons.configEquals(ButtonStyleHelper.getCallerButtonsConfig(this))) {
                ButtonStyleHelper.saveCallerButtonsConfig(this, draftButtons);
            }
            Toast.makeText(
                    this,
                    isIncomingPreview
                            ? R.string.wallpaper_applied_incoming_toast
                            : R.string.wallpaper_applied_outgoing_toast,
                    Toast.LENGTH_SHORT).show();
            setResult(RESULT_OK);
            finish();
            IosAnimHelper.applyCloseTransition(this);
        });
    }

    private void onDisplayChanged() {
        renderDisplayStage();
        refreshApplyState();
    }

    private void onButtonsChanged() {
        renderButtonsStage();
        refreshApplyState();
    }

    // ---- Glass bottom sheet ----

    private void showSheet(SheetMode mode) {
        sheetMode = mode;
        sheetVisible = true;
        boolean display = mode == SheetMode.DISPLAY;
        binding.tvWpSheetTitle.setText(display
                ? R.string.caller_display_section_title
                : R.string.caller_buttons_section_title);
        binding.wpSheetDisplayToggles.setVisibility(display ? View.VISIBLE : View.GONE);
        binding.wpSwitchLedBorder.setVisibility(display ? View.GONE : View.VISIBLE);
        buildSheetChips();
        syncToggles();
        binding.wpSheetOverlay.setVisibility(View.VISIBLE);
        binding.wpSheet.setTranslationY(binding.getRoot().getHeight() * 0.4f);
        binding.wpSheet.animate().translationY(0f).setDuration(220L).start();
        binding.wpSheetDim.setAlpha(0f);
        binding.wpSheetDim.animate().alpha(1f).setDuration(220L).start();
    }

    private void hideSheet() {
        sheetVisible = false;
        binding.wpSheet.animate()
                .translationY(binding.wpSheet.getHeight())
                .setDuration(180L)
                .withEndAction(() -> {
                    if (!sheetVisible) {
                        binding.wpSheetOverlay.setVisibility(View.GONE);
                    }
                })
                .start();
        binding.wpSheetDim.animate().alpha(0f).setDuration(180L).start();
    }

    private void syncToggles() {
        isSyncingToggles = true;
        binding.wpSwitchShowPhoto.setChecked(draftDisplay.showPhoto);
        binding.wpSwitchShowNumber.setChecked(draftDisplay.showNumber);
        binding.wpSwitchShowSim.setChecked(draftDisplay.showSim);
        binding.wpSwitchLedBorder.setChecked(draftButtons.ledBorderEnabled);
        isSyncingToggles = false;
    }

    private void buildSheetChips() {
        LinearLayout row = binding.wpSheetChips;
        row.removeAllViews();
        if (sheetMode == SheetMode.DISPLAY) {
            for (DisplayStyle style : DisplayStyle.values()) {
                addChip(row, style.badgeLetter, getString(style.titleRes),
                        style == draftDisplay.style, () -> {
                            draftDisplay = CallerDisplayConfig.forStyleDefaults(style);
                            buildSheetChips();
                            syncToggles();
                            onDisplayChanged();
                        });
            }
        } else {
            for (ButtonLayoutStyle style : ButtonLayoutStyle.values()) {
                addChip(row, style.badgeLetter, getString(style.titleRes),
                        style == draftButtons.style, () -> {
                            draftButtons = draftButtons.withStyle(style);
                            buildSheetChips();
                            onButtonsChanged();
                        });
            }
        }
    }

    private void addChip(LinearLayout row, String letter, String label, boolean selected,
                         Runnable onClick) {
        float d = getResources().getDisplayMetrics().density;
        int accent = ContextCompat.getColor(this, R.color.led_accent_orange);
        int muted = 0xB3FFFFFF;

        LinearLayout chip = new LinearLayout(this);
        chip.setOrientation(LinearLayout.VERTICAL);
        chip.setGravity(Gravity.CENTER_HORIZONTAL);
        chip.setMinimumWidth(Math.round(58f * d));
        chip.setPadding(Math.round(4f * d), 0, Math.round(4f * d), Math.round(6f * d));
        chip.setClickable(true);
        chip.setFocusable(true);

        TextView circle = new TextView(this);
        int size = Math.round(46f * d);
        circle.setLayoutParams(new LinearLayout.LayoutParams(size, size));
        circle.setGravity(Gravity.CENTER);
        circle.setText(letter);
        circle.setTextSize(18f);
        circle.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        circle.setBackgroundResource(
                selected ? R.drawable.bg_led_circle_selected : R.drawable.bg_led_circle_normal);
        circle.setTextColor(selected ? accent : muted);

        TextView name = new TextView(this);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Math.round(6f * d);
        name.setLayoutParams(lp);
        name.setText(label);
        name.setTextSize(11f);
        name.setTextColor(selected ? accent : muted);
        name.setTypeface(selected
                ? android.graphics.Typeface.DEFAULT_BOLD
                : android.graphics.Typeface.DEFAULT);

        chip.addView(circle);
        chip.addView(name);
        IosAnimHelper.applySpringTouch(chip);
        chip.setOnClickListener(v -> onClick.run());
        row.addView(chip);
    }

    private void finishScreen() {
        finish();
        IosAnimHelper.applyCloseTransition(this);
    }
}
