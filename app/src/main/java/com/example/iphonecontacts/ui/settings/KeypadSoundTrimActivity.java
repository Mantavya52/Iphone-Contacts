package com.example.iphonecontacts.ui.settings;

import android.content.res.Configuration;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.SeekBar;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

import com.example.iphonecontacts.R;
import com.example.iphonecontacts.databinding.ActivityKeypadSoundTrimBinding;
import com.example.iphonecontacts.util.AudioClip;
import com.example.iphonecontacts.util.IosAnimHelper;
import com.example.iphonecontacts.util.KeypadSoundStore;

import java.io.File;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Lets the user cut a custom keypad sound down to a clip of at most one second. The result is
 * saved as a small WAV in the app's private storage and selected as the keypad sound.
 */
public class KeypadSoundTrimActivity extends AppCompatActivity {

    public static final String EXTRA_NAME = "name";

    private static final int MIN_MS = 100;
    private static final int MAX_MS = 1000;
    private static final int STEP_MS = 10;
    private static final String OUT_FILE = "keypad_custom_sound.wav";

    private ActivityKeypadSoundTrimBinding binding;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private volatile boolean destroyed;
    private AudioClip clip;
    private long startMs;
    private long lengthMs = 300;
    private String sourceName;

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

        binding = ActivityKeypadSoundTrimBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        ViewCompat.setOnApplyWindowInsetsListener(binding.getRoot(), (v, insets) -> {
            Insets sys = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            float density = getResources().getDisplayMetrics().density;
            int horizPad = getResources().getDimensionPixelSize(R.dimen.ios_screen_horizontal_padding);
            binding.trimHeaderBar.getLayoutParams().height =
                    sys.top + Math.round(68f * density);
            binding.trimHeaderBar.setPadding(
                    sys.left + horizPad,
                    sys.top,
                    sys.right + horizPad,
                    0);
            binding.trimScroll.setPadding(
                    sys.left + horizPad,
                    Math.round(24f * density),
                    sys.right + horizPad,
                    sys.bottom + Math.round(32f * density));
            return insets;
        });

        IosAnimHelper.applySpringTouch(binding.btnTrimBack);
        binding.btnTrimBack.setOnClickListener(v -> finishScreen());
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                finishScreen();
            }
        });

        Uri uri = getIntent().getData();
        sourceName = getIntent().getStringExtra(EXTRA_NAME);
        binding.tvTrimFile.setText(sourceName == null ? "" : sourceName);
        if (uri == null) {
            finishScreen();
            return;
        }

        binding.seekTrimLength.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                lengthMs = MIN_MS + (long) progress * STEP_MS;
                applySelection();
            }

            @Override
            public void onStartTrackingTouch(SeekBar bar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar bar) {
            }
        });
        binding.waveform.setListener(start -> {
            startMs = start;
            updateValues();
        });
        binding.btnTrimPreview.setOnClickListener(v -> {
            if (clip != null) {
                clip.preview(startMs, lengthMs);
            }
        });
        binding.btnTrimSave.setOnClickListener(v -> save());

        loadAudio(uri);
    }

    private void loadAudio(Uri uri) {
        executor.execute(() -> {
            try {
                AudioClip decoded = AudioClip.decode(this, uri);
                runOnUiThread(() -> {
                    if (destroyed) {
                        return;
                    }
                    clip = decoded;
                    binding.trimProgress.setVisibility(View.GONE);
                    binding.waveform.setAudio(decoded.pcm, decoded.durationMs());
                    binding.btnTrimPreview.setAlpha(1f);
                    binding.btnTrimSave.setAlpha(1f);
                    applySelection();
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    if (destroyed) {
                        return;
                    }
                    Toast.makeText(this, R.string.keypad_trim_failed, Toast.LENGTH_LONG).show();
                    finishScreen();
                });
            }
        });
    }

    /** Keeps the window inside the clip (a file shorter than the chosen length is used whole). */
    private void applySelection() {
        long total = clip == null ? MAX_MS : clip.durationMs();
        long len = Math.min(lengthMs, total);
        startMs = Math.max(0, Math.min(startMs, total - len));
        binding.waveform.setSelection(startMs, len);
        updateValues();
    }

    private void updateValues() {
        long total = clip == null ? MAX_MS : clip.durationMs();
        long len = Math.min(lengthMs, total);
        binding.tvTrimValues.setText(getString(R.string.keypad_trim_values,
                startMs / 1000f, len / 1000f));
    }

    private void save() {
        if (clip == null) {
            return;
        }
        long len = Math.min(lengthMs, clip.durationMs());
        long start = startMs;
        binding.btnTrimSave.setEnabled(false);
        executor.execute(() -> {
            try {
                File out = new File(getFilesDir(), OUT_FILE);
                clip.saveWav(out, start, len);
                runOnUiThread(() -> {
                    if (destroyed) {
                        return;
                    }
                    String label = sourceName == null ? getString(R.string.keypad_sound_custom)
                            : sourceName;
                    KeypadSoundStore.setCustom(this, Uri.fromFile(out),
                            label + " (" + String.format(java.util.Locale.US, "%.2f", len / 1000f) + " s)");
                    setResult(RESULT_OK);
                    finishScreen();
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    if (destroyed) {
                        return;
                    }
                    binding.btnTrimSave.setEnabled(true);
                    Toast.makeText(this, R.string.keypad_trim_save_failed, Toast.LENGTH_LONG).show();
                });
            }
        });
    }

    @Override
    protected void onStop() {
        if (clip != null) {
            clip.stopPreview();
        }
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        destroyed = true;
        if (clip != null) {
            clip.stopPreview();
        }
        executor.shutdown();
        super.onDestroy();
    }

    private void finishScreen() {
        finish();
        IosAnimHelper.applyCloseTransition(this);
    }
}
