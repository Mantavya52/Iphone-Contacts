package com.example.iphonecontacts.ui.onboarding;

import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.content.Intent;
import android.content.res.Configuration;
import android.os.Bundle;
import android.view.View;
import android.view.animation.AccelerateDecelerateInterpolator;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.IntentCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.iphonecontacts.R;
import com.example.iphonecontacts.databinding.ActivityLanguageSelectionBinding;
import com.example.iphonecontacts.ui.main.MainActivity;
import com.example.iphonecontacts.util.AppLanguageStore;
import com.example.iphonecontacts.util.ButtonStyleHelper;
import com.example.iphonecontacts.util.IosAnimHelper;

/**
 * First-launch onboarding screen asking the user to pick the app language before entering
 * the main call screen. Guides the user with a tapping hand on the first row, then reveals
 * the Next button and a "Tap to continue" tooltip once any language is selected.
 */
public class LanguageSelectionActivity extends AppCompatActivity {

    public static final String EXTRA_FORWARD_INTENT = "extra_forward_intent";

    private static final String STATE_SELECTED_POSITION = "state_selected_position";
    private static final String STATE_HAND_GUIDE_DISMISSED = "state_hand_guide_dismissed";

    private ActivityLanguageSelectionBinding binding;
    private LanguageSelectionAdapter adapter;

    private int selectedPosition = RecyclerView.NO_POSITION;
    private boolean handGuideDismissed = false;
    private boolean isProceeding = false;
    @Nullable
    private ObjectAnimator tooltipFloatAnimator;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        ButtonStyleHelper.applySavedTheme(this);
        super.onCreate(savedInstanceState);
        if (AppLanguageStore.isOnboardingCompleted(this)) {
            finish();
            return;
        }

        WindowCompat.enableEdgeToEdge(getWindow());
        boolean isNight = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        WindowInsetsControllerCompat controller =
                WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
        controller.setAppearanceLightStatusBars(!isNight);
        controller.setAppearanceLightNavigationBars(!isNight);

        binding = ActivityLanguageSelectionBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        if (savedInstanceState != null) {
            selectedPosition = savedInstanceState.getInt(
                    STATE_SELECTED_POSITION, RecyclerView.NO_POSITION);
            handGuideDismissed = savedInstanceState.getBoolean(STATE_HAND_GUIDE_DISMISSED, false);
        }

        setupInsets();
        setupRecyclerView();
        setupNextAction();

        if (selectedPosition != RecyclerView.NO_POSITION) {
            adapter.setSelectionState(selectedPosition, !handGuideDismissed);
            showContinueControls(false);
        }
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt(STATE_SELECTED_POSITION, selectedPosition);
        outState.putBoolean(STATE_HAND_GUIDE_DISMISSED, handGuideDismissed);
    }

    @Override
    protected void onDestroy() {
        stopTooltipFloatAnimation();
        if (adapter != null) {
            adapter.releaseAnimations();
        }
        super.onDestroy();
    }

    private void setupInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.getRoot(), (v, insets) -> {
            Insets sys = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            float density = getResources().getDisplayMetrics().density;
            int horizPad = getResources().getDimensionPixelSize(R.dimen.ios_screen_horizontal_padding);
            int headerHeight = Math.round(68f * density);

            binding.languageHeaderBar.getLayoutParams().height = sys.top + headerHeight;
            binding.languageHeaderBar.setPadding(
                    sys.left + horizPad,
                    sys.top,
                    sys.right + horizPad,
                    0);
            binding.rvLanguages.setPadding(
                    sys.left + horizPad,
                    sys.top + headerHeight + Math.round(8f * density),
                    sys.right + horizPad,
                    sys.bottom + Math.round(28f * density));
            return insets;
        });
    }

    private void setupRecyclerView() {
        adapter = new LanguageSelectionAdapter(
                AppLanguageStore.LANGUAGES,
                this::onLanguageRowTapped);
        binding.rvLanguages.setLayoutManager(new LinearLayoutManager(this));
        binding.rvLanguages.setItemAnimator(null);
        binding.rvLanguages.setAdapter(adapter);
    }

    private void setupNextAction() {
        IosAnimHelper.applySpringTouch(binding.btnNext);
        binding.btnNext.setOnClickListener(v -> proceedToMainScreen());
    }

    private void onLanguageRowTapped(int position) {
        selectedPosition = position;
        handGuideDismissed = true;
        adapter.setSelectionState(selectedPosition, false);
        showContinueControls(true);
    }

    private void showContinueControls(boolean animate) {
        if (animate) {
            IosAnimHelper.animateBubbleShow(binding.btnNext);
            IosAnimHelper.animateBubbleShow(binding.tooltipTapToContinue);
        } else {
            binding.btnNext.setVisibility(View.VISIBLE);
            binding.tooltipTapToContinue.setVisibility(View.VISIBLE);
        }
        startTooltipFloatAnimation();
    }

    private void startTooltipFloatAnimation() {
        if (tooltipFloatAnimator != null) {
            return;
        }
        float offset = 3.5f * getResources().getDisplayMetrics().density;
        tooltipFloatAnimator = ObjectAnimator.ofFloat(
                binding.tooltipTapToContinue, View.TRANSLATION_Y, 0f, -offset);
        tooltipFloatAnimator.setDuration(780L);
        tooltipFloatAnimator.setRepeatMode(ValueAnimator.REVERSE);
        tooltipFloatAnimator.setRepeatCount(ValueAnimator.INFINITE);
        tooltipFloatAnimator.setInterpolator(new AccelerateDecelerateInterpolator());
        tooltipFloatAnimator.start();
    }

    private void stopTooltipFloatAnimation() {
        if (tooltipFloatAnimator != null) {
            tooltipFloatAnimator.cancel();
            tooltipFloatAnimator = null;
        }
    }

    private void proceedToMainScreen() {
        if (isProceeding || selectedPosition < 0 || selectedPosition >= AppLanguageStore.LANGUAGES.length) {
            return;
        }
        isProceeding = true;
        stopTooltipFloatAnimation();
        if (adapter != null) {
            adapter.releaseAnimations();
        }

        AppLanguageStore.markOnboardingCompleted(this);
        AppLanguageStore.apply(selectedPosition);

        Intent mainIntent = new Intent(this, MainActivity.class);
        Intent sourceIntent = getIntent();
        Intent forwarded = sourceIntent != null
                ? IntentCompat.getParcelableExtra(sourceIntent, EXTRA_FORWARD_INTENT, Intent.class)
                : null;
        if (forwarded != null) {
            mainIntent.setAction(forwarded.getAction());
            mainIntent.setData(forwarded.getData());
        }
        mainIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(mainIntent);
        finish();
        IosAnimHelper.applyOpenTransition(this);
    }
}
