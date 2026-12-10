package com.example.iphonecontacts.ui.settings;

import android.content.Intent;
import android.content.res.Configuration;
import android.os.Bundle;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.recyclerview.widget.GridLayoutManager;

import com.example.iphonecontacts.databinding.ActivityCallThemeBinding;
import com.example.iphonecontacts.util.CallThemeCatalog;
import com.example.iphonecontacts.util.CallThemeCatalog.CallThemeOption;
import com.example.iphonecontacts.util.IosAnimHelper;
import com.example.iphonecontacts.util.LiquidGlassHelper;

/**
 * Call Theme selection screen displaying a 2-column Liquid Glass gallery of Default and all
 * curated Call Themes. Tapping any theme opens {@link CallThemePreviewActivity} where the
 * user can preview both Incoming & Outgoing screens before applying.
 */
public class CallThemeActivity extends AppCompatActivity {

    private ActivityCallThemeBinding binding;
    private CallThemeAdapter adapter;
    private boolean themeAppliedInSession = false;

    private final ActivityResultLauncher<Intent> previewLauncher =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() == RESULT_OK) {
                    themeAppliedInSession = true;
                    setResult(RESULT_OK);
                }
                refreshActiveSelection();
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

        binding = ActivityCallThemeBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        setupInsets();
        setupGallery();

        IosAnimHelper.applySpringTouch(binding.btnCallThemeBack);
        binding.btnCallThemeBack.setOnClickListener(v -> finishScreen());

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
        refreshActiveSelection();
    }

    private void setupInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.getRoot(), (v, insets) -> {
            Insets sys = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            float density = getResources().getDisplayMetrics().density;
            int topExtra = Math.round(4f * density);
            binding.callThemeTopContainer.setPadding(
                    sys.left,
                    sys.top + topExtra,
                    sys.right,
                    Math.round(6f * density));

            binding.callThemeTopContainer.post(() -> {
                if (binding == null) {
                    return;
                }
                int headerH = binding.callThemeTopContainer.getHeight();
                if (headerH > 0) {
                    binding.callThemeHeaderBlur.getLayoutParams().height = headerH;
                    binding.callThemeHeaderBlur.requestLayout();
                    binding.callThemeHeaderScrim.getLayoutParams().height =
                            headerH + Math.round(18f * density);
                    binding.callThemeHeaderScrim.requestLayout();
                    int sidePad = Math.round(12f * density);
                    binding.rvCallThemes.setPadding(
                            sys.left + sidePad,
                            headerH + Math.round(6f * density),
                            sys.right + sidePad,
                            sys.bottom + Math.round(28f * density));
                }
            });
            return insets;
        });
    }

    private void setupGallery() {
        CallThemeOption current = CallThemeCatalog.getSavedCallTheme(this);
        adapter = new CallThemeAdapter(current, this::openThemePreview);

        binding.rvCallThemes.setLayoutManager(new GridLayoutManager(this, 2));
        binding.rvCallThemes.setAdapter(adapter);
        binding.callThemeHeaderBlur.attachToRecyclerView(binding.rvCallThemes);
        LiquidGlassHelper.attachScrollGlassScrim(binding.rvCallThemes, binding.callThemeHeaderScrim);
    }

    private void openThemePreview(@NonNull CallThemeOption theme) {
        Intent intent = new Intent(this, CallThemePreviewActivity.class);
        intent.putExtra(CallThemePreviewActivity.EXTRA_CALL_THEME_ID, theme.id);
        previewLauncher.launch(intent);
        IosAnimHelper.applyOpenTransition(this);
    }

    private void refreshActiveSelection() {
        if (adapter != null) {
            adapter.setActiveTheme(CallThemeCatalog.getSavedCallTheme(this));
        }
    }

    private void finishScreen() {
        if (themeAppliedInSession) {
            setResult(RESULT_OK);
        }
        finish();
        IosAnimHelper.applyCloseTransition(this);
    }
}
