package com.example.iphonecontacts.ui.settings;

import android.content.Intent;
import android.content.res.Configuration;
import android.os.Bundle;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.DrawableRes;
import androidx.annotation.StringRes;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

import com.example.iphonecontacts.R;
import com.example.iphonecontacts.call.FlashCallController;
import com.example.iphonecontacts.databinding.ActivitySettingsBinding;
import com.example.iphonecontacts.util.ButtonStyleHelper;
import com.example.iphonecontacts.util.CallThemeCatalog;
import com.example.iphonecontacts.util.CallerDisplayConfig;
import com.example.iphonecontacts.util.IosAnimHelper;

/**
 * Full-screen iOS Liquid Glass Settings screen opened from the Calls header Settings button.
 */
public class SettingsActivity extends AppCompatActivity {

    private ActivitySettingsBinding binding;
    private boolean isSyncingFlashToggle = false;
    private boolean isSyncingFlipToggle = false;

    private final ActivityResultLauncher<Intent> childSettingsLauncher =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() == RESULT_OK) {
                    setResult(RESULT_OK);
                }
                refreshSettingsState();
            });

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

        binding = ActivitySettingsBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        setupInsets();
        setupActions();
        refreshSettingsState();

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                finishScreen();
            }
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshSettingsState();
    }

    private void setupInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.getRoot(), (v, insets) -> {
            Insets sys = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            float density = getResources().getDisplayMetrics().density;
            int horizPad = getResources().getDimensionPixelSize(R.dimen.ios_screen_horizontal_padding);
            int headerHeight = Math.round(68f * density);
            binding.settingsHeaderBar.getLayoutParams().height = sys.top + headerHeight;
            binding.settingsHeaderBar.setPadding(
                    sys.left + horizPad,
                    sys.top,
                    sys.right + horizPad,
                    0);
            binding.settingsScroll.setPadding(
                    sys.left,
                    sys.top + headerHeight,
                    sys.right,
                    sys.bottom + Math.round(28f * density));
            return insets;
        });
    }

    private void setupActions() {
        IosAnimHelper.applySpringTouch(binding.btnSettingsBack);
        binding.btnSettingsBack.setOnClickListener(v -> finishScreen());

        // 1. Button Style
        binding.rowSettingsButtonStyle.setOnClickListener(v -> {
            childSettingsLauncher.launch(new Intent(this, ButtonStyleActivity.class));
            IosAnimHelper.applyOpenTransition(this);
        });

        // 2. Change Wallpaper
        binding.rowSettingsChangeWallpaper.setOnClickListener(v -> {
            childSettingsLauncher.launch(new Intent(this, WallpaperActivity.class));
            IosAnimHelper.applyOpenTransition(this);
        });

        // 3. Theme (Light / Dark toggle)
        binding.rowSettingsTheme.setOnClickListener(v -> toggleThemeSelection());

        // 4. Flash on Call (SwitchCompat toggle)
        binding.switchFlashOnCall.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (isSyncingFlashToggle) {
                return;
            }
            ButtonStyleHelper.setFlashOnCallEnabled(this, isChecked);
            if (!isChecked) {
                FlashCallController.getInstance().stopFlashing();
            }
        });
        binding.rowSettingsFlashOnCall.setOnClickListener(v -> binding.switchFlashOnCall.toggle());

        // Flip to Silence (SwitchCompat toggle)
        binding.switchFlipToSilence.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (isSyncingFlipToggle) {
                return;
            }
            ButtonStyleHelper.setFlipToSilenceEnabled(this, isChecked);
        });
        binding.rowSettingsFlipToSilence.setOnClickListener(v -> binding.switchFlipToSilence.toggle());

        // 5. LED Light Display
        binding.rowSettingsLedLightDisplay.setOnClickListener(v -> {
            childSettingsLauncher.launch(new Intent(this, LedLightActivity.class));
            IosAnimHelper.applyOpenTransition(this);
        });

        // 6. Customize Call
        binding.rowSettingsCustomizeCall.setOnClickListener(v -> {
            childSettingsLauncher.launch(new Intent(this, CustomizeCallActivity.class));
            IosAnimHelper.applyOpenTransition(this);
        });

        // 7. Call Theme
        binding.rowSettingsCallTheme.setOnClickListener(v -> {
            childSettingsLauncher.launch(new Intent(this, CallThemeActivity.class));
            IosAnimHelper.applyOpenTransition(this);
        });

        // 8. Manage speed dial
        binding.rowSettingsSpeedDial.setOnClickListener(v -> {
            startActivity(new Intent(this, SpeedDialSettingsActivity.class));
            IosAnimHelper.applyOpenTransition(this);
        });

        // 9. Other (placeholder page)
        binding.rowSettingsOther.setOnClickListener(v -> openSectionPage(
                R.string.settings_other, R.drawable.ic_other_settings));
    }

    private void toggleThemeSelection() {
        boolean currentlyDark = ButtonStyleHelper.isDarkThemeActive(this);
        boolean nextIsDark = !currentlyDark;
        String nextThemeMode = nextIsDark
                ? ButtonStyleHelper.THEME_MODE_DARK
                : ButtonStyleHelper.THEME_MODE_LIGHT;
        ButtonStyleHelper.saveThemeMode(this, nextThemeMode);
        updateThemeUi(nextIsDark);
        ButtonStyleHelper.applySavedTheme(this);
    }

    private void openSectionPage(@StringRes int titleRes, @DrawableRes int iconRes) {
        Intent intent = new Intent(this, SettingsSectionActivity.class);
        intent.putExtra(SettingsSectionActivity.EXTRA_TITLE_RES, titleRes);
        intent.putExtra(SettingsSectionActivity.EXTRA_ICON_RES, iconRes);
        startActivity(intent);
        IosAnimHelper.applyOpenTransition(this);
    }

    private void refreshSettingsState() {
        if (binding == null) {
            return;
        }
        ButtonStyleHelper.ButtonStyle savedStyle = ButtonStyleHelper.getSavedStyle(this);
        binding.tvCurrentButtonStyle.setText(savedStyle.titleRes);
        CallerDisplayConfig displayConfig = ButtonStyleHelper.getCallerDisplayConfig(this);
        binding.tvCurrentCustomizeCall.setText(displayConfig.style.titleRes);
        CallThemeCatalog.CallThemeOption callTheme = CallThemeCatalog.getSavedCallTheme(this);
        binding.tvCurrentCallTheme.setText(callTheme.titleRes);
        updateThemeUi(ButtonStyleHelper.isDarkThemeActive(this));
        syncFlashToggleState();
        boolean flipEnabled = ButtonStyleHelper.isFlipToSilenceEnabled(this);
        if (binding.switchFlipToSilence.isChecked() != flipEnabled) {
            isSyncingFlipToggle = true;
            binding.switchFlipToSilence.setChecked(flipEnabled);
            isSyncingFlipToggle = false;
        }
    }

    private void updateThemeUi(boolean isDarkMode) {
        if (binding == null) {
            return;
        }
        binding.ivSettingsThemeIcon.setImageResource(
                isDarkMode ? R.drawable.ic_theme_moon : R.drawable.ic_theme_sun);
        binding.tvCurrentTheme.setText(isDarkMode ? "Dark" : "Light");
    }

    private void syncFlashToggleState() {
        if (binding == null) {
            return;
        }
        boolean enabled = ButtonStyleHelper.isFlashOnCallEnabled(this);
        if (binding.switchFlashOnCall.isChecked() != enabled) {
            isSyncingFlashToggle = true;
            binding.switchFlashOnCall.setChecked(enabled);
            isSyncingFlashToggle = false;
        }
    }

    private void finishScreen() {
        finish();
        IosAnimHelper.applyCloseTransition(this);
    }
}
