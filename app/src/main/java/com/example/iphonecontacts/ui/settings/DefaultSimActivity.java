package com.example.iphonecontacts.ui.settings;

import android.app.AlertDialog;
import android.content.res.Configuration;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

import com.example.iphonecontacts.R;
import com.example.iphonecontacts.databinding.ActivityDefaultSimBinding;
import com.example.iphonecontacts.databinding.ItemDefaultSimRowBinding;
import com.example.iphonecontacts.util.IosAnimHelper;
import com.example.iphonecontacts.util.LiquidGlassHelper;
import com.example.iphonecontacts.util.PermissionHelper;
import com.example.iphonecontacts.util.SimSelector;

import java.util.List;

/**
 * Default SIM settings screen allowing users to view active SIMs, set a default SIM,
 * or clear the default ("Ask Every Time") using the same confirmation flow as contact numbers.
 */
public class DefaultSimActivity extends AppCompatActivity {

    private ActivityDefaultSimBinding binding;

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

        binding = ActivityDefaultSimBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        setupInsets();

        IosAnimHelper.applySpringTouch(binding.btnDefaultSimBack);
        binding.btnDefaultSimBack.setOnClickListener(v -> finishScreen());

        binding.cardClearStaleDefault.setOnClickListener(v -> {
            SimSelector.clearDefaultSim(this);
            setResult(RESULT_OK);
            Toast.makeText(this, R.string.default_sim_cleared, Toast.LENGTH_SHORT).show();
            renderSimCards();
        });

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                finishScreen();
            }
        });

        renderSimCards();
    }

    @Override
    protected void onResume() {
        super.onResume();
        renderSimCards();
    }

    private void setupInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.getRoot(), (v, insets) -> {
            Insets sys = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            float density = getResources().getDisplayMetrics().density;
            int horizPad = getResources().getDimensionPixelSize(R.dimen.ios_screen_horizontal_padding);
            int headerHeight = Math.round(68f * density);
            binding.defaultSimHeaderBar.getLayoutParams().height = sys.top + headerHeight;
            binding.defaultSimHeaderBar.setPadding(
                    sys.left + horizPad,
                    sys.top,
                    sys.right + horizPad,
                    0);
            binding.defaultSimScroll.setPadding(
                    sys.left,
                    sys.top + headerHeight,
                    sys.right,
                    sys.bottom + Math.round(28f * density));
            return insets;
        });
    }

    private void renderSimCards() {
        binding.simCardsContainer.removeAllViews();
        List<SimSelector.SimOption> options = SimSelector.getSimOptions(this);
        float d = getResources().getDisplayMetrics().density;

        if (options.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText(PermissionHelper.hasReadPhoneState(this)
                    ? R.string.default_sim_empty
                    : R.string.default_sim_permission_needed);
            empty.setTextColor(ContextCompat.getColor(this, R.color.ios_text_secondary));
            empty.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
            empty.setGravity(Gravity.CENTER);
            int pad = Math.round(20f * d);
            empty.setPadding(pad, pad, pad, pad);
            binding.simCardsContainer.addView(empty);
            binding.tvDefaultSimHint.setVisibility(View.GONE);
            binding.tvDefaultSimNote.setVisibility(View.GONE);
            binding.cardClearStaleDefault.setVisibility(
                    SimSelector.hasDefaultSim(this) ? View.VISIBLE : View.GONE);
            return;
        }

        LayoutInflater inflater = LayoutInflater.from(this);
        int badgeFillColor = ContextCompat.getColor(this, R.color.ios_blue);
        int dividerColor = ContextCompat.getColor(this, R.color.ios_divider);

        for (int i = 0; i < options.size(); i++) {
            if (i > 0) {
                View divider = new View(this);
                divider.setBackgroundColor(dividerColor);
                LinearLayout.LayoutParams divLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        Math.max(1, Math.round(0.6f * d)));
                divLp.setMarginStart(Math.round(60f * d));
                binding.simCardsContainer.addView(divider, divLp);
            }

            SimSelector.SimOption option = options.get(i);
            ItemDefaultSimRowBinding row = ItemDefaultSimRowBinding.inflate(
                    inflater, binding.simCardsContainer, false);

            row.tvSimBadge.setText(String.valueOf(option.slotIndex + 1));
            GradientDrawable simBadgeBg = new GradientDrawable();
            simBadgeBg.setCornerRadius(6f * d);
            simBadgeBg.setColor(SimSelector.SIM_BADGE_COLORS[i % SimSelector.SIM_BADGE_COLORS.length]);
            row.tvSimBadge.setBackground(simBadgeBg);

            row.tvSimName.setText(option.name);

            String slotLabel = getString(R.string.default_sim_slot_label, option.slotIndex + 1);
            String subtitle = TextUtils.isEmpty(option.number)
                    ? slotLabel
                    : slotLabel + " • " + option.number;
            row.tvSimSubtitle.setText(subtitle);

            boolean isDefault = SimSelector.isDefaultSim(this, option);
            row.ivDefaultStar.setVisibility(isDefault ? View.VISIBLE : View.GONE);
            if (isDefault) {
                GradientDrawable defaultPillBg = new GradientDrawable();
                defaultPillBg.setCornerRadius(7f * d);
                defaultPillBg.setColor(badgeFillColor);
                row.tvDefaultBadge.setBackground(defaultPillBg);
                row.tvDefaultBadge.setVisibility(View.VISIBLE);
            } else {
                row.tvDefaultBadge.setVisibility(View.GONE);
            }

            row.getRoot().setOnClickListener(v -> showSimDefaultOptionsDialog(option));
            row.getRoot().setOnLongClickListener(v -> {
                showSimDefaultOptionsDialog(option);
                return true;
            });

            binding.simCardsContainer.addView(row.getRoot());
        }

        binding.tvDefaultSimHint.setVisibility(View.VISIBLE);
        if (options.size() == 1) {
            binding.tvDefaultSimNote.setText(R.string.default_sim_single_note);
            binding.tvDefaultSimNote.setVisibility(View.VISIBLE);
        } else {
            binding.tvDefaultSimNote.setVisibility(View.GONE);
        }

        boolean hasStaleDefault = SimSelector.hasDefaultSim(this)
                && SimSelector.getDefaultSim(this, options) == null;
        binding.cardClearStaleDefault.setVisibility(hasStaleDefault ? View.VISIBLE : View.GONE);
    }

    private void showSimDefaultOptionsDialog(@NonNull SimSelector.SimOption option) {
        String title = !TextUtils.isEmpty(option.name)
                ? option.name
                : getString(R.string.default_sim_slot_label, option.slotIndex + 1);
        boolean currentlyDefault = SimSelector.isDefaultSim(this, option);

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage(currentlyDefault
                        ? R.string.default_sim_current_message
                        : R.string.default_sim_confirm_message)
                .setPositiveButton(currentlyDefault ? R.string.clear_default : R.string.set_as_default, (d, w) -> {
                    if (currentlyDefault) {
                        SimSelector.clearDefaultSim(this);
                        Toast.makeText(this, R.string.default_sim_cleared, Toast.LENGTH_SHORT).show();
                    } else {
                        SimSelector.setDefaultSim(this, option);
                        Toast.makeText(this, R.string.default_sim_updated, Toast.LENGTH_SHORT).show();
                    }
                    setResult(RESULT_OK);
                    renderSimCards();
                })
                .setNegativeButton(R.string.cancel, null)
                .create();
        LiquidGlassHelper.showGlassDialog(dialog);
    }

    private void finishScreen() {
        finish();
        IosAnimHelper.applyCloseTransition(this);
    }
}
