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

import com.example.iphonecontacts.databinding.ActivityButtonStyleBinding;
import com.example.iphonecontacts.util.ButtonStyleHelper;
import com.example.iphonecontacts.util.IosAnimHelper;
import com.example.iphonecontacts.util.LiquidGlassHelper;

/**
 * Button Style selection screen displaying selectable Liquid Glass preview cards
 * for the default style and every reference button style. Tapping a card opens
 * {@link ButtonStylePreviewActivity}.
 */
public class ButtonStyleActivity extends AppCompatActivity {

    private ActivityButtonStyleBinding binding;
    private ButtonStyleAdapter adapter;
    private boolean styleAppliedInSession = false;

    private final ActivityResultLauncher<Intent> previewLauncher =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() == RESULT_OK) {
                    styleAppliedInSession = true;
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

        binding = ActivityButtonStyleBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        setupInsets();
        setupHeaderAndList();

        IosAnimHelper.applySpringTouch(binding.btnButtonStyleBack);
        binding.btnButtonStyleBack.setOnClickListener(v -> finishScreen());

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
            binding.buttonStyleTopContainer.setPadding(
                    sys.left,
                    sys.top + topExtra,
                    sys.right,
                    Math.round(10f * density));

            binding.buttonStyleTopContainer.post(() -> {
                if (binding == null) {
                    return;
                }
                int headerH = binding.buttonStyleTopContainer.getHeight();
                if (headerH > 0) {
                    binding.buttonStyleHeaderBlur.getLayoutParams().height = headerH;
                    binding.buttonStyleHeaderBlur.requestLayout();
                    binding.buttonStyleHeaderScrim.getLayoutParams().height =
                            headerH + Math.round(18f * density);
                    binding.buttonStyleHeaderScrim.requestLayout();

                    int sidePad = Math.round(12f * density);
                    int newTopPad = headerH + Math.round(14f * density);
                    int oldTopPad = binding.rvButtonStyles.getPaddingTop();
                    boolean atTop = !binding.rvButtonStyles.canScrollVertically(-1);
                    binding.rvButtonStyles.setPadding(
                            sys.left + sidePad,
                            newTopPad,
                            sys.right + sidePad,
                            sys.bottom + Math.round(28f * density));
                    if (atTop && oldTopPad != newTopPad
                            && binding.rvButtonStyles.getLayoutManager() instanceof GridLayoutManager) {
                        ((GridLayoutManager) binding.rvButtonStyles.getLayoutManager())
                                .scrollToPositionWithOffset(0, newTopPad);
                    }
                }
            });
            return insets;
        });
    }

    private void setupHeaderAndList() {
        ButtonStyleHelper.ButtonStyle current = ButtonStyleHelper.getSavedStyle(this);
        adapter = new ButtonStyleAdapter(current, this::openStylePreview);

        binding.rvButtonStyles.setLayoutManager(new GridLayoutManager(this, 2));
        binding.rvButtonStyles.setAdapter(adapter);
        binding.buttonStyleHeaderBlur.attachToRecyclerView(binding.rvButtonStyles);
        LiquidGlassHelper.attachScrollGlassScrim(binding.rvButtonStyles, binding.buttonStyleHeaderScrim);
    }

    private void openStylePreview(@NonNull ButtonStyleHelper.ButtonStyle style) {
        Intent intent = new Intent(this, ButtonStylePreviewActivity.class);
        intent.putExtra(ButtonStylePreviewActivity.EXTRA_STYLE_ID, style.id);
        previewLauncher.launch(intent);
        IosAnimHelper.applyOpenTransition(this);
    }

    private void refreshActiveSelection() {
        if (adapter != null) {
            adapter.setActiveStyle(ButtonStyleHelper.getSavedStyle(this));
        }
    }

    private void finishScreen() {
        if (styleAppliedInSession) {
            setResult(RESULT_OK);
        }
        finish();
        IosAnimHelper.applyCloseTransition(this);
    }
}
