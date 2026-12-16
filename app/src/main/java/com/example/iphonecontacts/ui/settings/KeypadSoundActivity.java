package com.example.iphonecontacts.ui.settings;

import android.content.Intent;
import android.content.res.Configuration;
import android.database.Cursor;
import android.media.ToneGenerator;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.graphics.Typeface;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

import com.example.iphonecontacts.R;
import com.example.iphonecontacts.databinding.ActivityKeypadSoundBinding;
import com.example.iphonecontacts.util.IosAnimHelper;
import com.example.iphonecontacts.util.KeypadSoundCatalog;
import com.example.iphonecontacts.util.KeypadSoundPlayer;
import com.example.iphonecontacts.util.KeypadSoundStore;

/**
 * "Keypad Sound" settings: choose the dialer keypad touch sound. Default is the phone's own
 * keypad tone; the user may pick a custom audio file or turn the sound off.
 */
public class KeypadSoundActivity extends AppCompatActivity {

    private ActivityKeypadSoundBinding binding;
    private KeypadSoundPlayer previewPlayer;
    private final java.util.Map<String, TextView> builtinChecks = new java.util.HashMap<>();

    private final ActivityResultLauncher<Intent> trimLauncher =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() == RESULT_OK) {
                    applyChoice();
                }
            });

    private final ActivityResultLauncher<String[]> pickAudioLauncher =
            registerForActivityResult(new ActivityResultContracts.OpenDocument(), this::onAudioPicked);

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

        binding = ActivityKeypadSoundBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        ViewCompat.setOnApplyWindowInsetsListener(binding.getRoot(), (v, insets) -> {
            Insets sys = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            float density = getResources().getDisplayMetrics().density;
            int horizPad = getResources().getDimensionPixelSize(R.dimen.ios_screen_horizontal_padding);
            binding.keypadSoundHeaderBar.getLayoutParams().height =
                    sys.top + Math.round(68f * density);
            binding.keypadSoundHeaderBar.setPadding(
                    sys.left + horizPad,
                    sys.top,
                    sys.right + horizPad,
                    0);
            binding.keypadSoundScroll.setPadding(
                    sys.left + horizPad,
                    Math.round(24f * density),
                    sys.right + horizPad,
                    sys.bottom + Math.round(32f * density));
            return insets;
        });

        IosAnimHelper.applySpringTouch(binding.btnKeypadSoundBack);
        binding.btnKeypadSoundBack.setOnClickListener(v -> finishScreen());
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                finishScreen();
            }
        });

        previewPlayer = new KeypadSoundPlayer(this);

        binding.rowSoundDefault.setOnClickListener(v -> {
            KeypadSoundStore.setDefault(this);
            applyChoice();
        });
        binding.rowSoundCustom.setOnClickListener(v ->
                pickAudioLauncher.launch(new String[]{"audio/*"}));
        binding.rowSoundOff.setOnClickListener(v -> {
            KeypadSoundStore.setOff(this);
            applyChoice();
        });

        buildBuiltinRows();
        refreshUi();
    }

    private void buildBuiltinRows() {
        float d = getResources().getDisplayMetrics().density;
        KeypadSoundCatalog.Sound[] sounds = KeypadSoundCatalog.all();
        for (int i = 0; i < sounds.length; i++) {
            KeypadSoundCatalog.Sound sound = sounds[i];
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(Math.round(18 * d), 0, Math.round(18 * d), 0);
            row.setClickable(true);
            row.setFocusable(true);
            TypedValue tv = new TypedValue();
            getTheme().resolveAttribute(android.R.attr.selectableItemBackground, tv, true);
            row.setBackgroundResource(tv.resourceId);

            TextView label = new TextView(this);
            label.setText(sound.label);
            label.setTextSize(16f);
            label.setTextColor(getColor(R.color.ios_text_primary));
            row.addView(label, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            TextView check = new TextView(this);
            check.setText("✓");
            check.setTextSize(20f);
            check.setTypeface(check.getTypeface(), Typeface.BOLD);
            check.setTextColor(getColor(R.color.ios_blue));
            row.addView(check, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            builtinChecks.put(sound.id, check);

            row.setOnClickListener(v -> {
                KeypadSoundStore.setBuiltin(this, sound.id);
                applyChoice();
            });
            binding.builtinSoundList.addView(row, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, Math.round(54 * d)));

            if (i < sounds.length - 1) {
                View divider = new View(this);
                divider.setBackgroundColor(getColor(R.color.ios_divider));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, Math.round(0.6f * d)));
                lp.setMarginStart(Math.round(18 * d));
                binding.builtinSoundList.addView(divider, lp);
            }
        }
    }

    private void onAudioPicked(Uri uri) {
        if (uri == null) {
            return;
        }
        // The user trims the file to a clip of up to 1 s; the trimmed copy is what gets saved.
        Intent intent = new Intent(this, KeypadSoundTrimActivity.class);
        intent.setData(uri);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        intent.putExtra(KeypadSoundTrimActivity.EXTRA_NAME, queryDisplayName(uri));
        trimLauncher.launch(intent);
        IosAnimHelper.applyOpenTransition(this);
    }

    /** Saves are already done; reload the preview player, play one sample, update checkmarks. */
    private void applyChoice() {
        previewPlayer.reload();
        refreshUi();
        // Give an async SoundPool load a moment, then preview with the "5" tone as the default.
        binding.getRoot().postDelayed(() -> {
            if (previewPlayer != null) {
                previewPlayer.play(ToneGenerator.TONE_DTMF_5);
            }
        }, 250);
    }

    private void refreshUi() {
        int mode = KeypadSoundStore.getMode(this);
        binding.checkSoundDefault.setVisibility(
                mode == KeypadSoundStore.MODE_DEFAULT ? View.VISIBLE : View.INVISIBLE);
        binding.checkSoundCustom.setVisibility(
                mode == KeypadSoundStore.MODE_CUSTOM ? View.VISIBLE : View.INVISIBLE);
        binding.checkSoundOff.setVisibility(
                mode == KeypadSoundStore.MODE_OFF ? View.VISIBLE : View.INVISIBLE);

        KeypadSoundCatalog.Sound builtin = KeypadSoundStore.getBuiltin(this);
        for (java.util.Map.Entry<String, TextView> e : builtinChecks.entrySet()) {
            boolean on = mode == KeypadSoundStore.MODE_BUILTIN
                    && builtin != null && builtin.id.equals(e.getKey());
            e.getValue().setVisibility(on ? View.VISIBLE : View.INVISIBLE);
        }

        String name = KeypadSoundStore.getCustomName(this);
        binding.tvCustomSoundName.setText(name != null && !name.isEmpty()
                ? name : getString(R.string.keypad_sound_custom_hint));
    }

    private String queryDisplayName(Uri uri) {
        try (Cursor c = getContentResolver().query(
                uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                return c.getString(0);
            }
        } catch (Exception ignored) {
        }
        return uri.getLastPathSegment();
    }

    @Override
    protected void onDestroy() {
        if (previewPlayer != null) {
            previewPlayer.release();
            previewPlayer = null;
        }
        super.onDestroy();
    }

    private void finishScreen() {
        finish();
        IosAnimHelper.applyCloseTransition(this);
    }
}
