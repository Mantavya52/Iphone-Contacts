package com.example.iphonecontacts.ui.settings;

import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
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
import com.example.iphonecontacts.databinding.ActivityCallThemePreviewBinding;
import com.example.iphonecontacts.ui.call.CallThemeStageView;
import com.example.iphonecontacts.util.CallThemeCatalog;
import com.example.iphonecontacts.util.CallThemeCatalog.CallThemeOption;
import com.example.iphonecontacts.util.IosAnimHelper;
import com.example.iphonecontacts.util.LiquidGlassHelper;

/**
 * Full-screen Call Theme preview allowing the user to toggle between Incoming and Outgoing
 * call layouts and permanently apply the chosen Call Theme via SharedPreferences.
 */
public class CallThemePreviewActivity extends AppCompatActivity {

    public static final String EXTRA_CALL_THEME_ID = "extra_call_theme_id";

    private ActivityCallThemePreviewBinding binding;
    private CallThemeOption previewTheme = CallThemeOption.DEFAULT;
    private boolean isIncomingPreview = true;
    private boolean previewMuted = false;
    private boolean previewSpeaker = false;
    private boolean previewHold = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WindowCompat.enableEdgeToEdge(getWindow());

        previewTheme = CallThemeOption.fromId(
                getIntent().getStringExtra(EXTRA_CALL_THEME_ID));

        WindowInsetsControllerCompat controller =
                WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
        controller.setAppearanceLightStatusBars(previewTheme.usesLightStatusBar);
        controller.setAppearanceLightNavigationBars(false);

        binding = ActivityCallThemePreviewBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        setupBackdropAndInsets();
        setupStageInteractions();
        setupActions();
        renderPreview();

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                finishScreen();
            }
        });
    }

    private void setupBackdropAndInsets() {
        LiquidGlassHelper.applyDetailGradient(
                binding.callThemePreviewRoot,
                0xFF282B3A,
                0xFF1E2230,
                0xFF141722,
                0x3058628E);

        if (previewTheme.usesLightStatusBar) {
            float density = getResources().getDisplayMetrics().density;
            GradientDrawable backDark = new GradientDrawable();
            backDark.setShape(GradientDrawable.OVAL);
            backDark.setColor(0x9E20222A);
            binding.btnCallThemePreviewBack.setBackground(backDark);

            GradientDrawable pillDark = new GradientDrawable();
            pillDark.setShape(GradientDrawable.RECTANGLE);
            pillDark.setCornerRadius(100f * density);
            pillDark.setColor(0x9E20222A);
            binding.pillPreviewMode.setBackground(pillDark);
        }

        ViewCompat.setOnApplyWindowInsetsListener(binding.getRoot(), (v, insets) -> {
            Insets sys = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            float density = getResources().getDisplayMetrics().density;
            int horizPad = getResources().getDimensionPixelSize(R.dimen.ios_screen_horizontal_padding);
            binding.callThemePreviewTopBar.setPadding(
                    sys.left + horizPad,
                    sys.top + Math.round(16f * density),
                    sys.right + horizPad,
                    Math.round(10f * density));
            binding.callThemePreviewBottom.setPadding(
                    sys.left + Math.round(24f * density),
                    0,
                    sys.right + Math.round(24f * density),
                    sys.bottom + Math.round(20f * density));

            int stageTop = sys.top + Math.round(70f * density);
            int stageBottom = sys.bottom + Math.round(80f * density);
            binding.previewCallThemeStage.setInsets(stageTop, stageBottom);
            return insets;
        });
    }

    private void setupStageInteractions() {
        binding.previewCallThemeStage.setThumbnailMode(false);
        binding.previewCallThemeStage.setActionListener(new CallThemeStageView.ThemeActionListener() {
            @Override
            public void onAcceptClicked() {
                binding.previewCallThemeStage.postDelayed(
                        () -> binding.previewCallThemeStage.resetSlideToAnswer(), 380L);
            }

            @Override
            public void onDeclineClicked() {
            }

            @Override
            public void onMessageClicked() {
            }

            @Override
            public void onVoicemailClicked() {
            }

            @Override
            public void onMuteClicked() {
                previewMuted = !previewMuted;
                renderPreview();
            }

            @Override
            public void onKeypadClicked() {
            }

            @Override
            public void onSpeakerClicked() {
                previewSpeaker = !previewSpeaker;
                renderPreview();
            }

            @Override
            public void onHoldClicked() {
                previewHold = !previewHold;
                renderPreview();
            }

            @Override
            public void onEndClicked() {
            }
        });
    }

    private void setupActions() {
        IosAnimHelper.applySpringTouch(binding.btnCallThemePreviewBack);
        IosAnimHelper.applySpringTouch(binding.tabPreviewIncoming);
        IosAnimHelper.applySpringTouch(binding.tabPreviewOutgoing);
        IosAnimHelper.applySpringTouch(binding.btnApplyCallTheme);

        binding.btnCallThemePreviewBack.setOnClickListener(v -> finishScreen());
        binding.tabPreviewIncoming.setOnClickListener(v -> {
            if (!isIncomingPreview) {
                isIncomingPreview = true;
                renderPreview();
            }
        });
        binding.tabPreviewOutgoing.setOnClickListener(v -> {
            if (isIncomingPreview) {
                isIncomingPreview = false;
                renderPreview();
            }
        });

        binding.btnApplyCallTheme.setOnClickListener(v -> {
            CallThemeCatalog.saveCallTheme(this, previewTheme);
            Toast.makeText(this, R.string.call_theme_applied_toast, Toast.LENGTH_SHORT).show();
            setResult(RESULT_OK);
            finish();
            IosAnimHelper.applyCloseTransition(this);
        });
    }

    private void renderPreview() {
        updateSegmentedTabs();

        boolean isDefault = previewTheme == CallThemeOption.DEFAULT;
        binding.previewDefaultFallback.setVisibility(isDefault ? View.VISIBLE : View.GONE);
        binding.previewCallThemeStage.setVisibility(isDefault ? View.GONE : View.VISIBLE);

        if (isDefault) {
            binding.tvDefaultPreviewStatus.setText(
                    isIncomingPreview ? R.string.button_style_incoming_call : R.string.in_call_calling);
        } else {
            String status = isIncomingPreview
                    ? getString(R.string.button_style_incoming_call)
                    : "00:19";
            binding.previewCallThemeStage.bind(
                    previewTheme,
                    isIncomingPreview,
                    getString(R.string.call_theme_sample_name),
                    status,
                    null,
                    getString(R.string.call_theme_sample_number),
                    previewMuted,
                    previewSpeaker,
                    previewHold);
        }

        boolean alreadyApplied = CallThemeCatalog.getSavedCallTheme(this) == previewTheme;
        binding.btnApplyCallTheme.setText(
                alreadyApplied ? R.string.call_theme_applied : R.string.call_theme_apply);
    }

    private void updateSegmentedTabs() {
        float density = getResources().getDisplayMetrics().density;
        GradientDrawable activePill = new GradientDrawable();
        activePill.setShape(GradientDrawable.RECTANGLE);
        activePill.setCornerRadius(100f * density);
        activePill.setColor(0x55FFFFFF);

        binding.tabPreviewIncoming.setBackground(isIncomingPreview ? activePill : null);
        binding.tabPreviewOutgoing.setBackground(!isIncomingPreview ? activePill : null);
        binding.tabPreviewIncoming.setTextColor(isIncomingPreview ? Color.WHITE : 0xB8FFFFFF);
        binding.tabPreviewOutgoing.setTextColor(!isIncomingPreview ? Color.WHITE : 0xB8FFFFFF);
    }

    private void finishScreen() {
        finish();
        IosAnimHelper.applyCloseTransition(this);
    }
}
