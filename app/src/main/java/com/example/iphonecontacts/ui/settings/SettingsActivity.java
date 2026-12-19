package com.example.iphonecontacts.ui.settings;

import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.view.View;
import android.view.animation.AnimationUtils;
import android.view.animation.LayoutAnimationController;
import android.widget.TextView;
import android.content.res.Configuration;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.DrawableRes;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.content.FileProvider;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

import com.example.iphonecontacts.R;
import com.example.iphonecontacts.call.FlashCallController;
import com.example.iphonecontacts.databinding.ActivitySettingsBinding;
import com.example.iphonecontacts.databinding.DialogAfterCallDisableConfirmBinding;
import com.example.iphonecontacts.util.AppLanguageStore;
import com.example.iphonecontacts.util.ButtonStyleHelper;
import com.example.iphonecontacts.util.CallThemeCatalog;
import com.example.iphonecontacts.util.CallerDisplayConfig;
import com.example.iphonecontacts.util.HomeCountryStore;
import com.example.iphonecontacts.util.IosAnimHelper;
import com.example.iphonecontacts.util.KeypadSoundStore;
import com.example.iphonecontacts.util.LiquidGlassHelper;
import com.example.iphonecontacts.util.QuickRepliesStore;
import com.example.iphonecontacts.util.SimSelector;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Full-screen iOS Liquid Glass Settings screen opened from the Calls header Settings button.
 */
public class SettingsActivity extends AppCompatActivity {

    private ActivitySettingsBinding binding;
    private boolean isSyncingFlashToggle = false;
    private boolean isSyncingFlashSilentToggle = false;
    private boolean isSyncingFlipToggle = false;
    private boolean isSyncingPowerEndCallToggle = false;
    private boolean isSyncingAfterCallToggle = false;
    @Nullable
    private AlertDialog afterCallDisableDialog;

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

    @Override
    protected void onDestroy() {
        if (afterCallDisableDialog != null && afterCallDisableDialog.isShowing()) {
            afterCallDisableDialog.dismiss();
        }
        super.onDestroy();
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
            if (!ButtonStyleHelper.shouldFlashOnCall(this)) {
                FlashCallController.getInstance().stopFlashing();
            }
        });
        binding.rowSettingsFlashOnCall.setOnClickListener(v -> binding.switchFlashOnCall.toggle());

        // Flash in Silent Mode Only (SwitchCompat toggle)
        binding.switchFlashSilentOnly.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (isSyncingFlashSilentToggle) {
                return;
            }
            ButtonStyleHelper.setFlashInSilentModeOnlyEnabled(this, isChecked);
            if (!ButtonStyleHelper.shouldFlashOnCall(this)) {
                FlashCallController.getInstance().stopFlashing();
            }
        });
        binding.rowSettingsFlashSilentOnly.setOnClickListener(
                v -> binding.switchFlashSilentOnly.toggle());

        // Flip to Silence (SwitchCompat toggle)
        binding.switchFlipToSilence.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (isSyncingFlipToggle) {
                return;
            }
            ButtonStyleHelper.setFlipToSilenceEnabled(this, isChecked);
        });
        binding.rowSettingsFlipToSilence.setOnClickListener(v -> binding.switchFlipToSilence.toggle());

        // Press power button to end calls (SwitchCompat toggle)
        binding.switchPowerButtonEndsCall.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (isSyncingPowerEndCallToggle) {
                return;
            }
            ButtonStyleHelper.setPowerButtonEndsCallEnabled(this, isChecked);
        });
        binding.rowSettingsPowerButtonEndsCall.setOnClickListener(
                v -> binding.switchPowerButtonEndsCall.toggle());

        // After-Call Screen (SwitchCompat toggle)
        binding.switchAfterCall.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (isSyncingAfterCallToggle) {
                return;
            }
            if (!isChecked) {
                // Keep feature and toggle enabled until the user explicitly confirms "Proceed".
                setAfterCallSwitchChecked(true);
                showAfterCallDisableConfirmDialog();
                return;
            }
            ButtonStyleHelper.setAfterCallEnabled(this, true);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && !Settings.canDrawOverlays(this)) {
                promptOverlayPermissionForAfterCall();
            }
        });
        binding.rowSettingsAfterCall.setOnClickListener(v -> binding.switchAfterCall.toggle());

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

        // Keypad Sound
        binding.rowSettingsKeypadSound.setOnClickListener(v -> {
            childSettingsLauncher.launch(new Intent(this, KeypadSoundActivity.class));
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

        // Quick Responses
        binding.rowSettingsQuickReplies.setOnClickListener(v -> {
            childSettingsLauncher.launch(new Intent(this, QuickRepliesSettingsActivity.class));
            IosAnimHelper.applyOpenTransition(this);
        });

        // Check Duplicate Contacts
        binding.rowSettingsDuplicateContacts.setOnClickListener(v -> {
            childSettingsLauncher.launch(new Intent(this, DuplicateContactsActivity.class));
            IosAnimHelper.applyOpenTransition(this);
        });

        // App language
        IosAnimHelper.applySpringTouch(binding.rowSettingsAppLanguage);
        binding.rowSettingsAppLanguage.setOnClickListener(v -> showAppLanguagePicker());

        // Default SIM
        binding.rowSettingsDefaultSim.setOnClickListener(v -> {
            childSettingsLauncher.launch(new Intent(this, DefaultSimActivity.class));
            IosAnimHelper.applyOpenTransition(this);
        });

        // Default home country
        IosAnimHelper.applySpringTouch(binding.rowSettingsHomeCountry);
        binding.rowSettingsHomeCountry.setOnClickListener(v -> showHomeCountryPicker());

        // Rate Us
        binding.rowSettingsRateUs.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                gotoStore(SettingsActivity.this);
            }
        });

        // Privacy Policy
        binding.rowSettingsPrivacyPolicy.setOnClickListener(v ->
                Toast.makeText(this, R.string.settings_privacy_policy_toast, Toast.LENGTH_SHORT).show());

        // Share App
        binding.rowSettingsShareApp.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                shareapp(SettingsActivity.this);
            }
        });
    }

    private void showAppLanguagePicker() {
        int count = AppLanguageStore.LANGUAGES.length;
        String[] items = new String[count + 1];
        items[0] = getString(R.string.language_system_default);
        for (int i = 0; i < count; i++) {
            items[i + 1] = AppLanguageStore.LANGUAGES[i].nativeName;
        }
        int checked = AppLanguageStore.getSelectedIndex() + 1;
        new AlertDialog.Builder(this)
                .setTitle(R.string.settings_app_language)
                .setSingleChoiceItems(items, checked, (dialog, which) -> {
                    dialog.dismiss();
                    if (which != checked) {
                        // Recreates every visible activity with the new locale.
                        AppLanguageStore.apply(which - 1);
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void showHomeCountryPicker() {
        List<HomeCountryStore.Country> all = HomeCountryStore.getCountries();
        List<HomeCountryStore.Country> shown = new ArrayList<>(all);
        int textColor = getColor(R.color.ios_text_primary);
        ArrayAdapter<String> adapter = new ArrayAdapter<String>(
                this, android.R.layout.simple_list_item_1, new ArrayList<>()) {
            @Override
            public View getView(int position, View convertView, ViewGroup parent) {
                TextView tv = (TextView) super.getView(position, convertView, parent);
                tv.setTextColor(textColor);
                tv.setTextSize(16f);
                return tv;
            }
        };
        Runnable refill = () -> {
            adapter.clear();
            for (HomeCountryStore.Country c : shown) {
                adapter.add(c.label());
            }
            adapter.notifyDataSetChanged();
        };
        refill.run();

        float density = getResources().getDisplayMetrics().density;
        int pad = Math.round(16f * density);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, pad / 2, pad, 0);
        EditText search = new EditText(this);
        search.setHint(R.string.home_country_search_hint);
        search.setSingleLine(true);
        search.setBackgroundResource(R.drawable.bg_glass_search_pill);
        search.setTextColor(textColor);
        search.setHintTextColor(getColor(R.color.ios_text_secondary));
        search.setPadding(pad, 0, pad, 0);
        ListView list = new ListView(this);
        list.setAdapter(adapter);
        list.setDivider(null);
        list.setVerticalScrollBarEnabled(false);
        list.setLayoutAnimation(new LayoutAnimationController(
                AnimationUtils.loadAnimation(this, R.anim.glass_fade_scale_in), 0.08f));
        LinearLayout.LayoutParams searchLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.round(44f * density));
        searchLp.bottomMargin = pad / 2;
        root.addView(search, searchLp);
        int listMaxHeight = Math.min(
                Math.round(360f * density),
                Math.round(getResources().getDisplayMetrics().heightPixels * 0.42f));
        root.addView(list, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, listMaxHeight));

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(R.string.settings_home_country)
                .setView(root)
                .setNegativeButton(android.R.string.cancel, null)
                .create();

        search.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int st, int c, int a) {
            }

            @Override
            public void onTextChanged(CharSequence s, int st, int b, int c) {
                String q = s.toString().trim().toLowerCase(Locale.getDefault());
                shown.clear();
                for (HomeCountryStore.Country country : all) {
                    if (q.isEmpty() || country.name.toLowerCase(Locale.getDefault()).contains(q)
                            || country.dialCode.startsWith(q.replace("+", ""))) {
                        shown.add(country);
                    }
                }
                refill.run();
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });
        list.setOnItemClickListener((parent, view, position, id) -> {
            HomeCountryStore.set(this, shown.get(position).iso);
            refreshSettingsState();
            dialog.dismiss();
        });
        LiquidGlassHelper.showGlassDialog(dialog);
        if (dialog.getWindow() != null) {
            // Opaque surface (nothing visible through the popup) with a heavier dim behind it.
            android.graphics.drawable.GradientDrawable solid = new android.graphics.drawable.GradientDrawable();
            solid.setColor(getColor(R.color.ios_surface_card));
            solid.setCornerRadius(28f * density);
            dialog.getWindow().setBackgroundDrawable(solid);
            dialog.getWindow().setDimAmount(0.6f);
        }
        list.scheduleLayoutAnimation();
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
        int keypadSoundMode = KeypadSoundStore.getMode(this);
        if (keypadSoundMode == KeypadSoundStore.MODE_BUILTIN) {
            binding.tvCurrentKeypadSound.setText(KeypadSoundStore.getBuiltin(this).label);
        } else {
            binding.tvCurrentKeypadSound.setText(
                    keypadSoundMode == KeypadSoundStore.MODE_CUSTOM ? R.string.keypad_sound_custom_short
                            : keypadSoundMode == KeypadSoundStore.MODE_OFF ? R.string.keypad_sound_off
                            : R.string.keypad_sound_default_short);
        }
        CallThemeCatalog.CallThemeOption callTheme = CallThemeCatalog.getSavedCallTheme(this);
        binding.tvCurrentCallTheme.setText(callTheme.titleRes);
        binding.tvCurrentDefaultSim.setText(SimSelector.getDefaultSimLabel(this));
        binding.tvCurrentHomeCountry.setText(HomeCountryStore.get(this).label());
        binding.tvCurrentAppLanguage.setText(AppLanguageStore.getSelectedLabel(this));
        binding.tvCurrentQuickReplies.setText(getString(
                R.string.quick_replies_count_format,
                QuickRepliesStore.getSelectedCount(this),
                QuickRepliesStore.MAX_SELECTED));
        updateThemeUi(ButtonStyleHelper.isDarkThemeActive(this));
        syncFlashToggleState();
        boolean flipEnabled = ButtonStyleHelper.isFlipToSilenceEnabled(this);
        if (binding.switchFlipToSilence.isChecked() != flipEnabled) {
            isSyncingFlipToggle = true;
            binding.switchFlipToSilence.setChecked(flipEnabled);
            isSyncingFlipToggle = false;
        }
        boolean powerEndCallEnabled = ButtonStyleHelper.isPowerButtonEndsCallEnabled(this);
        if (binding.switchPowerButtonEndsCall.isChecked() != powerEndCallEnabled) {
            isSyncingPowerEndCallToggle = true;
            binding.switchPowerButtonEndsCall.setChecked(powerEndCallEnabled);
            isSyncingPowerEndCallToggle = false;
        }
        boolean afterCallEnabled = ButtonStyleHelper.isAfterCallEnabled(this);
        if (binding.switchAfterCall.isChecked() != afterCallEnabled) {
            isSyncingAfterCallToggle = true;
            binding.switchAfterCall.setChecked(afterCallEnabled);
            isSyncingAfterCallToggle = false;
        }
    }

    private void updateThemeUi(boolean isDarkMode) {
        if (binding == null) {
            return;
        }
        binding.ivSettingsThemeIcon.setImageResource(
                isDarkMode ? R.drawable.ic_theme_moon : R.drawable.ic_theme_sun);
        binding.tvCurrentTheme.setText(isDarkMode ? R.string.theme_dark : R.string.theme_light);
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
        boolean silentOnlyEnabled = ButtonStyleHelper.isFlashInSilentModeOnlyEnabled(this);
        if (binding.switchFlashSilentOnly.isChecked() != silentOnlyEnabled) {
            isSyncingFlashSilentToggle = true;
            binding.switchFlashSilentOnly.setChecked(silentOnlyEnabled);
            isSyncingFlashSilentToggle = false;
        }
    }

    private void setAfterCallSwitchChecked(boolean checked) {
        if (binding == null || binding.switchAfterCall.isChecked() == checked) {
            return;
        }
        isSyncingAfterCallToggle = true;
        binding.switchAfterCall.setChecked(checked);
        isSyncingAfterCallToggle = false;
    }

    private void showAfterCallDisableConfirmDialog() {
        if (afterCallDisableDialog != null && afterCallDisableDialog.isShowing()) {
            return;
        }
        DialogAfterCallDisableConfirmBinding dialogBinding =
                DialogAfterCallDisableConfirmBinding.inflate(getLayoutInflater());
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setView(dialogBinding.getRoot())
                .setCancelable(true)
                .create();
        afterCallDisableDialog = dialog;

        IosAnimHelper.applySpringTouch(dialogBinding.btnAfterCallProceed);
        IosAnimHelper.applySpringTouch(dialogBinding.btnAfterCallKeep);

        dialogBinding.btnAfterCallProceed.setOnClickListener(v -> {
            ButtonStyleHelper.setAfterCallEnabled(this, false);
            setAfterCallSwitchChecked(false);
            dialog.dismiss();
        });
        dialogBinding.btnAfterCallKeep.setOnClickListener(v -> dialog.dismiss());
        dialog.setOnDismissListener(d -> {
            if (afterCallDisableDialog == dialog) {
                afterCallDisableDialog = null;
            }
        });

        LiquidGlassHelper.showGlassDialog(dialog);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(
                    ContextCompat.getDrawable(this, R.drawable.bg_glass_dialog_opaque));
            dialog.getWindow().setDimAmount(0.55f);
        }
    }

    private void promptOverlayPermissionForAfterCall() {
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(R.string.after_call_overlay_prompt_title)
                .setMessage(R.string.after_call_overlay_prompt_message)
                .setNegativeButton(R.string.after_call_overlay_later, null)
                .setPositiveButton(R.string.after_call_overlay_allow, (d, w) -> {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                        Intent intent = new Intent(
                                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                Uri.parse("package:" + getPackageName()));
                        try {
                            startActivity(intent);
                        } catch (Exception ignored) {
                        }
                    }
                })
                .create();
        LiquidGlassHelper.showGlassDialog(dialog);
    }

    public void shareapp(Context context) {
        Bitmap bm = BitmapFactory.decodeResource(this.getResources(), R.drawable.final_logo);
        File f = new File(getExternalCacheDir() + "/image.png");

        try {
            FileOutputStream outStream = new FileOutputStream(f);
            bm.compress(Bitmap.CompressFormat.PNG, 100, outStream);
            outStream.flush();
            outStream.close();
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
        Intent shareIntent = new Intent(Intent.ACTION_SEND);
        shareIntent.setType("image/*");
        shareIntent.putExtra(Intent.EXTRA_TEXT, "https://play.google.com/store/apps/details?id=" + this.getPackageName());
        Uri urishare;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            urishare = FileProvider.getUriForFile(this, this.getPackageName() + ".fileprovider", f);
        } else {
            urishare = Uri.fromFile(f);
        }
        shareIntent.putExtra(Intent.EXTRA_STREAM, urishare);
        shareIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        this.startActivity(Intent.createChooser(shareIntent, "Share Image using"));
    }

    public static void gotoStore(Context context) {
        Uri uri = Uri.parse("market://details?id=" + context.getPackageName());
        Intent myAppLinkToMarket = new Intent(Intent.ACTION_VIEW, uri);
        try {
            myAppLinkToMarket.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(myAppLinkToMarket);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(context, "Please Check Internet Connenction", Toast.LENGTH_LONG).show();
        }
    }

    private void finishScreen() {
        finish();
        IosAnimHelper.applyCloseTransition(this);
    }
}
