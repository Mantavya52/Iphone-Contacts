package com.example.iphonecontacts.ui.settings;

import android.content.res.Configuration;
import android.graphics.Outline;
import android.os.Bundle;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

import com.example.iphonecontacts.R;
import com.example.iphonecontacts.databinding.ActivityCustomizeCallBinding;
import com.example.iphonecontacts.util.ButtonStyleHelper;
import com.example.iphonecontacts.util.CallerButtonsConfig;
import com.example.iphonecontacts.util.CallerButtonsConfig.ButtonLayoutStyle;
import com.example.iphonecontacts.util.CallerDisplayConfig;
import com.example.iphonecontacts.util.CallerDisplayConfig.DisplayStyle;
import com.example.iphonecontacts.util.CallerDisplayRenderer;
import com.example.iphonecontacts.util.IosAnimHelper;
import com.example.iphonecontacts.util.WallpaperCatalog;

/**
 * Customize Call screen using the app's Liquid Glass theme.
 * Hosts Section A: Caller Display Info (Apple default + Minimal, Horizon, Simple, Compact,
 * Blueberry) and Section B: Caller Buttons (Default + Enlarge, Classic, Sleek, Compact)
 * with live phone-frame previews, toggles (including Button LED Border animation), and
 * full-screen Preview / Apply confirmation.
 */
public class CustomizeCallActivity extends AppCompatActivity {

    private static final float MINI_PREVIEW_SCALE = 0.62f;
    private static final float MINI_BUTTONS_PREVIEW_SCALE = 0.56f;
    private static final float FULL_PREVIEW_SCALE = 1.0f;

    private enum FullPreviewMode {
        CALLER_DISPLAY,
        CALLER_BUTTONS
    }

    private ActivityCustomizeCallBinding binding;
    private CallerDisplayConfig draftConfig;
    private CallerButtonsConfig draftButtonsConfig;
    private boolean isSyncingToggles = false;
    private boolean isFullPreviewVisible = false;
    private FullPreviewMode fullPreviewMode = FullPreviewMode.CALLER_DISPLAY;
    private boolean appliedInSession = false;

    private StyleChip[] styleChips;
    private ButtonChip[] buttonChips;

    private static final class StyleChip {
        final DisplayStyle style;
        final View optionView;
        final TextView circleView;
        final TextView labelView;

        StyleChip(
                @NonNull DisplayStyle style,
                @NonNull View optionView,
                @NonNull TextView circleView,
                @NonNull TextView labelView) {
            this.style = style;
            this.optionView = optionView;
            this.circleView = circleView;
            this.labelView = labelView;
        }
    }

    private static final class ButtonChip {
        final ButtonLayoutStyle style;
        final View optionView;
        final TextView circleView;
        final TextView labelView;

        ButtonChip(
                @NonNull ButtonLayoutStyle style,
                @NonNull View optionView,
                @NonNull TextView circleView,
                @NonNull TextView labelView) {
            this.style = style;
            this.optionView = optionView;
            this.circleView = circleView;
            this.labelView = labelView;
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WindowCompat.enableEdgeToEdge(getWindow());
        boolean isNight = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        WindowInsetsControllerCompat controller =
                WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
        controller.setAppearanceLightStatusBars(!isNight);
        controller.setAppearanceLightNavigationBars(!isNight);

        binding = ActivityCustomizeCallBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        draftConfig = ButtonStyleHelper.getCallerDisplayConfig(this);
        draftButtonsConfig = ButtonStyleHelper.getCallerButtonsConfig(this);

        setupInsets();
        setupDisplayStyleChips();
        setupCallerButtonsChips();
        setupPreviewAndToggles();
        renderAllState();

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (isFullPreviewVisible) {
                    hideFullPreview();
                } else {
                    finishScreen();
                }
            }
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (binding != null && draftConfig != null && draftButtonsConfig != null) {
            renderPreviewBackdropsAndButtons();
            renderCallerDisplayPreviews();
            renderCallerButtonsPreviews();
            binding.miniCallerButtonsStage.startAnimation();
            if (isFullPreviewVisible && fullPreviewMode == FullPreviewMode.CALLER_BUTTONS) {
                binding.fullPreviewCallerButtonsStage.startAnimation();
            }
        }
    }

    @Override
    protected void onPause() {
        if (binding != null) {
            binding.miniCallerButtonsStage.stopAnimation();
            binding.fullPreviewCallerButtonsStage.stopAnimation();
        }
        super.onPause();
    }

    private void setupInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.getRoot(), (v, insets) -> {
            Insets sys = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            float density = getResources().getDisplayMetrics().density;

            binding.customizeTopContainer.setPadding(
                    sys.left,
                    sys.top + Math.round(4f * density),
                    sys.right,
                    Math.round(6f * density));

            int sidePad = Math.round(14f * density);
            binding.customizeScrollView.setPadding(
                    sys.left + sidePad,
                    0,
                    sys.right + sidePad,
                    sys.bottom + Math.round(28f * density));

            binding.fullPreviewHeaderContainer.setPadding(
                    sys.left + Math.round(24f * density),
                    sys.top + Math.round(52f * density),
                    sys.right + Math.round(24f * density),
                    0);

            binding.callerFullPreviewBottom.setPadding(
                    sys.left + Math.round(24f * density),
                    0,
                    sys.right + Math.round(24f * density),
                    sys.bottom + Math.round(32f * density));

            return insets;
        });
    }

    private void setupDisplayStyleChips() {
        styleChips = new StyleChip[]{
                new StyleChip(
                        DisplayStyle.APPLE,
                        binding.optDisplayApple,
                        binding.circleDisplayApple,
                        binding.labelDisplayApple),
                new StyleChip(
                        DisplayStyle.MINIMAL,
                        binding.optDisplayMinimal,
                        binding.circleDisplayMinimal,
                        binding.labelDisplayMinimal),
                new StyleChip(
                        DisplayStyle.HORIZON,
                        binding.optDisplayHorizon,
                        binding.circleDisplayHorizon,
                        binding.labelDisplayHorizon),
                new StyleChip(
                        DisplayStyle.SIMPLE,
                        binding.optDisplaySimple,
                        binding.circleDisplaySimple,
                        binding.labelDisplaySimple),
                new StyleChip(
                        DisplayStyle.COMPACT,
                        binding.optDisplayCompact,
                        binding.circleDisplayCompact,
                        binding.labelDisplayCompact),
                new StyleChip(
                        DisplayStyle.BLUEBERRY,
                        binding.optDisplayBlueberry,
                        binding.circleDisplayBlueberry,
                        binding.labelDisplayBlueberry)
        };

        for (StyleChip chip : styleChips) {
            IosAnimHelper.applySpringTouch(chip.optionView);
            chip.optionView.setOnClickListener(v -> {
                draftConfig = CallerDisplayConfig.forStyleDefaults(chip.style);
                renderAllState();
            });
        }
    }

    private void setupCallerButtonsChips() {
        buttonChips = new ButtonChip[]{
                new ButtonChip(
                        ButtonLayoutStyle.DEFAULT,
                        binding.optButtonsDefault,
                        binding.circleButtonsDefault,
                        binding.labelButtonsDefault),
                new ButtonChip(
                        ButtonLayoutStyle.ENLARGE,
                        binding.optButtonsEnlarge,
                        binding.circleButtonsEnlarge,
                        binding.labelButtonsEnlarge),
                new ButtonChip(
                        ButtonLayoutStyle.CLASSIC,
                        binding.optButtonsClassic,
                        binding.circleButtonsClassic,
                        binding.labelButtonsClassic),
                new ButtonChip(
                        ButtonLayoutStyle.SLEEK,
                        binding.optButtonsSleek,
                        binding.circleButtonsSleek,
                        binding.labelButtonsSleek),
                new ButtonChip(
                        ButtonLayoutStyle.COMPACT,
                        binding.optButtonsCompact,
                        binding.circleButtonsCompact,
                        binding.labelButtonsCompact)
        };

        for (ButtonChip chip : buttonChips) {
            IosAnimHelper.applySpringTouch(chip.optionView);
            chip.optionView.setOnClickListener(v -> {
                draftButtonsConfig = draftButtonsConfig.withStyle(chip.style);
                renderCallerButtonsChips();
                renderCallerButtonsPreviews();
                updateApplyButtonText();
            });
        }
    }

    private void setupPreviewAndToggles() {
        final float miniCornerRadiusPx = 22f * getResources().getDisplayMetrics().density;
        ViewOutlineProvider miniOutlineProvider = new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), miniCornerRadiusPx);
            }
        };
        binding.miniPreviewScreen.setOutlineProvider(miniOutlineProvider);
        binding.miniPreviewScreen.setClipToOutline(true);
        binding.buttonsMiniPreviewScreen.setOutlineProvider(miniOutlineProvider);
        binding.buttonsMiniPreviewScreen.setClipToOutline(true);

        binding.miniCallerButtonsStage.setInteractive(false);
        binding.miniCallerButtonsStage.setPreviewScale(MINI_BUTTONS_PREVIEW_SCALE);
        binding.fullPreviewCallerButtonsStage.setInteractive(false);
        binding.fullPreviewCallerButtonsStage.setPreviewScale(FULL_PREVIEW_SCALE);

        IosAnimHelper.applySpringTouch(binding.btnCustomizeBack);
        IosAnimHelper.applySpringTouch(binding.btnDisplayFullPreview);
        IosAnimHelper.applySpringTouch(binding.btnDisplayApply);
        IosAnimHelper.applySpringTouch(binding.btnButtonsFullPreview);
        IosAnimHelper.applySpringTouch(binding.btnButtonsApply);
        IosAnimHelper.applySpringTouch(binding.btnFullPreviewClose);
        IosAnimHelper.applySpringTouch(binding.btnFullPreviewApply);

        binding.btnCustomizeBack.setOnClickListener(v -> finishScreen());
        binding.customizePhonePreviewContainer.setOnClickListener(
                v -> showFullPreview(FullPreviewMode.CALLER_DISPLAY));
        binding.btnDisplayFullPreview.setOnClickListener(
                v -> showFullPreview(FullPreviewMode.CALLER_DISPLAY));
        binding.btnDisplayApply.setOnClickListener(v -> applyDisplayConfiguration());

        binding.buttonsPhonePreviewContainer.setOnClickListener(
                v -> showFullPreview(FullPreviewMode.CALLER_BUTTONS));
        binding.btnButtonsFullPreview.setOnClickListener(
                v -> showFullPreview(FullPreviewMode.CALLER_BUTTONS));
        binding.btnButtonsApply.setOnClickListener(v -> applyButtonsConfiguration());

        binding.btnFullPreviewClose.setOnClickListener(v -> hideFullPreview());
        binding.btnFullPreviewApply.setOnClickListener(v -> {
            if (fullPreviewMode == FullPreviewMode.CALLER_BUTTONS) {
                applyButtonsConfiguration();
            } else {
                applyDisplayConfiguration();
            }
            hideFullPreview();
        });

        binding.rowToggleShowPhoto.setOnClickListener(v -> binding.switchShowPhoto.toggle());
        binding.rowToggleShowNumber.setOnClickListener(v -> binding.switchShowNumber.toggle());
        binding.rowToggleShowSim.setOnClickListener(v -> binding.switchShowSim.toggle());
        binding.rowToggleButtonLedBorder.setOnClickListener(
                v -> binding.switchButtonLedBorder.toggle());

        binding.switchShowPhoto.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (isSyncingToggles) {
                return;
            }
            draftConfig = draftConfig.withShowPhoto(isChecked);
            renderCallerDisplayPreviews();
            updateApplyButtonText();
        });

        binding.switchShowNumber.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (isSyncingToggles) {
                return;
            }
            draftConfig = draftConfig.withShowNumber(isChecked);
            renderCallerDisplayPreviews();
            updateApplyButtonText();
        });

        binding.switchShowSim.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (isSyncingToggles) {
                return;
            }
            draftConfig = draftConfig.withShowSim(isChecked);
            renderCallerDisplayPreviews();
            updateApplyButtonText();
        });

        binding.switchButtonLedBorder.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (isSyncingToggles) {
                return;
            }
            draftButtonsConfig = draftButtonsConfig.withLedBorderEnabled(isChecked);
            renderCallerButtonsPreviews();
            updateApplyButtonText();
        });
    }

    private void renderAllState() {
        renderStyleChips();
        renderCallerButtonsChips();
        syncToggleSwitches();
        renderPreviewBackdropsAndButtons();
        renderCallerDisplayPreviews();
        renderCallerButtonsPreviews();
        updateApplyButtonText();
    }

    private void renderStyleChips() {
        int orange = ContextCompat.getColor(this, R.color.led_accent_orange);
        int muted = ContextCompat.getColor(this, R.color.led_chip_inactive_text);

        for (StyleChip chip : styleChips) {
            boolean selected = chip.style == draftConfig.style;
            chip.circleView.setBackgroundResource(
                    selected ? R.drawable.bg_led_circle_selected : R.drawable.bg_led_circle_normal);
            chip.circleView.setTextColor(selected ? orange : muted);
            chip.labelView.setTextColor(selected ? orange : muted);
            chip.labelView.setTypeface(
                    selected ? android.graphics.Typeface.DEFAULT_BOLD : android.graphics.Typeface.DEFAULT);
        }
        binding.tvActiveDisplayStyleBadge.setText(draftConfig.getTitle(this));
    }

    private void renderCallerButtonsChips() {
        int orange = ContextCompat.getColor(this, R.color.led_accent_orange);
        int muted = ContextCompat.getColor(this, R.color.led_chip_inactive_text);

        for (ButtonChip chip : buttonChips) {
            boolean selected = chip.style == draftButtonsConfig.style;
            chip.circleView.setBackgroundResource(
                    selected ? R.drawable.bg_led_circle_selected : R.drawable.bg_led_circle_normal);
            chip.circleView.setTextColor(selected ? orange : muted);
            chip.labelView.setTextColor(selected ? orange : muted);
            chip.labelView.setTypeface(
                    selected ? android.graphics.Typeface.DEFAULT_BOLD : android.graphics.Typeface.DEFAULT);
        }
        binding.tvActiveButtonsStyleBadge.setText(draftButtonsConfig.getTitle(this));
    }

    private void syncToggleSwitches() {
        isSyncingToggles = true;
        binding.switchShowPhoto.setChecked(draftConfig.showPhoto);
        binding.switchShowNumber.setChecked(draftConfig.showNumber);
        binding.switchShowSim.setChecked(draftConfig.showSim);
        binding.switchButtonLedBorder.setChecked(draftButtonsConfig.ledBorderEnabled);
        isSyncingToggles = false;
    }

    private void renderPreviewBackdropsAndButtons() {
        WallpaperCatalog.WallpaperOption incomingWallpaper =
                WallpaperCatalog.getSavedWallpaper(this, true);
        WallpaperCatalog.applyCallScreenBackdrop(
                binding.miniPreviewScreen,
                binding.ivMiniPreviewWallpaper,
                binding.viewMiniPreviewScrim,
                incomingWallpaper);

        WallpaperCatalog.WallpaperOption outgoingWallpaper =
                WallpaperCatalog.getSavedWallpaper(this, false);
        WallpaperCatalog.applyCallScreenBackdrop(
                binding.buttonsMiniPreviewScreen,
                binding.ivButtonsMiniPreviewWallpaper,
                binding.viewButtonsMiniPreviewScrim,
                outgoingWallpaper);

        ButtonStyleHelper.ButtonStyle savedButtonStyle = ButtonStyleHelper.getSavedStyle(this);

        if (isFullPreviewVisible) {
            WallpaperCatalog.WallpaperOption fullWallpaper =
                    (fullPreviewMode == FullPreviewMode.CALLER_BUTTONS)
                            ? outgoingWallpaper
                            : incomingWallpaper;
            WallpaperCatalog.applyCallScreenBackdrop(
                    binding.callerFullPreviewOverlay,
                    binding.ivFullPreviewWallpaper,
                    binding.viewFullPreviewScrim,
                    fullWallpaper);
            if (fullPreviewMode == FullPreviewMode.CALLER_BUTTONS) {
                binding.fullPreviewTwoButtons.setVisibility(View.GONE);
                binding.fullPreviewSlideToAnswer.setVisibility(View.GONE);
                binding.fullPreviewCallerButtonsStage.setVisibility(View.VISIBLE);
                binding.fullPreviewCallerButtonsStage.setConfig(draftButtonsConfig, savedButtonStyle);
                binding.fullPreviewCallerButtonsStage.startAnimation();
            } else {
                binding.fullPreviewCallerButtonsStage.stopAnimation();
                binding.fullPreviewCallerButtonsStage.setVisibility(View.GONE);
                if (savedButtonStyle == ButtonStyleHelper.ButtonStyle.SLIDE_TO_ANSWER) {
                    binding.fullPreviewTwoButtons.setVisibility(View.GONE);
                    binding.fullPreviewSlideToAnswer.setVisibility(View.VISIBLE);
                    binding.fullPreviewSlideToAnswer.reset();
                } else {
                    binding.fullPreviewTwoButtons.setVisibility(View.VISIBLE);
                    binding.fullPreviewSlideToAnswer.setVisibility(View.GONE);
                    ButtonStyleHelper.applyPreviewButtonPair(
                            binding.fullBtnAccept,
                            binding.fullIvAccept,
                            binding.fullBtnDecline,
                            binding.fullIvDecline,
                            savedButtonStyle,
                            32,
                            6f);
                }
            }
        }
    }

    private void renderCallerDisplayPreviews() {
        String sampleName = getString(R.string.caller_display_sample_name);
        String sampleStatus = (isFullPreviewVisible && fullPreviewMode == FullPreviewMode.CALLER_BUTTONS)
                ? "00:24"
                : getString(R.string.caller_display_sample_status);
        String sampleNumber = getString(R.string.caller_display_sample_number);
        String sampleSim = getString(R.string.caller_display_sim_fallback);

        CallerDisplayRenderer.bind(
                binding.miniDisplayStage.getRoot(),
                draftConfig,
                sampleName,
                getString(R.string.caller_display_sample_status),
                null,
                sampleNumber,
                sampleSim,
                MINI_PREVIEW_SCALE,
                true);

        if (isFullPreviewVisible) {
            CallerDisplayRenderer.bind(
                    binding.fullDisplayStage.getRoot(),
                    draftConfig,
                    sampleName,
                    sampleStatus,
                    null,
                    sampleNumber,
                    sampleSim,
                    FULL_PREVIEW_SCALE,
                    true);
        }
    }

    private void renderCallerButtonsPreviews() {
        ButtonStyleHelper.ButtonStyle savedButtonStyle = ButtonStyleHelper.getSavedStyle(this);
        binding.miniCallerButtonsStage.setConfig(draftButtonsConfig, savedButtonStyle);
        binding.miniCallerButtonsStage.startAnimation();

        if (isFullPreviewVisible && fullPreviewMode == FullPreviewMode.CALLER_BUTTONS) {
            binding.fullPreviewCallerButtonsStage.setConfig(draftButtonsConfig, savedButtonStyle);
            binding.fullPreviewCallerButtonsStage.startAnimation();
        }
    }

    private void showFullPreview(@NonNull FullPreviewMode mode) {
        fullPreviewMode = mode;
        isFullPreviewVisible = true;
        binding.callerFullPreviewOverlay.setVisibility(View.VISIBLE);
        renderPreviewBackdropsAndButtons();
        renderCallerDisplayPreviews();
        renderCallerButtonsPreviews();
        updateApplyButtonText();
    }

    private void hideFullPreview() {
        isFullPreviewVisible = false;
        binding.fullPreviewCallerButtonsStage.stopAnimation();
        binding.callerFullPreviewOverlay.setVisibility(View.GONE);
    }

    private void applyDisplayConfiguration() {
        ButtonStyleHelper.saveCallerDisplayConfig(this, draftConfig);
        appliedInSession = true;
        updateApplyButtonText();
        Toast.makeText(this, R.string.caller_display_applied_toast, Toast.LENGTH_SHORT).show();
    }

    private void applyButtonsConfiguration() {
        ButtonStyleHelper.saveCallerButtonsConfig(this, draftButtonsConfig);
        appliedInSession = true;
        updateApplyButtonText();
        Toast.makeText(this, R.string.caller_buttons_applied_toast, Toast.LENGTH_SHORT).show();
    }

    private void updateApplyButtonText() {
        CallerDisplayConfig savedDisplay = ButtonStyleHelper.getCallerDisplayConfig(this);
        boolean isDisplaySaved = savedDisplay.configEquals(draftConfig);
        binding.btnDisplayApply.setText(isDisplaySaved ? R.string.led_applied_btn : R.string.led_apply_btn);

        CallerButtonsConfig savedButtons = ButtonStyleHelper.getCallerButtonsConfig(this);
        boolean isButtonsSaved = savedButtons.configEquals(draftButtonsConfig);
        binding.btnButtonsApply.setText(isButtonsSaved ? R.string.led_applied_btn : R.string.led_apply_btn);

        boolean fullSaved = (fullPreviewMode == FullPreviewMode.CALLER_BUTTONS)
                ? isButtonsSaved
                : isDisplaySaved;
        binding.btnFullPreviewApply.setText(fullSaved ? R.string.led_applied_btn : R.string.led_apply_btn);
    }

    private void finishScreen() {
        if (appliedInSession) {
            setResult(RESULT_OK);
        }
        finish();
        IosAnimHelper.applyCloseTransition(this);
    }
}
