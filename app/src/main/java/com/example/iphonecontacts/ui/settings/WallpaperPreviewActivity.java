package com.example.iphonecontacts.ui.settings;

import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RelativeLayout;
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
import androidx.core.widget.ImageViewCompat;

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

    private enum SheetMode { DISPLAY, BUTTONS, BUTTON_STYLE }

    private ActivityWallpaperPreviewBinding binding;
    private WallpaperCatalog.WallpaperOption previewWallpaper =
            WallpaperCatalog.WallpaperOption.DEFAULT;
    private boolean isIncomingPreview = true;

    private CallerDisplayConfig draftDisplay;
    private CallerButtonsConfig draftButtons;
    private ButtonStyleHelper.ButtonStyle draftButtonStyle;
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
        draftButtonStyle = ButtonStyleHelper.getSavedStyle(this);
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

        if (isIncomingPreview) {
            binding.previewIncomingControls.setVisibility(View.VISIBLE);
            binding.previewOutgoingControls.setVisibility(View.GONE);
            binding.chipWpButtons.setVisibility(View.VISIBLE);
            binding.chipWpButtons.setText(R.string.button_style_title);
            renderIncomingButtonStyleStage();
        } else {
            binding.previewIncomingControls.setVisibility(View.GONE);
            binding.previewOutgoingControls.setVisibility(View.VISIBLE);
            binding.chipWpButtons.setVisibility(View.VISIBLE);
            binding.chipWpButtons.setText(R.string.caller_buttons_section_title);
            renderButtonsStage();
        }

        refreshApplyState();
    }

    private void renderIncomingButtonStyleStage() {
        if (draftButtonStyle == ButtonStyleHelper.ButtonStyle.SLIDE_TO_ANSWER) {
            binding.previewIncomingTwoButtonRow.setVisibility(View.GONE);
            binding.previewWpSlideToAnswer.setVisibility(View.VISIBLE);
            binding.previewWpSlideToAnswer.reset();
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
                    draftButtonStyle,
                    32,
                    8f);
        }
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
        if (!draftDisplay.configEquals(ButtonStyleHelper.getCallerDisplayConfig(this))) {
            return true;
        }
        if (isIncomingPreview) {
            return draftButtonStyle != ButtonStyleHelper.getSavedStyle(this);
        }
        return !draftButtons.configEquals(ButtonStyleHelper.getCallerButtonsConfig(this));
    }

    private void refreshApplyState() {
        WallpaperCatalog.WallpaperOption currentlyApplied =
                WallpaperCatalog.getSavedWallpaper(this, isIncomingPreview);
        boolean alreadyApplied = currentlyApplied.id.equals(previewWallpaper.id)
                && !hasUnsavedCallSettings();
        binding.badgeWallpaperPreviewApplied.setVisibility(alreadyApplied ? View.VISIBLE : View.GONE);
        ViewGroup.MarginLayoutParams titleLp =
                (ViewGroup.MarginLayoutParams) binding.tvWallpaperPreviewHeaderTitle.getLayoutParams();
        float density = getResources().getDisplayMetrics().density;
        int minSideMargin = Math.round(52f * density);
        if (alreadyApplied) {
            binding.badgeWallpaperPreviewApplied.measure(
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
            minSideMargin = Math.max(
                    minSideMargin,
                    binding.badgeWallpaperPreviewApplied.getMeasuredWidth() + Math.round(8f * density));
        }
        if (titleLp.leftMargin != minSideMargin || titleLp.rightMargin != minSideMargin) {
            titleLp.leftMargin = minSideMargin;
            titleLp.rightMargin = minSideMargin;
            titleLp.setMarginStart(minSideMargin);
            titleLp.setMarginEnd(minSideMargin);
            binding.tvWallpaperPreviewHeaderTitle.setLayoutParams(titleLp);
        }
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
        binding.chipWpButtons.setOnClickListener(v -> showSheet(
                isIncomingPreview ? SheetMode.BUTTON_STYLE : SheetMode.BUTTONS));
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
        // plus any Caller Display Info / Button Style / Caller Buttons changes made here.
        binding.btnApplyWallpaper.setOnClickListener(v -> {
            WallpaperCatalog.saveWallpaper(this, isIncomingPreview, previewWallpaper);
            if (!draftDisplay.configEquals(ButtonStyleHelper.getCallerDisplayConfig(this))) {
                ButtonStyleHelper.saveCallerDisplayConfig(this, draftDisplay);
            }
            if (isIncomingPreview) {
                if (draftButtonStyle != ButtonStyleHelper.getSavedStyle(this)) {
                    ButtonStyleHelper.saveSelectedStyle(this, draftButtonStyle);
                }
            } else if (!draftButtons.configEquals(ButtonStyleHelper.getCallerButtonsConfig(this))) {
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

    private void onButtonStyleChanged() {
        renderIncomingButtonStyleStage();
        refreshApplyState();
    }

    // ---- Glass bottom sheet ----

    private void showSheet(SheetMode mode) {
        sheetMode = mode;
        sheetVisible = true;
        int titleRes;
        if (mode == SheetMode.DISPLAY) {
            titleRes = R.string.caller_display_section_title;
        } else if (mode == SheetMode.BUTTON_STYLE) {
            titleRes = R.string.button_style_title;
        } else {
            titleRes = R.string.caller_buttons_section_title;
        }
        binding.tvWpSheetTitle.setText(titleRes);
        binding.wpSheetDisplayToggles.setVisibility(
                mode == SheetMode.DISPLAY ? View.VISIBLE : View.GONE);
        binding.wpSwitchLedBorder.setVisibility(
                mode == SheetMode.BUTTONS ? View.VISIBLE : View.GONE);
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
        View parent = row.getParent() instanceof View ? (View) row.getParent() : null;
        int preservedScrollX = parent instanceof HorizontalScrollView ? parent.getScrollX() : 0;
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
        } else if (sheetMode == SheetMode.BUTTON_STYLE) {
            for (ButtonStyleHelper.ButtonStyle style : ButtonStyleHelper.ButtonStyle.values()) {
                addButtonStyleChip(row, style);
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
        if (parent instanceof HorizontalScrollView) {
            parent.post(() -> parent.setScrollX(preservedScrollX));
        }
    }

    private void addButtonStyleChip(LinearLayout row, ButtonStyleHelper.ButtonStyle style) {
        float d = getResources().getDisplayMetrics().density;
        int accent = ContextCompat.getColor(this, R.color.led_accent_orange);
        int muted = 0xB3FFFFFF;
        boolean selected = style == draftButtonStyle;

        LinearLayout chip = new LinearLayout(this);
        chip.setOrientation(LinearLayout.VERTICAL);
        chip.setGravity(Gravity.CENTER_HORIZONTAL);
        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(
                Math.round(92f * d), ViewGroup.LayoutParams.WRAP_CONTENT);
        cardLp.setMarginEnd(Math.round(8f * d));
        chip.setLayoutParams(cardLp);
        chip.setPadding(
                Math.round(8f * d), Math.round(10f * d),
                Math.round(8f * d), Math.round(10f * d));
        chip.setClipChildren(false);
        chip.setClipToPadding(false);
        chip.setClickable(true);
        chip.setFocusable(true);

        GradientDrawable cardBg = new GradientDrawable();
        cardBg.setShape(GradientDrawable.RECTANGLE);
        cardBg.setCornerRadius(16f * d);
        cardBg.setColor(selected ? 0x33FFFFFF : 0x1AFFFFFF);
        cardBg.setStroke(
                Math.round((selected ? 1.5f : 1f) * d),
                selected ? accent : 0x3DFFFFFF);
        chip.setBackground(cardBg);

        FrameLayout previewBox = new FrameLayout(this);
        previewBox.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.round(38f * d)));
        previewBox.setClipChildren(false);
        previewBox.setClipToPadding(false);

        if (style == ButtonStyleHelper.ButtonStyle.SLIDE_TO_ANSWER) {
            RelativeLayout track = new RelativeLayout(this);
            FrameLayout.LayoutParams trackLp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    Math.round(28f * d),
                    Gravity.CENTER);
            track.setLayoutParams(trackLp);
            track.setBackgroundResource(R.drawable.bg_slide_to_answer_track);
            track.setBackgroundTintList(ColorStateList.valueOf(0x806A7284));
            int pad = Math.round(3f * d);
            track.setPadding(pad, pad, pad, pad);

            FrameLayout thumb = new FrameLayout(this);
            int thumbSize = Math.round(22f * d);
            RelativeLayout.LayoutParams thumbLp = new RelativeLayout.LayoutParams(thumbSize, thumbSize);
            thumbLp.addRule(RelativeLayout.ALIGN_PARENT_START);
            thumbLp.addRule(RelativeLayout.CENTER_VERTICAL);
            thumb.setId(View.generateViewId());
            thumb.setLayoutParams(thumbLp);
            thumb.setBackgroundResource(R.drawable.bg_slide_thumb_white);

            ImageView thumbIcon = new ImageView(this);
            int iconSize = Math.round(11f * d);
            thumbIcon.setLayoutParams(new FrameLayout.LayoutParams(
                    iconSize, iconSize, Gravity.CENTER));
            thumbIcon.setImageResource(R.drawable.ic_phone);
            ImageViewCompat.setImageTintList(
                    thumbIcon,
                    ColorStateList.valueOf(ContextCompat.getColor(this, R.color.ios_green)));
            thumb.addView(thumbIcon);
            track.addView(thumb);

            TextView slideLabel = new TextView(this);
            RelativeLayout.LayoutParams slideLabelLp = new RelativeLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            slideLabelLp.addRule(RelativeLayout.END_OF, thumb.getId());
            slideLabelLp.addRule(RelativeLayout.CENTER_VERTICAL);
            slideLabelLp.setMarginStart(Math.round(4f * d));
            slideLabelLp.setMarginEnd(Math.round(4f * d));
            slideLabel.setLayoutParams(slideLabelLp);
            slideLabel.setText(R.string.slide_to_answer);
            slideLabel.setTextColor(0xFFFFFFFF);
            slideLabel.setTextSize(8.5f);
            slideLabel.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
            slideLabel.setSingleLine(true);
            slideLabel.setEllipsize(TextUtils.TruncateAt.END);
            slideLabel.setGravity(Gravity.CENTER_VERTICAL);
            track.addView(slideLabel);

            previewBox.addView(track);
        } else {
            LinearLayout pair = new LinearLayout(this);
            pair.setOrientation(LinearLayout.HORIZONTAL);
            pair.setGravity(Gravity.CENTER);
            pair.setClipChildren(false);
            pair.setClipToPadding(false);
            pair.setLayoutParams(new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.CENTER));

            int btnSize = Math.round(30f * d);
            FrameLayout declineBox = new FrameLayout(this);
            LinearLayout.LayoutParams declineLp = new LinearLayout.LayoutParams(btnSize, btnSize);
            declineLp.setMarginEnd(Math.round(6f * d));
            declineBox.setLayoutParams(declineLp);
            ImageView declineIv = new ImageView(this);
            declineBox.addView(declineIv, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    Gravity.CENTER));

            FrameLayout acceptBox = new FrameLayout(this);
            acceptBox.setLayoutParams(new LinearLayout.LayoutParams(btnSize, btnSize));
            ImageView acceptIv = new ImageView(this);
            acceptBox.addView(acceptIv, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    Gravity.CENTER));

            ButtonStyleHelper.applyPreviewButtonPair(
                    acceptBox, acceptIv, declineBox, declineIv, style, 15, 2f);

            pair.addView(declineBox);
            pair.addView(acceptBox);
            previewBox.addView(pair);
        }

        TextView name = new TextView(this);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Math.round(7f * d);
        name.setLayoutParams(lp);
        name.setGravity(Gravity.CENTER);
        name.setMaxLines(1);
        name.setEllipsize(TextUtils.TruncateAt.END);
        name.setText(style.titleRes);
        name.setTextSize(11f);
        name.setTextColor(selected ? accent : muted);
        name.setTypeface(selected
                ? android.graphics.Typeface.DEFAULT_BOLD
                : android.graphics.Typeface.DEFAULT);

        chip.addView(previewBox);
        chip.addView(name);
        IosAnimHelper.applySpringTouch(chip);
        chip.setOnClickListener(v -> {
            if (draftButtonStyle != style) {
                draftButtonStyle = style;
                buildSheetChips();
                onButtonStyleChanged();
            }
        });
        row.addView(chip);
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
