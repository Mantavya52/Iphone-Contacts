package com.example.iphonecontacts.ui.settings;

import android.os.Bundle;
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
import com.example.iphonecontacts.databinding.ActivityAppIconPreviewBinding;
import com.example.iphonecontacts.util.AppIconHelper;
import com.example.iphonecontacts.util.AppIconHelper.AppIcon;
import com.example.iphonecontacts.util.IosAnimHelper;
import com.example.iphonecontacts.util.LiquidGlassHelper;

/**
 * Liquid Glass preview of one launcher icon option (large view plus a home-screen mock) with an
 * Apply button that switches the launcher icon.
 */
public class AppIconPreviewActivity extends AppCompatActivity {

    public static final String EXTRA_ICON_ID = "extra_icon_id";

    private ActivityAppIconPreviewBinding binding;
    private AppIcon previewIcon = AppIcon.DEFAULT;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WindowCompat.enableEdgeToEdge(getWindow());
        WindowInsetsControllerCompat controller =
                WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
        controller.setAppearanceLightStatusBars(false);
        controller.setAppearanceLightNavigationBars(false);

        binding = ActivityAppIconPreviewBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        previewIcon = AppIcon.fromId(getIntent().getStringExtra(EXTRA_ICON_ID));

        LiquidGlassHelper.applyDetailGradient(
                binding.appIconPreviewRoot,
                ContextCompat.getColor(this, R.color.ios_detail_fallback_top),
                ContextCompat.getColor(this, R.color.ios_detail_fallback_mid),
                ContextCompat.getColor(this, R.color.ios_detail_fallback_bottom),
                ContextCompat.getColor(this, R.color.ios_detail_fallback_glow));

        ViewCompat.setOnApplyWindowInsetsListener(binding.getRoot(), (v, insets) -> {
            Insets sys = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            float density = getResources().getDisplayMetrics().density;
            int horizPad = getResources().getDimensionPixelSize(R.dimen.ios_screen_horizontal_padding);
            binding.appIconPreviewTopBar.setPadding(
                    sys.left + horizPad,
                    sys.top + Math.round(14f * density),
                    sys.right + horizPad,
                    Math.round(14f * density));
            binding.appIconPreviewControls.setPadding(
                    sys.left + Math.round(24f * density),
                    0,
                    sys.right + Math.round(24f * density),
                    sys.bottom + Math.round(28f * density));
            return insets;
        });

        binding.ivAppIconPreviewLarge.setImageResource(previewIcon.drawableRes);
        binding.ivAppIconPreviewSmall.setImageResource(previewIcon.drawableRes);
        binding.tvAppIconPreviewName.setText(previewIcon.titleRes);
        binding.btnApplyAppIcon.setText(AppIconHelper.getCurrent(this) == previewIcon
                ? R.string.app_icon_applied : R.string.app_icon_apply);

        IosAnimHelper.applySpringTouch(binding.btnAppIconPreviewBack);
        IosAnimHelper.applySpringTouch(binding.btnApplyAppIcon);
        binding.btnAppIconPreviewBack.setOnClickListener(v -> finishScreen());
        binding.btnApplyAppIcon.setOnClickListener(v -> {
            AppIconHelper.apply(this, previewIcon);
            Toast.makeText(this, R.string.app_icon_applied_toast, Toast.LENGTH_SHORT).show();
            setResult(RESULT_OK);
            finishScreen();
        });

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                finishScreen();
            }
        });
    }

    private void finishScreen() {
        finish();
        IosAnimHelper.applyCloseTransition(this);
    }
}
