package com.example.iphonecontacts.ui.settings;

import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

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
import com.example.iphonecontacts.util.WallpaperApiService;
import com.example.iphonecontacts.util.WallpaperCatalog;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Wallpaper selection screen with two independent sections (Incoming Call & Outgoing Call),
 * category filter chips, and a 2-column RecyclerView portrait gallery. Tapping any card opens
 * {@link WallpaperPreviewActivity}.
 */
public class WallpaperActivity extends AppCompatActivity {

    private static final String STATE_IS_INCOMING_SECTION = "state_is_incoming_section";
    private static final String STATE_SELECTED_CATEGORY = "state_selected_category";

    private ActivityWallpaperBinding binding;
    private WallpaperAdapter adapter;
    private boolean isIncomingSection = true;
    private boolean wallpaperChangedInSession = false;
    private String selectedCategory = WallpaperCatalog.WallpaperOption.CATEGORY_ALL;

    private final List<WallpaperCatalog.WallpaperOption> allApiWallpapers = new ArrayList<>();
    private final List<String> categories = new ArrayList<>();
    private Insets lastSystemInsets = Insets.NONE;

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
            selectedCategory = savedInstanceState.getString(
                    STATE_SELECTED_CATEGORY, WallpaperCatalog.WallpaperOption.CATEGORY_ALL);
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

        categories.add(WallpaperCatalog.WallpaperOption.CATEGORY_ALL);

        setupInsets();
        setupGalleryAndSections();
        renderCategoryChips();
        loadWallpapersFromApi();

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
        outState.putString(STATE_SELECTED_CATEGORY, selectedCategory);
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshSelections();
    }

    private void setupInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.getRoot(), (v, insets) -> {
            lastSystemInsets = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            float density = getResources().getDisplayMetrics().density;
            int topExtra = Math.round(4f * density);
            binding.wallpaperTopContainer.setPadding(
                    lastSystemInsets.left,
                    lastSystemInsets.top + topExtra,
                    lastSystemInsets.right,
                    Math.round(8f * density));

            scheduleHeaderMetricsSync();
            return insets;
        });
    }

    private void scheduleHeaderMetricsSync() {
        binding.wallpaperTopContainer.post(() -> {
            if (binding == null) {
                return;
            }
            float density = getResources().getDisplayMetrics().density;
            int headerH = binding.wallpaperTopContainer.getHeight();
            if (headerH > 0) {
                binding.wallpaperHeaderBlur.getLayoutParams().height = headerH;
                binding.wallpaperHeaderBlur.requestLayout();
                binding.wallpaperHeaderScrim.getLayoutParams().height =
                        headerH + Math.round(18f * density);
                binding.wallpaperHeaderScrim.requestLayout();
                int sidePad = Math.round(12f * density);
                binding.rvWallpapers.setPadding(
                        lastSystemInsets.left + sidePad,
                        headerH + Math.round(6f * density),
                        lastSystemInsets.right + sidePad,
                        lastSystemInsets.bottom + Math.round(28f * density));
            }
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

    private void loadWallpapersFromApi() {
        binding.progressWallpapers.setVisibility(View.VISIBLE);
        WallpaperApiService.fetchWallpapers(new WallpaperApiService.Callback() {
            @Override
            public void onSuccess(@NonNull WallpaperApiService.ApiResult result) {
                if (binding == null || isFinishing() || isDestroyed()) {
                    return;
                }
                binding.progressWallpapers.setVisibility(View.GONE);
                allApiWallpapers.clear();
                allApiWallpapers.addAll(result.wallpapers);

                categories.clear();
                categories.addAll(result.categories);
                if (!categories.contains(selectedCategory)) {
                    selectedCategory = WallpaperCatalog.WallpaperOption.CATEGORY_ALL;
                }

                renderCategoryChips();
                applyCategoryFilter();
                scheduleHeaderMetricsSync();
            }

            @Override
            public void onError(@NonNull String message) {
                if (binding == null || isFinishing() || isDestroyed()) {
                    return;
                }
                binding.progressWallpapers.setVisibility(View.GONE);
                applyCategoryFilter();
                Toast.makeText(
                        WallpaperActivity.this,
                        "Could not load wallpapers: " + message,
                        Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void renderCategoryChips() {
        binding.layoutWallpaperCategories.removeAllViews();
        float density = getResources().getDisplayMetrics().density;
        int horizPad = Math.round(14f * density);
        int vertPad = Math.round(7f * density);
        int gap = Math.round(8f * density);

        int white = ContextCompat.getColor(this, R.color.white);
        int textPrimary = ContextCompat.getColor(this, R.color.ios_text_primary);

        for (String category : categories) {
            boolean isSelected = category.equals(selectedCategory);
            TextView chip = new TextView(this);
            chip.setText(category);
            chip.setTextSize(13f);
            chip.setPadding(horizPad, vertPad, horizPad, vertPad);
            chip.setBackgroundResource(isSelected
                    ? R.drawable.bg_glass_primary_pill
                    : R.drawable.bg_header_pill);
            chip.setTextColor(isSelected ? white : textPrimary);
            chip.setTypeface(null, isSelected ? Typeface.BOLD : Typeface.NORMAL);
            chip.setClickable(true);
            chip.setFocusable(true);

            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.setMarginEnd(gap);
            chip.setLayoutParams(lp);

            IosAnimHelper.applySpringTouch(chip);
            chip.setOnClickListener(v -> {
                if (!category.equals(selectedCategory)) {
                    selectedCategory = category;
                    renderCategoryChips();
                    applyCategoryFilter();
                    binding.rvWallpapers.scrollToPosition(0);
                }
            });

            binding.layoutWallpaperCategories.addView(chip);
        }
    }

    private void applyCategoryFilter() {
        List<WallpaperCatalog.WallpaperOption> filtered = new ArrayList<>();
        // Always keep Liquid Glass (Default) as the first card.
        filtered.add(WallpaperCatalog.WallpaperOption.DEFAULT);

        if (WallpaperCatalog.WallpaperOption.CATEGORY_ALL.equals(selectedCategory)) {
            Set<String> seenUrls = new HashSet<>();
            for (WallpaperCatalog.WallpaperOption item : allApiWallpapers) {
                if (seenUrls.add(item.id)) {
                    filtered.add(item);
                }
            }
        } else {
            for (WallpaperCatalog.WallpaperOption item : allApiWallpapers) {
                if (selectedCategory.equals(item.category)) {
                    filtered.add(item);
                }
            }
        }
        adapter.setWallpapers(filtered);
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

        binding.tvIncomingSectionValue.setText(incomingSaved.title);
        binding.tvOutgoingSectionValue.setText(outgoingSaved.title);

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
        intent.putExtra(WallpaperPreviewActivity.EXTRA_WALLPAPER_TITLE, option.title);
        intent.putExtra(WallpaperPreviewActivity.EXTRA_WALLPAPER_URL, option.imageUrl);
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
