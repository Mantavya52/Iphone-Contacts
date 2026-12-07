package com.example.iphonecontacts.ui.settings;

import android.os.Bundle;
import android.view.View;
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
import com.example.iphonecontacts.databinding.ActivityButtonStylePreviewBinding;
import com.example.iphonecontacts.util.ButtonStyleHelper;
import com.example.iphonecontacts.util.IosAnimHelper;
import com.example.iphonecontacts.util.LiquidGlassHelper;

/**
 * Full-screen iOS Liquid Glass preview showing the exact selected Accept & Decline button style
 * and allowing the user to confirm and permanently apply it via SharedPreferences.
 */
public class ButtonStylePreviewActivity extends AppCompatActivity {

    public static final String EXTRA_STYLE_ID = "extra_style_id";

    private ActivityButtonStylePreviewBinding binding;
    private ButtonStyleHelper.ButtonStyle previewStyle = ButtonStyleHelper.ButtonStyle.DEFAULT;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WindowCompat.enableEdgeToEdge(getWindow());
        WindowInsetsControllerCompat controller =
                WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
        controller.setAppearanceLightStatusBars(false);
        controller.setAppearanceLightNavigationBars(false);

        binding = ActivityButtonStylePreviewBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        previewStyle = ButtonStyleHelper.ButtonStyle.fromId(
                getIntent().getStringExtra(EXTRA_STYLE_ID));

        setupBackdropAndInsets();
        renderStylePreview();
        setupActions();

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                finishScreen();
            }
        });
    }

    private void setupBackdropAndInsets() {
        LiquidGlassHelper.applyDetailGradient(
                binding.buttonStylePreviewRoot,
                ContextCompat.getColor(this, R.color.ios_detail_fallback_top),
                ContextCompat.getColor(this, R.color.ios_detail_fallback_mid),
                ContextCompat.getColor(this, R.color.ios_detail_fallback_bottom),
                ContextCompat.getColor(this, R.color.ios_detail_fallback_glow));
        LiquidGlassHelper.applySpecularAvatarRing(binding.previewAvatarRing);

        ViewCompat.setOnApplyWindowInsetsListener(binding.getRoot(), (v, insets) -> {
            Insets sys = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            float density = getResources().getDisplayMetrics().density;
            int horizPad = getResources().getDimensionPixelSize(R.dimen.ios_screen_horizontal_padding);
            binding.previewTopBar.setPadding(
                    sys.left + horizPad,
                    sys.top + Math.round(14f * density),
                    sys.right + horizPad,
                    Math.round(14f * density));
            binding.previewControlsContainer.setPadding(
                    sys.left + Math.round(24f * density),
                    0,
                    sys.right + Math.round(24f * density),
                    sys.bottom + Math.round(28f * density));
            return insets;
        });
    }

    private void renderStylePreview() {
        binding.tvPreviewStyleName.setText(previewStyle.titleRes);
        if (previewStyle == ButtonStyleHelper.ButtonStyle.SLIDE_TO_ANSWER) {
            binding.previewTwoButtonRow.setVisibility(View.GONE);
            binding.previewSlideToAnswer.setVisibility(View.VISIBLE);
            binding.previewSlideToAnswer.setOnSlideCompleteListener(() ->
                    binding.previewSlideToAnswer.postDelayed(
                            () -> binding.previewSlideToAnswer.reset(), 400L));
        } else {
            binding.previewTwoButtonRow.setVisibility(View.VISIBLE);
            binding.previewSlideToAnswer.setVisibility(View.GONE);
            ButtonStyleHelper.applyPreviewButtonPair(
                    binding.btnPreviewAccept,
                    binding.ivPreviewAccept,
                    binding.btnPreviewDecline,
                    binding.ivPreviewDecline,
                    previewStyle,
                    34,
                    8f);
        }

        boolean alreadyApplied = ButtonStyleHelper.getSavedStyle(this) == previewStyle;
        binding.btnApplyButtonStyle.setText(
                alreadyApplied ? R.string.button_style_applied : R.string.button_style_apply);
    }

    private void setupActions() {
        IosAnimHelper.applySpringTouch(binding.btnPreviewBack);
        IosAnimHelper.applySpringTouch(binding.btnPreviewAccept);
        IosAnimHelper.applySpringTouch(binding.btnPreviewDecline);
        IosAnimHelper.applySpringTouch(binding.btnApplyButtonStyle);

        binding.btnPreviewBack.setOnClickListener(v -> finishScreen());

        // Confirmation / Apply button: saves selected style permanently to SharedPreferences.
        binding.btnApplyButtonStyle.setOnClickListener(v -> {
            ButtonStyleHelper.saveSelectedStyle(this, previewStyle);
            Toast.makeText(this, R.string.button_style_applied_toast, Toast.LENGTH_SHORT).show();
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
