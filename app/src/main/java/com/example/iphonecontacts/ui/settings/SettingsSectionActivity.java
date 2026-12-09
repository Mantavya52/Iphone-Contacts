package com.example.iphonecontacts.ui.settings;

import android.content.res.Configuration;
import android.os.Bundle;

import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

import com.example.iphonecontacts.R;
import com.example.iphonecontacts.databinding.ActivitySettingsSectionBinding;
import com.example.iphonecontacts.util.IosAnimHelper;

/**
 * Placeholder Liquid Glass page opened for individual Settings sections whose detailed features
 * will be configured in subsequent steps.
 */
public class SettingsSectionActivity extends AppCompatActivity {

    public static final String EXTRA_TITLE_RES = "extra_title_res";
    public static final String EXTRA_ICON_RES = "extra_icon_res";

    private ActivitySettingsSectionBinding binding;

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

        binding = ActivitySettingsSectionBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        int titleRes = getIntent().getIntExtra(EXTRA_TITLE_RES, R.string.settings);
        int iconRes = getIntent().getIntExtra(EXTRA_ICON_RES, R.drawable.ic_settings);
        String title = getString(titleRes);

        binding.tvSectionTitle.setText(title);
        binding.tvSectionCardTitle.setText(title);
        binding.tvSectionCardDesc.setText(getString(R.string.settings_section_placeholder_desc, title));
        binding.ivSectionIcon.setImageResource(iconRes);

        setupInsets();

        IosAnimHelper.applySpringTouch(binding.btnSectionBack);
        binding.btnSectionBack.setOnClickListener(v -> finishScreen());

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                finishScreen();
            }
        });
    }

    private void setupInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.getRoot(), (v, insets) -> {
            Insets sys = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            float density = getResources().getDisplayMetrics().density;
            int horizPad = getResources().getDimensionPixelSize(R.dimen.ios_screen_horizontal_padding);
            int headerHeight = Math.round(68f * density);
            binding.settingsSectionHeaderBar.getLayoutParams().height = sys.top + headerHeight;
            binding.settingsSectionHeaderBar.setPadding(
                    sys.left + horizPad,
                    sys.top,
                    sys.right + horizPad,
                    0);
            return insets;
        });
    }

    private void finishScreen() {
        finish();
        IosAnimHelper.applyCloseTransition(this);
    }
}
