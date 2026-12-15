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

import com.example.iphonecontacts.databinding.ActivityAppIconBinding;
import com.example.iphonecontacts.util.AppIconHelper;
import com.example.iphonecontacts.util.AppIconHelper.AppIcon;
import com.example.iphonecontacts.util.IosAnimHelper;
import com.example.iphonecontacts.util.LiquidGlassHelper;

/**
 * App Icon selection screen: a Liquid Glass grid of launcher icon options. Tapping a card opens
 * {@link AppIconPreviewActivity} where the icon can be previewed and applied.
 */
public class AppIconActivity extends AppCompatActivity {

    private ActivityAppIconBinding binding;
    private AppIconAdapter adapter;

    private final ActivityResultLauncher<Intent> previewLauncher =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(),
                    result -> refreshActiveSelection());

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

        binding = ActivityAppIconBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        setupInsets();

        adapter = new AppIconAdapter(AppIconHelper.getCurrent(this), this::openPreview);
        binding.rvAppIcons.setLayoutManager(new GridLayoutManager(this, 2));
        binding.rvAppIcons.setAdapter(adapter);
        binding.appIconHeaderBlur.attachToRecyclerView(binding.rvAppIcons);
        LiquidGlassHelper.attachScrollGlassScrim(binding.rvAppIcons, binding.appIconHeaderScrim);

        IosAnimHelper.applySpringTouch(binding.btnAppIconBack);
        binding.btnAppIconBack.setOnClickListener(v -> finishScreen());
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
            binding.appIconTopContainer.setPadding(
                    sys.left,
                    sys.top + Math.round(4f * density),
                    sys.right,
                    Math.round(10f * density));
            binding.appIconTopContainer.post(() -> {
                if (binding == null) {
                    return;
                }
                int headerH = binding.appIconTopContainer.getHeight();
                if (headerH > 0) {
                    binding.appIconHeaderBlur.getLayoutParams().height = headerH;
                    binding.appIconHeaderBlur.requestLayout();
                    binding.appIconHeaderScrim.getLayoutParams().height =
                            headerH + Math.round(18f * density);
                    binding.appIconHeaderScrim.requestLayout();

                    int sidePad = Math.round(12f * density);
                    int newTopPad = headerH + Math.round(14f * density);
                    int oldTopPad = binding.rvAppIcons.getPaddingTop();
                    boolean atTop = !binding.rvAppIcons.canScrollVertically(-1);
                    binding.rvAppIcons.setPadding(
                            sys.left + sidePad,
                            newTopPad,
                            sys.right + sidePad,
                            sys.bottom + Math.round(28f * density));
                    if (atTop && oldTopPad != newTopPad
                            && binding.rvAppIcons.getLayoutManager() instanceof GridLayoutManager) {
                        ((GridLayoutManager) binding.rvAppIcons.getLayoutManager())
                                .scrollToPositionWithOffset(0, newTopPad);
                    }
                }
            });
            return insets;
        });
    }

    private void openPreview(@NonNull AppIcon icon) {
        Intent intent = new Intent(this, AppIconPreviewActivity.class);
        intent.putExtra(AppIconPreviewActivity.EXTRA_ICON_ID, icon.id);
        previewLauncher.launch(intent);
        IosAnimHelper.applyOpenTransition(this);
    }

    private void refreshActiveSelection() {
        if (adapter != null) {
            adapter.setActiveIcon(AppIconHelper.getCurrent(this));
        }
    }

    private void finishScreen() {
        finish();
        IosAnimHelper.applyCloseTransition(this);
    }
}
