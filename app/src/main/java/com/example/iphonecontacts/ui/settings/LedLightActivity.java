package com.example.iphonecontacts.ui.settings;

import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.core.widget.ImageViewCompat;

import com.example.iphonecontacts.R;
import com.example.iphonecontacts.databinding.ActivityLedLightBinding;
import com.example.iphonecontacts.util.ButtonStyleHelper;
import com.example.iphonecontacts.util.IosAnimHelper;
import com.example.iphonecontacts.util.LedLightConfig;
import com.example.iphonecontacts.util.WallpaperCatalog;

import java.util.ArrayList;
import java.util.List;

/**
 * LED Light Display customization screen using the app's Liquid Glass theme.
 * Hosts a dedicated live LED preview + Preview/Apply bar, LED Light Color
 * (4/3/2/1 presets, Custom 3-slot color picker, and Master ON/OFF toggle),
 * LED Light Settings (Speed, Border Size, Top Radius, Bottom Radius), and
 * all 6 LED Light Rotation modes.
 */
public class LedLightActivity extends AppCompatActivity {

    private ActivityLedLightBinding binding;
    private LedLightConfig draftConfig;
    private boolean isSyncingSwitch = false;
    private boolean isFullPreviewVisible = false;
    private boolean appliedInSession = false;

    private final List<FrameLayout> presetCardViews = new ArrayList<>();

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

        binding = ActivityLedLightBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        // Restore persisted LED Light configuration from the single shared SharedPreferences store.
        draftConfig = ButtonStyleHelper.getLedLightConfig(this);

        setupInsets();
        setupPreviewStage();
        setupColorSection();
        setupSettingsSection();
        setupRotationSection();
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
        if (binding != null && draftConfig != null) {
            updatePreviewAnimation();
        }
    }

    @Override
    protected void onPause() {
        if (binding != null) {
            binding.ledPreviewBorder.stopAnimation();
            binding.ledFullPreviewBorder.stopAnimation();
        }
        super.onPause();
    }

    private void setupInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.getRoot(), (v, insets) -> {
            Insets sys = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            float density = getResources().getDisplayMetrics().density;
            binding.ledTopContainer.setPadding(
                    sys.left,
                    sys.top + Math.round(4f * density),
                    sys.right,
                    Math.round(6f * density));

            int sidePad = Math.round(14f * density);
            binding.ledScrollView.setPadding(
                    sys.left + sidePad,
                    0,
                    sys.right + sidePad,
                    sys.bottom + Math.round(28f * density));

            binding.ledFullPreviewActions.setPadding(
                    sys.left + Math.round(24f * density),
                    0,
                    sys.right + Math.round(24f * density),
                    sys.bottom + Math.round(32f * density));
            return insets;
        });
    }

    private void setupPreviewStage() {
        binding.ledPreviewBorder.setPreviewScale(0.56f);
        binding.ledFullPreviewBorder.setPreviewScale(1.0f);

        IosAnimHelper.applySpringTouch(binding.btnLedBack);
        IosAnimHelper.applySpringTouch(binding.btnLedFullPreview);
        IosAnimHelper.applySpringTouch(binding.btnLedApply);
        IosAnimHelper.applySpringTouch(binding.btnFullPreviewClose);
        IosAnimHelper.applySpringTouch(binding.btnFullPreviewApply);

        binding.btnLedBack.setOnClickListener(v -> finishScreen());
        binding.ledPreviewStage.setOnClickListener(v -> showFullPreview());
        binding.btnLedFullPreview.setOnClickListener(v -> showFullPreview());
        binding.btnLedApply.setOnClickListener(v -> applyConfiguration());
        binding.btnFullPreviewClose.setOnClickListener(v -> hideFullPreview());
        binding.btnFullPreviewApply.setOnClickListener(v -> {
            applyConfiguration();
            hideFullPreview();
        });
    }

    private void setupColorSection() {
        IosAnimHelper.applySpringTouch(binding.optColorMode4);
        IosAnimHelper.applySpringTouch(binding.optColorMode3);
        IosAnimHelper.applySpringTouch(binding.optColorMode2);
        IosAnimHelper.applySpringTouch(binding.optColorMode1);
        IosAnimHelper.applySpringTouch(binding.optColorModeCustom);

        binding.optColorMode4.setOnClickListener(v -> selectColorMode(LedLightConfig.COLOR_MODE_4));
        binding.optColorMode3.setOnClickListener(v -> selectColorMode(LedLightConfig.COLOR_MODE_3));
        binding.optColorMode2.setOnClickListener(v -> selectColorMode(LedLightConfig.COLOR_MODE_2));
        binding.optColorMode1.setOnClickListener(v -> selectColorMode(LedLightConfig.COLOR_MODE_1));
        binding.optColorModeCustom.setOnClickListener(v -> selectColorMode(LedLightConfig.COLOR_MODE_CUSTOM));

        binding.slotCustom1Container.setOnClickListener(v -> openCustomColorPicker(0));
        binding.slotCustom2Container.setOnClickListener(v -> openCustomColorPicker(1));
        binding.slotCustom3Container.setOnClickListener(v -> openCustomColorPicker(2));

        binding.switchLedMaster.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (isSyncingSwitch) {
                return;
            }
            draftConfig.enabled = isChecked;
            updateMasterToggleUi();
            updatePreviewAnimation();
            updateApplyButtonText();
        });
        binding.rowLedMasterToggle.setOnClickListener(v -> binding.switchLedMaster.toggle());
    }

    private void setupSettingsSection() {
        IosAnimHelper.applySpringTouch(binding.btnSpeedMinus);
        IosAnimHelper.applySpringTouch(binding.btnSpeedPlus);
        IosAnimHelper.applySpringTouch(binding.btnBorderMinus);
        IosAnimHelper.applySpringTouch(binding.btnBorderPlus);
        IosAnimHelper.applySpringTouch(binding.btnTopRadiusMinus);
        IosAnimHelper.applySpringTouch(binding.btnTopRadiusPlus);
        IosAnimHelper.applySpringTouch(binding.btnBottomRadiusMinus);
        IosAnimHelper.applySpringTouch(binding.btnBottomRadiusPlus);

        binding.btnSpeedMinus.setOnClickListener(v -> adjustSpeed(-1));
        binding.btnSpeedPlus.setOnClickListener(v -> adjustSpeed(1));
        binding.btnBorderMinus.setOnClickListener(v -> adjustBorderSize(-1));
        binding.btnBorderPlus.setOnClickListener(v -> adjustBorderSize(1));
        binding.btnTopRadiusMinus.setOnClickListener(v -> adjustTopRadius(-1));
        binding.btnTopRadiusPlus.setOnClickListener(v -> adjustTopRadius(1));
        binding.btnBottomRadiusMinus.setOnClickListener(v -> adjustBottomRadius(-1));
        binding.btnBottomRadiusPlus.setOnClickListener(v -> adjustBottomRadius(1));
    }

    private void setupRotationSection() {
        IosAnimHelper.applySpringTouch(binding.cardRotDefault);
        IosAnimHelper.applySpringTouch(binding.cardRotReverse);
        IosAnimHelper.applySpringTouch(binding.cardRotTopRight);
        IosAnimHelper.applySpringTouch(binding.cardRotTopDown);
        IosAnimHelper.applySpringTouch(binding.cardRotBottomUp);
        IosAnimHelper.applySpringTouch(binding.cardRotBottomLeft);

        binding.cardRotDefault.setOnClickListener(v -> selectRotation(LedLightConfig.RotationMode.DEFAULT));
        binding.cardRotReverse.setOnClickListener(v -> selectRotation(LedLightConfig.RotationMode.REVERSE));
        binding.cardRotTopRight.setOnClickListener(v -> selectRotation(LedLightConfig.RotationMode.TOP_RIGHT));
        binding.cardRotTopDown.setOnClickListener(v -> selectRotation(LedLightConfig.RotationMode.TOP_DOWN));
        binding.cardRotBottomUp.setOnClickListener(v -> selectRotation(LedLightConfig.RotationMode.BOTTOM_UP));
        binding.cardRotBottomLeft.setOnClickListener(v -> selectRotation(LedLightConfig.RotationMode.BOTTOM_LEFT));
    }

    private void selectColorMode(int mode) {
        if (draftConfig.colorMode == mode) {
            return;
        }
        draftConfig.colorMode = mode;
        updateColorModeChips();
        rebuildColorContent();
        updatePreviewAnimation();
        updateApplyButtonText();
    }

    private void openCustomColorPicker(int slotIndex) {
        int currentColor = draftConfig.getCustomColor(slotIndex);
        LedColorPickerDialog.show(this, currentColor, chosenColor -> {
            draftConfig.setCustomColor(slotIndex, chosenColor);
            renderCustomSlots();
            updatePreviewAnimation();
            updateApplyButtonText();
        });
    }

    private void adjustSpeed(int delta) {
        int next = LedLightConfig.clamp(
                draftConfig.lightSpeed + delta,
                LedLightConfig.MIN_SPEED,
                LedLightConfig.MAX_SPEED);
        if (next == draftConfig.lightSpeed) {
            return;
        }
        draftConfig.lightSpeed = next;
        renderSettingsBars();
        updatePreviewAnimation();
        updateApplyButtonText();
    }

    private void adjustBorderSize(int delta) {
        int next = LedLightConfig.clamp(
                draftConfig.borderSize + delta,
                LedLightConfig.MIN_BORDER_SIZE,
                LedLightConfig.MAX_BORDER_SIZE);
        if (next == draftConfig.borderSize) {
            return;
        }
        draftConfig.borderSize = next;
        renderSettingsBars();
        updatePreviewAnimation();
        updateApplyButtonText();
    }

    private void adjustTopRadius(int delta) {
        int next = LedLightConfig.clamp(
                draftConfig.topRadius + delta,
                LedLightConfig.MIN_RADIUS,
                LedLightConfig.MAX_RADIUS);
        if (next == draftConfig.topRadius) {
            return;
        }
        draftConfig.topRadius = next;
        renderSettingsBars();
        updatePreviewAnimation();
        updateApplyButtonText();
    }

    private void adjustBottomRadius(int delta) {
        int next = LedLightConfig.clamp(
                draftConfig.bottomRadius + delta,
                LedLightConfig.MIN_RADIUS,
                LedLightConfig.MAX_RADIUS);
        if (next == draftConfig.bottomRadius) {
            return;
        }
        draftConfig.bottomRadius = next;
        renderSettingsBars();
        updatePreviewAnimation();
        updateApplyButtonText();
    }

    private void selectRotation(@NonNull LedLightConfig.RotationMode mode) {
        if (draftConfig.rotationMode == mode) {
            return;
        }
        draftConfig.rotationMode = mode;
        renderRotationCards();
        updatePreviewAnimation();
        updateApplyButtonText();
    }

    private void renderAllState() {
        updateColorModeChips();
        rebuildColorContent();
        updateMasterToggleUi();
        renderSettingsBars();
        renderRotationCards();
        updatePreviewAnimation();
        updateApplyButtonText();
    }

    private void updateColorModeChips() {
        int orange = ContextCompat.getColor(this, R.color.led_accent_orange);
        int inactive = ContextCompat.getColor(this, R.color.led_chip_inactive_text);

        updateNumberModeChip(
                binding.circleColorMode4,
                binding.labelColorMode4,
                draftConfig.colorMode == LedLightConfig.COLOR_MODE_4,
                orange,
                inactive);
        updateNumberModeChip(
                binding.circleColorMode3,
                binding.labelColorMode3,
                draftConfig.colorMode == LedLightConfig.COLOR_MODE_3,
                orange,
                inactive);
        updateNumberModeChip(
                binding.circleColorMode2,
                binding.labelColorMode2,
                draftConfig.colorMode == LedLightConfig.COLOR_MODE_2,
                orange,
                inactive);
        updateNumberModeChip(
                binding.circleColorMode1,
                binding.labelColorMode1,
                draftConfig.colorMode == LedLightConfig.COLOR_MODE_1,
                orange,
                inactive);

        boolean customSelected = draftConfig.colorMode == LedLightConfig.COLOR_MODE_CUSTOM;
        float density = getResources().getDisplayMetrics().density;
        binding.circleColorModeCustom.setBackgroundResource(
                customSelected ? R.drawable.bg_led_circle_selected : R.drawable.bg_led_circle_normal);
        binding.circleColorModeCustom.setElevation(customSelected ? 6f * density : 0f);
        ImageViewCompat.setImageTintList(
                binding.ivColorModeCustom,
                ColorStateList.valueOf(customSelected ? orange : inactive));
        binding.labelColorModeCustom.setTextColor(customSelected ? orange : inactive);
    }

    private void updateNumberModeChip(
            @NonNull TextView circle,
            @NonNull TextView label,
            boolean selected,
            @ColorInt int orange,
            @ColorInt int inactive) {
        float density = getResources().getDisplayMetrics().density;
        circle.setBackgroundResource(
                selected ? R.drawable.bg_led_circle_selected : R.drawable.bg_led_circle_normal);
        circle.setElevation(selected ? 6f * density : 0f);
        circle.setTextColor(selected ? orange : inactive);
        label.setTextColor(selected ? orange : inactive);
    }

    private void rebuildColorContent() {
        if (draftConfig.colorMode == LedLightConfig.COLOR_MODE_CUSTOM) {
            binding.gridLedPresets.setVisibility(View.GONE);
            binding.layoutLedCustomSlots.setVisibility(View.VISIBLE);
            renderCustomSlots();
            return;
        }

        binding.layoutLedCustomSlots.setVisibility(View.GONE);
        binding.gridLedPresets.setVisibility(View.VISIBLE);
        binding.gridLedPresets.removeAllViews();
        presetCardViews.clear();

        int[][] presets = LedLightConfig.getPresetsForMode(draftConfig.colorMode);
        int selectedIdx = draftConfig.getSelectedPresetIndexForCurrentMode();
        float density = getResources().getDisplayMetrics().density;
        int outerGapH = Math.round(5f * density);
        int outerGapV = Math.round(5f * density);
        int swatchGap = Math.round(3f * density);
        int cardPad = Math.round(6f * density);
        int cardHeight = Math.round(42f * density);
        float swatchRadius = 5f * density;

        for (int i = 0; i < presets.length; i++) {
            final int presetIndex = i;
            int[] palette = presets[i];

            FrameLayout card = new FrameLayout(this);
            boolean isSelected = (i == selectedIdx);
            card.setBackgroundResource(
                    isSelected ? R.drawable.bg_led_preset_selected : R.drawable.bg_led_preset_normal);
            card.setElevation(isSelected ? 5f * density : 0f);
            card.setPadding(cardPad, cardPad, cardPad, cardPad);
            card.setClickable(true);
            card.setFocusable(true);
            IosAnimHelper.applySpringTouch(card);

            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER);
            row.setLayoutParams(new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT));

            for (int c = 0; c < palette.length; c++) {
                View swatch = new View(this);
                GradientDrawable bg = new GradientDrawable();
                bg.setShape(GradientDrawable.RECTANGLE);
                bg.setCornerRadius(swatchRadius);
                bg.setColor(palette[c]);
                swatch.setBackground(bg);

                LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
                if (c < palette.length - 1) {
                    slp.setMarginEnd(swatchGap);
                }
                row.addView(swatch, slp);
            }

            card.addView(row);
            card.setOnClickListener(v -> {
                draftConfig.setSelectedPresetIndexForCurrentMode(presetIndex);
                highlightSelectedPresetCard(presetIndex);
                updatePreviewAnimation();
                updateApplyButtonText();
            });

            GridLayout.LayoutParams glp = new GridLayout.LayoutParams();
            glp.width = 0;
            glp.height = cardHeight;
            int col = i % 3;
            int rowIdx = i / 3;
            glp.columnSpec = GridLayout.spec(col, 1f);
            glp.rowSpec = GridLayout.spec(rowIdx);
            glp.setMargins(
                    col == 0 ? 0 : outerGapH,
                    rowIdx == 0 ? 0 : outerGapV,
                    col == 2 ? 0 : outerGapH,
                    outerGapV);

            binding.gridLedPresets.addView(card, glp);
            presetCardViews.add(card);
        }
    }

    private void highlightSelectedPresetCard(int selectedIndex) {
        float density = getResources().getDisplayMetrics().density;
        for (int i = 0; i < presetCardViews.size(); i++) {
            FrameLayout card = presetCardViews.get(i);
            boolean selected = (i == selectedIndex);
            card.setBackgroundResource(
                    selected ? R.drawable.bg_led_preset_selected : R.drawable.bg_led_preset_normal);
            card.setElevation(selected ? 5f * density : 0f);
        }
    }

    private void renderCustomSlots() {
        float radius = 6f * getResources().getDisplayMetrics().density;
        applySlotColor(binding.viewCustomSlot1, draftConfig.getCustomColor(0), radius);
        applySlotColor(binding.viewCustomSlot2, draftConfig.getCustomColor(1), radius);
        applySlotColor(binding.viewCustomSlot3, draftConfig.getCustomColor(2), radius);
    }

    private void applySlotColor(@NonNull View slotView, @ColorInt int color, float radiusPx) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setShape(GradientDrawable.RECTANGLE);
        drawable.setCornerRadius(radiusPx);
        drawable.setColor(color);
        slotView.setBackground(drawable);
    }

    private void updateMasterToggleUi() {
        isSyncingSwitch = true;
        if (binding.switchLedMaster.isChecked() != draftConfig.enabled) {
            binding.switchLedMaster.setChecked(draftConfig.enabled);
        }
        isSyncingSwitch = false;

        int orange = ContextCompat.getColor(this, R.color.led_accent_orange);
        int muted = ContextCompat.getColor(this, R.color.led_chip_inactive_text);
        binding.tvLedOnLabel.setTextColor(draftConfig.enabled ? orange : muted);
        binding.tvLedOffLabel.setTextColor(draftConfig.enabled ? muted : orange);
    }

    private void renderSettingsBars() {
        binding.barLightSpeed.setProgress(draftConfig.lightSpeed);
        binding.barBorderSize.setProgress(draftConfig.borderSize);
        binding.barTopRadius.setProgress(draftConfig.topRadius);
        binding.barBottomRadius.setProgress(draftConfig.bottomRadius);

        updateStepButtonState(
                binding.btnSpeedMinus,
                binding.btnSpeedPlus,
                draftConfig.lightSpeed,
                LedLightConfig.MIN_SPEED,
                LedLightConfig.MAX_SPEED);
        updateStepButtonState(
                binding.btnBorderMinus,
                binding.btnBorderPlus,
                draftConfig.borderSize,
                LedLightConfig.MIN_BORDER_SIZE,
                LedLightConfig.MAX_BORDER_SIZE);
        updateStepButtonState(
                binding.btnTopRadiusMinus,
                binding.btnTopRadiusPlus,
                draftConfig.topRadius,
                LedLightConfig.MIN_RADIUS,
                LedLightConfig.MAX_RADIUS);
        updateStepButtonState(
                binding.btnBottomRadiusMinus,
                binding.btnBottomRadiusPlus,
                draftConfig.bottomRadius,
                LedLightConfig.MIN_RADIUS,
                LedLightConfig.MAX_RADIUS);
    }

    private void updateStepButtonState(
            @NonNull View minusBtn,
            @NonNull View plusBtn,
            int value,
            int min,
            int max) {
        boolean canDecrease = value > min;
        boolean canIncrease = value < max;
        minusBtn.setEnabled(canDecrease);
        minusBtn.setAlpha(canDecrease ? 1f : 0.42f);
        plusBtn.setEnabled(canIncrease);
        plusBtn.setAlpha(canIncrease ? 1f : 0.42f);
    }

    private void renderRotationCards() {
        LedLightConfig.RotationMode active = draftConfig.rotationMode;
        updateRotationCard(
                binding.cardRotDefault,
                binding.ivRotDefault,
                binding.tvRotDefault,
                active == LedLightConfig.RotationMode.DEFAULT);
        updateRotationCard(
                binding.cardRotReverse,
                binding.ivRotReverse,
                binding.tvRotReverse,
                active == LedLightConfig.RotationMode.REVERSE);
        updateRotationCard(
                binding.cardRotTopRight,
                binding.ivRotTopRight,
                binding.tvRotTopRight,
                active == LedLightConfig.RotationMode.TOP_RIGHT);
        updateRotationCard(
                binding.cardRotTopDown,
                binding.ivRotTopDown,
                binding.tvRotTopDown,
                active == LedLightConfig.RotationMode.TOP_DOWN);
        updateRotationCard(
                binding.cardRotBottomUp,
                binding.ivRotBottomUp,
                binding.tvRotBottomUp,
                active == LedLightConfig.RotationMode.BOTTOM_UP);
        updateRotationCard(
                binding.cardRotBottomLeft,
                binding.ivRotBottomLeft,
                binding.tvRotBottomLeft,
                active == LedLightConfig.RotationMode.BOTTOM_LEFT);
    }

    private void updateRotationCard(
            @NonNull View card,
            @NonNull ImageView icon,
            @NonNull TextView label,
            boolean selected) {
        float density = getResources().getDisplayMetrics().density;
        int orange = ContextCompat.getColor(this, R.color.led_accent_orange);
        int muted = ContextCompat.getColor(this, R.color.led_chip_inactive_text);

        card.setBackgroundResource(
                selected ? R.drawable.bg_led_rot_card_selected : R.drawable.bg_led_rot_card_normal);
        card.setElevation(selected ? 6f * density : 0f);
        ImageViewCompat.setImageTintList(icon, ColorStateList.valueOf(selected ? orange : muted));
        label.setTextColor(selected ? orange : muted);
    }

    private void updatePreviewAnimation() {
        binding.ledPreviewBorder.setConfig(draftConfig);
        binding.tvLedPreviewOffBadge.setVisibility(draftConfig.enabled ? View.GONE : View.VISIBLE);

        if (isFullPreviewVisible) {
            binding.ledFullPreviewBorder.setConfig(draftConfig);
            binding.tvFullPreviewOffNotice.setVisibility(draftConfig.enabled ? View.GONE : View.VISIBLE);
        }
    }

    private void showFullPreview() {
        isFullPreviewVisible = true;
        WallpaperCatalog.WallpaperOption incomingWallpaper =
                WallpaperCatalog.getSavedWallpaper(this, true);
        WallpaperCatalog.applyCallScreenBackdrop(
                binding.ledFullPreviewOverlay,
                binding.ivFullPreviewWallpaper,
                binding.viewFullPreviewScrim,
                incomingWallpaper);

        binding.ledFullPreviewOverlay.setVisibility(View.VISIBLE);
        binding.ledFullPreviewBorder.setConfig(draftConfig);
        binding.tvFullPreviewOffNotice.setVisibility(draftConfig.enabled ? View.GONE : View.VISIBLE);
    }

    private void hideFullPreview() {
        isFullPreviewVisible = false;
        binding.ledFullPreviewBorder.stopAnimation();
        binding.ledFullPreviewOverlay.setVisibility(View.GONE);
    }

    /**
     * Persists all LED Light customization fields (master ON/OFF, color mode, presets,
     * custom color slots, speed, border size, top/bottom radii, and rotation) into the
     * existing SharedPreferences store.
     */
    private void applyConfiguration() {
        ButtonStyleHelper.saveLedLightConfig(this, draftConfig);
        appliedInSession = true;
        updateApplyButtonText();
        Toast.makeText(this, R.string.led_applied_toast, Toast.LENGTH_SHORT).show();
    }

    private void updateApplyButtonText() {
        LedLightConfig saved = ButtonStyleHelper.getLedLightConfig(this);
        boolean isSaved = saved.configEquals(draftConfig);
        binding.btnLedApply.setText(isSaved ? R.string.led_applied_btn : R.string.led_apply_btn);
        binding.btnFullPreviewApply.setText(isSaved ? R.string.led_applied_btn : R.string.led_apply_btn);
    }

    private void finishScreen() {
        if (appliedInSession) {
            setResult(RESULT_OK);
        }
        finish();
        IosAnimHelper.applyCloseTransition(this);
    }
}
