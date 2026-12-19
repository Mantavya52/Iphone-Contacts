package com.example.iphonecontacts.ui.settings;

import android.app.AlertDialog;
import android.content.res.Configuration;
import android.os.Bundle;
import android.text.InputType;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

import com.example.iphonecontacts.R;
import com.example.iphonecontacts.databinding.ActivityQuickRepliesSettingsBinding;
import com.example.iphonecontacts.util.IosAnimHelper;
import com.example.iphonecontacts.util.LiquidGlassHelper;
import com.example.iphonecontacts.util.QuickRepliesStore;

import java.util.List;

/**
 * Settings screen to create, edit, delete, and select up to 5 predefined quick-reply SMS
 * messages shown on the incoming call screen.
 */
public class QuickRepliesSettingsActivity extends AppCompatActivity {

    private ActivityQuickRepliesSettingsBinding binding;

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

        binding = ActivityQuickRepliesSettingsBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        setupInsets();

        IosAnimHelper.applySpringTouch(binding.btnQuickRepliesBack);
        IosAnimHelper.applySpringTouch(binding.btnQuickRepliesAdd);
        binding.btnQuickRepliesBack.setOnClickListener(v -> finishScreen());
        binding.btnQuickRepliesAdd.setOnClickListener(v -> showEditorDialog(null));

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                finishScreen();
            }
        });

        renderList();
    }

    private void setupInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.getRoot(), (v, insets) -> {
            Insets sys = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            float density = getResources().getDisplayMetrics().density;
            int horizPad = getResources().getDimensionPixelSize(R.dimen.ios_screen_horizontal_padding);
            int headerHeight = Math.round(68f * density);
            binding.quickRepliesHeaderBar.getLayoutParams().height = sys.top + headerHeight;
            binding.quickRepliesHeaderBar.setPadding(
                    sys.left + horizPad,
                    sys.top,
                    sys.right + horizPad,
                    0);
            binding.quickRepliesScroll.setPadding(
                    sys.left,
                    Math.round(12f * density),
                    sys.right,
                    sys.bottom + Math.round(32f * density));
            return insets;
        });
    }

    private void renderList() {
        List<QuickRepliesStore.QuickReply> items = QuickRepliesStore.getAll(this);
        int selectedCount = 0;
        for (QuickRepliesStore.QuickReply item : items) {
            if (item.selected) {
                selectedCount++;
            }
        }
        binding.tvQuickRepliesCount.setText(getString(
                R.string.quick_replies_count_format,
                selectedCount,
                QuickRepliesStore.MAX_SELECTED));

        binding.quickRepliesCard.removeAllViews();
        if (items.isEmpty()) {
            binding.quickRepliesCard.setVisibility(View.GONE);
            binding.tvQuickRepliesEmpty.setVisibility(View.VISIBLE);
            return;
        }
        binding.quickRepliesCard.setVisibility(View.VISIBLE);
        binding.tvQuickRepliesEmpty.setVisibility(View.GONE);

        LayoutInflater inflater = LayoutInflater.from(this);
        float density = getResources().getDisplayMetrics().density;
        int dividerStart = Math.round(52f * density);
        int dividerColor = ContextCompat.getColor(this, R.color.ios_divider);

        for (int i = 0; i < items.size(); i++) {
            QuickRepliesStore.QuickReply item = items.get(i);
            View row = inflater.inflate(R.layout.item_quick_reply_row, binding.quickRepliesCard, false);
            CheckBox checkBox = row.findViewById(R.id.cb_quick_reply_selected);
            TextView tvText = row.findViewById(R.id.tv_quick_reply_text);
            ImageButton btnDelete = row.findViewById(R.id.btn_quick_reply_delete);

            tvText.setText(item.text);
            checkBox.setChecked(item.selected);
            checkBox.setOnClickListener(v -> {
                boolean desired = checkBox.isChecked();
                if (!QuickRepliesStore.setSelected(this, item.id, desired)) {
                    checkBox.setChecked(false);
                    Toast.makeText(this, R.string.quick_replies_max_reached, Toast.LENGTH_SHORT).show();
                } else {
                    renderList();
                }
            });

            row.setOnClickListener(v -> showEditorDialog(item));
            btnDelete.setOnClickListener(v -> showDeleteConfirmDialog(item));

            binding.quickRepliesCard.addView(row);
            if (i < items.size() - 1) {
                View divider = new View(this);
                divider.setBackgroundColor(dividerColor);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        Math.max(1, Math.round(0.6f * density)));
                lp.setMarginStart(dividerStart);
                binding.quickRepliesCard.addView(divider, lp);
            }
        }
    }

    private void showEditorDialog(@Nullable QuickRepliesStore.QuickReply existing) {
        float density = getResources().getDisplayMetrics().density;
        int pad = Math.round(18f * density);
        LinearLayout container = new LinearLayout(this);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(pad, Math.round(10f * density), pad, 0);

        EditText input = new EditText(this);
        input.setHint(R.string.quick_replies_hint);
        input.setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        input.setMinLines(2);
        input.setMaxLines(4);
        input.setBackgroundResource(R.drawable.bg_glass_search_pill);
        input.setTextColor(getColor(R.color.ios_text_primary));
        input.setHintTextColor(getColor(R.color.ios_text_secondary));
        input.setPadding(
                Math.round(14f * density),
                Math.round(12f * density),
                Math.round(14f * density),
                Math.round(12f * density));
        if (existing != null) {
            input.setText(existing.text);
            input.setSelection(existing.text.length());
        }
        container.addView(input, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(existing == null ? R.string.quick_replies_add : R.string.quick_replies_edit)
                .setView(container)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.quick_replies_save, null)
                .create();
        LiquidGlassHelper.showGlassDialog(dialog);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(
                    ContextCompat.getDrawable(this, R.drawable.bg_glass_dialog_opaque));
        }
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String value = input.getText().toString().trim();
            if (TextUtils.isEmpty(value)) {
                Toast.makeText(this, R.string.in_call_custom_message_empty, Toast.LENGTH_SHORT).show();
                return;
            }
            if (existing == null) {
                QuickRepliesStore.add(this, value);
            } else {
                QuickRepliesStore.update(this, existing.id, value);
            }
            renderList();
            dialog.dismiss();
        });
    }

    private void showDeleteConfirmDialog(QuickRepliesStore.QuickReply item) {
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(R.string.quick_replies_delete_title)
                .setMessage(R.string.quick_replies_delete_message)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.quick_replies_delete_title, (d, which) -> {
                    QuickRepliesStore.delete(this, item.id);
                    renderList();
                })
                .create();
        LiquidGlassHelper.showGlassDialog(dialog);
    }

    private void finishScreen() {
        setResult(RESULT_OK);
        finish();
        IosAnimHelper.applyCloseTransition(this);
    }
}
