package com.example.iphonecontacts.ui.settings;

import android.content.Intent;
import android.content.res.Configuration;
import android.os.Bundle;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.recyclerview.widget.GridLayoutManager;

import com.example.iphonecontacts.R;
import com.example.iphonecontacts.databinding.ActivityWallpaperBinding;
import com.example.iphonecontacts.util.IosAnimHelper;
import com.example.iphonecontacts.util.LiquidGlassHelper;
import com.example.iphonecontacts.util.WallpaperCatalog;

/**
 * Wallpaper selection screen with two independent sections (Incoming Call & Outgoing Call)
 * and a 2-column RecyclerView portrait gallery. Tapping any card opens
 * {@link WallpaperPreviewActivity}.
 */
public class WallpaperActivity extends AppCompatActivity {

    private static final String STATE_IS_INCOMING_SECTION = "state_is_incoming_section";

    private ActivityWallpaperBinding binding;
    private WallpaperAdapter adapter;
    private boolean isIncomingSection = true;
    private boolean wallpaperChangedInSession = false;

    private final ActivityResultLauncher<Intent> previewLauncher =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() == RESULT_OK) {
                    wallpaperChangedInSession = true;
                    setResult(RESULT_OK);
                }
                refreshSelections();
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (savedInstanceState != null) {
            isIncomingSection = savedInstanceState.getBoolean(STATE_IS_INCOMING_SECTION, true);
        }

        WindowCompat.enableEdgeToEdge(getWindow());
        boolean isNight = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        WindowInsetsControllerCompat controller =
                WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
        controller.setAppearanceLightStatusBars(!isNight);
        controller.setAppearanceLightNavigationBars(!isNight);

        binding = ActivityWallpaperBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        setupInsets();
        setupGalleryAndSections();

        IosAnimHelper.applySpringTouch(binding.btnWallpaperBack);
        IosAnimHelper.applySpringTouch(binding.cardSectionIncoming);
        IosAnimHelper.applySpringTouch(binding.cardSectionOutgoing);

        binding.btnWallpaperBack.setOnClickListener(v -> finishScreen());
        binding.cardSectionIncoming.setOnClickListener(v -> switchSection(true));
        binding.cardSectionOutgoing.setOnClickListener(v -> switchSection(false));

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                finishScreen();
            }
        });
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putBoolean(STATE_IS_INCOMING_SECTION, isIncomingSection);
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshSelections();
    }

    private void setupInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.getRoot(), (v, insets) -> {
            Insets sys = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            float density = getResources().getDisplayMetrics().density;
            int topExtra = Math.round(4f * density);
            binding.wallpaperTopContainer.setPadding(
                    sys.left,
                    sys.top + topExtra,
                    sys.right,
                    Math.round(8f * density));

            binding.wallpaperTopContainer.post(() -> {
                if (binding == null) {
                    return;
                }
                int headerH = binding.wallpaperTopContainer.getHeight();
                if (headerH > 0) {
                    binding.wallpaperHeaderBlur.getLayoutParams().height = headerH;
                    binding.wallpaperHeaderBlur.requestLayout();
                    binding.wallpaperHeaderScrim.getLayoutParams().height =
                            headerH + Math.round(18f * density);
                    binding.wallpaperHeaderScrim.requestLayout();
                    int sidePad = Math.round(12f * density);
                    binding.rvWallpapers.setPadding(
                            sys.left + sidePad,
                            headerH + Math.round(6f * density),
                            sys.right + sidePad,
                            sys.bottom + Math.round(28f * density));
                }
            });
            return insets;
        });
    }

    private void setupGalleryAndSections() {
        float density = getResources().getDisplayMetrics().density;
        int thumbW = Math.round(180f * density);
        int thumbH = Math.round(300f * density);

        WallpaperCatalog.WallpaperOption current =
                WallpaperCatalog.getSavedWallpaper(this, isIncomingSection);
        adapter = new WallpaperAdapter(current, thumbW, thumbH, this::openWallpaperPreview);

        binding.rvWallpapers.setLayoutManager(new GridLayoutManager(this, 2));
        binding.rvWallpapers.setHasFixedSize(true);
        binding.rvWallpapers.setAdapter(adapter);
        binding.wallpaperHeaderBlur.attachToRecyclerView(binding.rvWallpapers);
        LiquidGlassHelper.attachScrollGlassScrim(binding.rvWallpapers, binding.wallpaperHeaderScrim);

        refreshSelections();
    }

    private void switchSection(boolean incoming) {
        if (isIncomingSection == incoming) {
            return;
        }
        isIncomingSection = incoming;
        refreshSelections();
    }

    private void refreshSelections() {
        // Retrieve both independent wallpaper selections from SharedPreferences.
        WallpaperCatalog.WallpaperOption incomingSaved =
                WallpaperCatalog.getSavedWallpaper(this, true);
        WallpaperCatalog.WallpaperOption outgoingSaved =
                WallpaperCatalog.getSavedWallpaper(this, false);

        float density = getResources().getDisplayMetrics().density;
        int miniW = Math.round(48f * density);
        int miniH = Math.round(72f * density);

        WallpaperCatalog.loadThumbnail(binding.ivIncomingSectionThumb, incomingSaved, miniW, miniH);
        WallpaperCatalog.loadThumbnail(binding.ivOutgoingSectionThumb, outgoingSaved, miniW, miniH);

        binding.tvIncomingSectionValue.setText(incomingSaved.titleRes);
        binding.tvOutgoingSectionValue.setText(outgoingSaved.titleRes);

        int blue = ContextCompat.getColor(this, R.color.ios_blue);
        int secondary = ContextCompat.getColor(this, R.color.ios_text_secondary);

        binding.cardSectionIncoming.setBackgroundResource(
                isIncomingSection ? R.drawable.bg_glass_style_card_selected : R.drawable.bg_glass_list_row);
        binding.cardSectionOutgoing.setBackgroundResource(
                isIncomingSection ? R.drawable.bg_glass_list_row : R.drawable.bg_glass_style_card_selected);

        binding.tvIncomingSectionValue.setTextColor(isIncomingSection ? blue : secondary);
        binding.tvOutgoingSectionValue.setTextColor(isIncomingSection ? secondary : blue);

        if (adapter != null) {
            adapter.setActiveWallpaper(isIncomingSection ? incomingSaved : outgoingSaved);
        }
    }

    private void openWallpaperPreview(@NonNull WallpaperCatalog.WallpaperOption option) {
        Intent intent = new Intent(this, WallpaperPreviewActivity.class);
        intent.putExtra(WallpaperPreviewActivity.EXTRA_WALLPAPER_ID, option.id);
        intent.putExtra(WallpaperPreviewActivity.EXTRA_IS_INCOMING, isIncomingSection);
        previewLauncher.launch(intent);
        IosAnimHelper.applyOpenTransition(this);
    }

    private void finishScreen() {
        if (wallpaperChangedInSession) {
            setResult(RESULT_OK);
        }
        finish();
        IosAnimHelper.applyCloseTransition(this);
    }
}
