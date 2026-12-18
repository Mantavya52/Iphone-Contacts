package com.example.iphonecontacts.ui.settings;

import android.content.Intent;
import android.content.res.Configuration;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

import com.example.iphonecontacts.R;
import com.example.iphonecontacts.databinding.ActivitySpeedDialSettingsBinding;
import com.example.iphonecontacts.ui.create.PickExistingContactActivity;
import com.example.iphonecontacts.util.IosAnimHelper;
import com.example.iphonecontacts.util.SpeedDialPopupController;
import com.example.iphonecontacts.util.SpeedDialStore;

import java.util.HashMap;
import java.util.Map;

/**
 * "Manage speed dial" screen: a keypad where tapping a key assigns, edits or removes its speed dial.
 */
public class SpeedDialSettingsActivity extends AppCompatActivity {

    private static final String[][] ROWS = {
            {"1", "2", "3"},
            {"4", "5", "6"},
            {"7", "8", "9"},
            {"*", "0", "#"}
    };

    private static final Map<String, String> SUB_LABELS = new HashMap<>();

    static {
        SUB_LABELS.put("2", "ABC");
        SUB_LABELS.put("3", "DEF");
        SUB_LABELS.put("4", "GHI");
        SUB_LABELS.put("5", "JKL");
        SUB_LABELS.put("6", "MNO");
        SUB_LABELS.put("7", "PQRS");
        SUB_LABELS.put("8", "TUV");
        SUB_LABELS.put("9", "WXYZ");
        SUB_LABELS.put("0", "+");
    }

    private ActivitySpeedDialSettingsBinding binding;
    private SpeedDialPopupController popupController;
    private final Map<String, View> keyViews = new HashMap<>();
    private String pendingKey;

    private final ActivityResultLauncher<Intent> pickContactLauncher =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() != RESULT_OK || result.getData() == null || pendingKey == null) {
                    return;
                }
                String number = result.getData().getStringExtra(PickExistingContactActivity.EXTRA_RESULT_NUMBER);
                String name = result.getData().getStringExtra(PickExistingContactActivity.EXTRA_RESULT_NAME);
                if (!TextUtils.isEmpty(number)) {
                    SpeedDialStore.set(this, pendingKey, number, name);
                    refreshKeys();
                }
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

        binding = ActivitySpeedDialSettingsBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        if (savedInstanceState != null) {
            pendingKey = savedInstanceState.getString("pending_key");
        }

        ViewCompat.setOnApplyWindowInsetsListener(binding.getRoot(), (v, insets) -> {
            Insets sys = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            float density = getResources().getDisplayMetrics().density;
            int horizPad = getResources().getDimensionPixelSize(R.dimen.ios_screen_horizontal_padding);
            binding.speedDialHeaderBar.getLayoutParams().height =
                    sys.top + Math.round(68f * density);
            binding.speedDialHeaderBar.setPadding(
                    sys.left + horizPad,
                    sys.top,
                    sys.right + horizPad,
                    0);
            binding.speedDialScroll.setPadding(
                    sys.left + horizPad,
                    Math.round(28f * density),
                    sys.right + horizPad,
                    sys.bottom + Math.round(32f * density));
            return insets;
        });

        IosAnimHelper.applySpringTouch(binding.btnSpeedDialBack);
        binding.btnSpeedDialBack.setOnClickListener(v -> finishScreen());
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                finishScreen();
            }
        });

        buildKeyGrid();

        popupController = new SpeedDialPopupController(
                binding.speedDialPopup.getRoot(),
                binding.speedDialPopup.speedDialCard,
                binding.btnSpeedDialBack,
                binding.speedDialContent,
                getOnBackPressedDispatcher(),
                this,
                new SpeedDialPopupController.Listener() {
                    @Override
                    public void onPickContact(String key) {
                        launchPicker(key);
                    }

                    @Override
                    public void onRemove(String key) {
                        SpeedDialStore.clear(SpeedDialSettingsActivity.this, key);
                        refreshKeys();
                    }
                });
        refreshKeys();
    }

    private void buildKeyGrid() {
        LayoutInflater inflater = LayoutInflater.from(this);
        int keySpacing = getResources().getDimensionPixelSize(R.dimen.keypad_key_spacing);
        int rowSpacing = getResources().getDimensionPixelSize(R.dimen.keypad_row_spacing);
        for (int r = 0; r < ROWS.length; r++) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setClipChildren(false);
            row.setClipToPadding(false);
            LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (r < ROWS.length - 1) {
                rowLp.bottomMargin = rowSpacing;
            }
            binding.speedDialGrid.addView(row, rowLp);

            for (int c = 0; c < ROWS[r].length; c++) {
                final String key = ROWS[r][c];
                View keyView = inflater.inflate(R.layout.item_speed_dial_key, row, false);
                ((TextView) keyView.findViewById(R.id.tv_key_digit)).setText(key);
                if (c < ROWS[r].length - 1) {
                    ((ViewGroup.MarginLayoutParams) keyView.getLayoutParams()).setMarginEnd(keySpacing);
                }
                IosAnimHelper.applySpringTouch(keyView);
                keyView.setOnClickListener(v -> onKeyClicked(key, v));
                row.addView(keyView);
                keyViews.put(key, keyView);
            }
        }
    }

    private void refreshKeys() {
        int blue = ContextCompat.getColor(this, R.color.ios_blue);
        int primary = ContextCompat.getColor(this, R.color.ios_text_primary);
        for (Map.Entry<String, View> e : keyViews.entrySet()) {
            String key = e.getKey();
            View keyView = e.getValue();
            TextView sub = keyView.findViewById(R.id.tv_key_sub);
            SpeedDialStore.Entry entry = SpeedDialStore.get(this, key);
            if (entry != null) {
                String label = !TextUtils.isEmpty(entry.name) ? entry.name : entry.number;
                sub.setText(label);
                sub.setTextColor(blue);
                int keySize = getResources().getDimensionPixelSize(R.dimen.keypad_key_size);
                sub.setMaxWidth(Math.min(
                        Math.round(54f * getResources().getDisplayMetrics().density),
                        Math.round(keySize * 0.78f)));
                sub.setLetterSpacing(0f);
            } else {
                String letters = SUB_LABELS.get(key);
                sub.setText(letters == null ? " " : letters);
                sub.setTextColor(primary);
                sub.setLetterSpacing(0.12f);
            }
            keyView.setAlpha(SpeedDialStore.isAssignable(key) ? 1f : 0.45f);
        }
    }

    private void onKeyClicked(String key, View keyView) {
        if (!SpeedDialStore.isAssignable(key)) {
            int msgRes = "0".equals(key)
                    ? R.string.speed_dial_zero_reserved
                    : R.string.speed_dial_key_restricted;
            Toast.makeText(this, msgRes, Toast.LENGTH_SHORT).show();
            return;
        }
        popupController.show(keyView, key);
    }

    private void launchPicker(String key) {
        pendingKey = key;
        Intent intent = new Intent(this, PickExistingContactActivity.class);
        intent.putExtra(PickExistingContactActivity.EXTRA_PICK_FOR_RESULT, true);
        pickContactLauncher.launch(intent);
        IosAnimHelper.applyOpenTransition(this);
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putString("pending_key", pendingKey);
    }

    @Override
    protected void onDestroy() {
        if (popupController != null) {
            popupController.release();
            popupController = null;
        }
        super.onDestroy();
    }

    private void finishScreen() {
        finish();
        IosAnimHelper.applyCloseTransition(this);
    }
}
