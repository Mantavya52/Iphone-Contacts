package com.example.iphonecontacts.ui.settings;

import android.app.AlertDialog;
import android.content.Context;
import android.content.res.Configuration;
import android.os.Bundle;
import android.view.View;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

import com.example.iphonecontacts.R;
import com.example.iphonecontacts.data.repository.CallRecordingRepository;
import com.example.iphonecontacts.databinding.ActivityCallRecordingSettingsBinding;
import com.example.iphonecontacts.util.IosAnimHelper;
import com.example.iphonecontacts.util.LiquidGlassHelper;

/**
 * Google Phone style Call Recording settings screen: start/end announcement toggle,
 * auto-delete retention policy (Never / 7 / 14 / 30 days), storage summary, and Delete All.
 */
public class CallRecordingSettingsActivity extends AppCompatActivity {

    private ActivityCallRecordingSettingsBinding binding;
    private CallRecordingRepository repo;
    private boolean syncingAnnouncementSwitch = false;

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

        binding = ActivityCallRecordingSettingsBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        repo = CallRecordingRepository.getInstance(this);
        setupInsets();
        setupListeners();
        refreshUi();

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                finishScreen();
            }
        });
    }

    private void setupInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.getRoot(), (v, insets) -> {
            Insets sys = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            float density = getResources().getDisplayMetrics().density;
            int horizPad = getResources().getDimensionPixelSize(R.dimen.ios_screen_horizontal_padding);
            int headerHeight = Math.round(68f * density);
            binding.recordingSettingsHeaderBar.getLayoutParams().height = sys.top + headerHeight;
            binding.recordingSettingsHeaderBar.setPadding(
                    sys.left + horizPad,
                    sys.top,
                    sys.right + horizPad,
                    0);
            binding.recordingSettingsScroll.setPadding(
                    sys.left,
                    0,
                    sys.right,
                    sys.bottom);
            return insets;
        });
    }

    private void setupListeners() {
        IosAnimHelper.applySpringTouch(binding.btnRecordingSettingsBack);
        IosAnimHelper.applySpringTouch(binding.btnDeleteAllRecordings);

        binding.btnRecordingSettingsBack.setOnClickListener(v -> finishScreen());
        binding.rowAnnouncementToggle.setOnClickListener(v -> binding.switchAnnouncement.toggle());
        binding.switchAnnouncement.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (!syncingAnnouncementSwitch) {
                repo.setAnnouncementEnabled(isChecked);
            }
        });

        binding.optRetentionNever.setOnClickListener(v -> selectRetentionDays(CallRecordingRepository.RETENTION_NEVER));
        binding.optRetention7.setOnClickListener(v -> selectRetentionDays(CallRecordingRepository.RETENTION_7_DAYS));
        binding.optRetention14.setOnClickListener(v -> selectRetentionDays(CallRecordingRepository.RETENTION_14_DAYS));
        binding.optRetention30.setOnClickListener(v -> selectRetentionDays(CallRecordingRepository.RETENTION_30_DAYS));

        binding.btnDeleteAllRecordings.setOnClickListener(v -> confirmDeleteAll());
    }

    private void selectRetentionDays(int days) {
        repo.setRetentionDays(days);
        refreshUi();
    }

    private void confirmDeleteAll() {
        int count = repo.getAllValidRecordings().size();
        if (count == 0) {
            return;
        }
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(R.string.call_recording_delete_all)
                .setMessage(getString(R.string.call_recording_delete_all_confirm, count))
                .setPositiveButton(R.string.call_history_delete_recording, (d, w) -> {
                    repo.deleteAllRecordings();
                    refreshUi();
                    Toast.makeText(this, R.string.call_recording_deleted_all_toast, Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton(R.string.cancel, null)
                .create();
        LiquidGlassHelper.showGlassDialog(dialog);
    }

    private void refreshUi() {
        syncingAnnouncementSwitch = true;
        binding.switchAnnouncement.setChecked(repo.isAnnouncementEnabled());
        syncingAnnouncementSwitch = false;

        int retention = repo.getRetentionDays();
        binding.ivCheckNever.setVisibility(
                retention == CallRecordingRepository.RETENTION_NEVER ? View.VISIBLE : View.INVISIBLE);
        binding.ivCheck7.setVisibility(
                retention == CallRecordingRepository.RETENTION_7_DAYS ? View.VISIBLE : View.INVISIBLE);
        binding.ivCheck14.setVisibility(
                retention == CallRecordingRepository.RETENTION_14_DAYS ? View.VISIBLE : View.INVISIBLE);
        binding.ivCheck30.setVisibility(
                retention == CallRecordingRepository.RETENTION_30_DAYS ? View.VISIBLE : View.INVISIBLE);

        int count = repo.getAllValidRecordings().size();
        if (count == 0) {
            binding.tvRecordingStorageSummary.setText(R.string.call_recording_none_saved);
            binding.btnDeleteAllRecordings.setEnabled(false);
            binding.btnDeleteAllRecordings.setAlpha(0.45f);
        } else {
            long bytes = repo.getTotalStorageBytes();
            binding.tvRecordingStorageSummary.setText(getString(
                    R.string.call_recording_storage_summary,
                    count,
                    CallRecordingRepository.formatStorageSize(bytes)));
            binding.btnDeleteAllRecordings.setEnabled(true);
            binding.btnDeleteAllRecordings.setAlpha(1.0f);
        }
    }

    @NonNull
    public static String getRetentionLabel(@NonNull Context context, int days) {
        switch (days) {
            case CallRecordingRepository.RETENTION_7_DAYS:
                return context.getString(R.string.call_recording_retention_7);
            case CallRecordingRepository.RETENTION_14_DAYS:
                return context.getString(R.string.call_recording_retention_14);
            case CallRecordingRepository.RETENTION_30_DAYS:
                return context.getString(R.string.call_recording_retention_30);
            case CallRecordingRepository.RETENTION_NEVER:
            default:
                return context.getString(R.string.call_recording_retention_never);
        }
    }

    private void finishScreen() {
        finish();
        IosAnimHelper.applyCloseTransition(this);
    }
}
