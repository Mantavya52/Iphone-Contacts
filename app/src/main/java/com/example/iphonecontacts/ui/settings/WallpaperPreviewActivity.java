package com.example.iphonecontacts.ui.settings;

import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

import com.example.iphonecontacts.R;
import com.example.iphonecontacts.databinding.ActivityWallpaperPreviewBinding;
import com.example.iphonecontacts.util.ButtonStyleHelper;
import com.example.iphonecontacts.util.IosAnimHelper;
import com.example.iphonecontacts.util.LiquidGlassHelper;
import com.example.iphonecontacts.util.WallpaperCatalog;

/**
 * Full-screen wallpaper preview displaying a realistic incoming or outgoing call UI
 * over the selected wallpaper. Preferences are only updated when the user taps Apply.
 */
public class WallpaperPreviewActivity extends AppCompatActivity {

    public static final String EXTRA_WALLPAPER_ID = "extra_wallpaper_id";
    public static final String EXTRA_WALLPAPER_TITLE = "extra_wallpaper_title";
    public static final String EXTRA_WALLPAPER_URL = "extra_wallpaper_url";
    public static final String EXTRA_IS_INCOMING = "extra_is_incoming";

    private ActivityWallpaperPreviewBinding binding;
    private WallpaperCatalog.WallpaperOption previewWallpaper =
            WallpaperCatalog.WallpaperOption.DEFAULT;
    private boolean isIncomingPreview = true;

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

        setupInsets();
        renderPreview();
        setupActions();

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                finishScreen();
            }
        });
    }

    private void setupInsets() {
        LiquidGlassHelper.applySpecularAvatarRing(binding.wallpaperPreviewAvatarRing);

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
                    sys.bottom + Math.round(28f * density));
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
        binding.tvWallpaperPreviewCallStatus.setText(
                isIncomingPreview
                        ? R.string.button_style_incoming_call
                        : R.string.in_call_calling);

        ButtonStyleHelper.ButtonStyle buttonStyle = ButtonStyleHelper.getSavedStyle(this);
        if (isIncomingPreview) {
            binding.previewIncomingControls.setVisibility(View.VISIBLE);
            binding.previewOutgoingControls.setVisibility(View.GONE);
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
            ButtonStyleHelper.applyEndCallButtonStyle(
                    binding.btnWpPreviewEnd,
                    binding.ivWpPreviewEnd,
                    buttonStyle,
                    28,
                    6f);
        }

        WallpaperCatalog.WallpaperOption currentlyApplied =
                WallpaperCatalog.getSavedWallpaper(this, isIncomingPreview);
        boolean alreadyApplied = currentlyApplied.id.equals(previewWallpaper.id);
        binding.badgeWallpaperPreviewApplied.setVisibility(alreadyApplied ? View.VISIBLE : View.GONE);
        binding.btnApplyWallpaper.setText(
                alreadyApplied ? R.string.wallpaper_applied : R.string.wallpaper_apply);
    }

    private void setupActions() {
        IosAnimHelper.applySpringTouch(binding.btnWallpaperPreviewBack);
        IosAnimHelper.applySpringTouch(binding.btnWpPreviewAccept);
        IosAnimHelper.applySpringTouch(binding.btnWpPreviewDecline);
        IosAnimHelper.applySpringTouch(binding.btnWpPreviewEnd);
        IosAnimHelper.applySpringTouch(binding.btnApplyWallpaper);

        binding.btnWallpaperPreviewBack.setOnClickListener(v -> finishScreen());

        // Confirmation / Apply button: saves wallpaper independently for incoming or outgoing calls.
        binding.btnApplyWallpaper.setOnClickListener(v -> {
            WallpaperCatalog.saveWallpaper(this, isIncomingPreview, previewWallpaper);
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

    private void finishScreen() {
        finish();
        IosAnimHelper.applyCloseTransition(this);
    }
}
