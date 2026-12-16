package com.example.iphonecontacts.ui.settings;

import android.Manifest;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.res.Configuration;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;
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
import androidx.recyclerview.widget.LinearLayoutManager;

import com.example.iphonecontacts.R;
import com.example.iphonecontacts.data.model.Contact;
import com.example.iphonecontacts.data.repository.ContactsRepository;
import com.example.iphonecontacts.databinding.ActivityDuplicateContactsBinding;
import com.example.iphonecontacts.ui.detail.ContactDetailActivity;
import com.example.iphonecontacts.util.DuplicateContactsHelper;
import com.example.iphonecontacts.util.IosAnimHelper;
import com.example.iphonecontacts.util.LiquidGlassHelper;
import com.example.iphonecontacts.util.PermissionHelper;

import java.util.ArrayList;
import java.util.List;

/**
 * Settings sub-screen for detecting duplicate contacts (by matching name or phone number)
 * and merging them individually or all at once.
 */
public class DuplicateContactsActivity extends AppCompatActivity {

    private ActivityDuplicateContactsBinding binding;
    private ContactsRepository contactsRepository;
    private DuplicateContactsAdapter adapter;

    private final List<DuplicateContactsHelper.DuplicateGroup> currentGroups = new ArrayList<>();
    private boolean isBusy = false;
    private DuplicateContactsHelper.DuplicateGroup pendingMergeGroup = null;
    private boolean pendingMergeAll = false;

    private int sysLeft = 0;
    private int sysTop = 0;
    private int sysRight = 0;
    private int sysBottom = 0;

    private final ActivityResultLauncher<String[]> readWritePermissionsLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestMultiplePermissions(), result -> {
                if (PermissionHelper.hasReadContacts(this)) {
                    checkForDuplicates();
                } else {
                    showPermissionRequiredState();
                }
            });

    private final ActivityResultLauncher<String> writePermissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
                if (granted) {
                    if (pendingMergeAll) {
                        pendingMergeAll = false;
                        executeMergeAll();
                    } else if (pendingMergeGroup != null) {
                        DuplicateContactsHelper.DuplicateGroup group = pendingMergeGroup;
                        pendingMergeGroup = null;
                        executeMergeGroup(group);
                    }
                } else {
                    pendingMergeAll = false;
                    pendingMergeGroup = null;
                    Toast.makeText(this, R.string.toast_write_contacts, Toast.LENGTH_SHORT).show();
                }
            });

    private final ActivityResultLauncher<Intent> detailLauncher =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() == RESULT_OK) {
                    setResult(RESULT_OK);
                }
                checkForDuplicates();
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

        binding = ActivityDuplicateContactsBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        contactsRepository = new ContactsRepository(this);
        setupInsets();
        setupViews();
        checkForDuplicates();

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
            sysLeft = sys.left;
            sysTop = sys.top;
            sysRight = sys.right;
            sysBottom = sys.bottom;
            applyEdgePadding();
            return insets;
        });
    }

    private void applyEdgePadding() {
        float density = getResources().getDisplayMetrics().density;
        int horizPad = getResources().getDimensionPixelSize(R.dimen.ios_screen_horizontal_padding);
        int headerHeight = Math.round(68f * density);

        binding.duplicateHeaderBar.getLayoutParams().height = sysTop + headerHeight;
        binding.duplicateHeaderBar.setPadding(
                sysLeft + horizPad,
                sysTop,
                sysRight + horizPad,
                0);

        binding.duplicateBottomBar.setPadding(
                sysLeft + horizPad,
                Math.round(12f * density),
                sysRight + horizPad,
                sysBottom + Math.round(18f * density));

        int barHeight = binding.duplicateBottomBar.getVisibility() == View.VISIBLE
                ? binding.duplicateBottomBar.getHeight()
                : 0;
        int listBottomPad = Math.max(sysBottom + Math.round(112f * density), barHeight + Math.round(16f * density));
        binding.rvDuplicateGroups.setPadding(
                sysLeft + horizPad,
                sysTop + headerHeight + Math.round(8f * density),
                sysRight + horizPad,
                listBottomPad);

        binding.duplicateStateContainer.setPadding(
                sysLeft + Math.round(28f * density),
                sysTop + headerHeight,
                sysRight + Math.round(28f * density),
                sysBottom);
    }

    private void setupViews() {
        binding.duplicateBottomBar.addOnLayoutChangeListener((v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
            int barHeight = bottom - top;
            int oldHeight = oldBottom - oldTop;
            if (barHeight > 0 && barHeight != oldHeight && binding.duplicateBottomBar.getVisibility() == View.VISIBLE) {
                float density = getResources().getDisplayMetrics().density;
                int desiredBottom = Math.max(sysBottom + Math.round(112f * density), barHeight + Math.round(16f * density));
                if (binding.rvDuplicateGroups.getPaddingBottom() != desiredBottom) {
                    binding.rvDuplicateGroups.setPadding(
                            binding.rvDuplicateGroups.getPaddingLeft(),
                            binding.rvDuplicateGroups.getPaddingTop(),
                            binding.rvDuplicateGroups.getPaddingRight(),
                            desiredBottom);
                }
            }
        });
        IosAnimHelper.applySpringTouch(binding.btnDuplicateBack);
        IosAnimHelper.applySpringTouch(binding.btnDuplicateRecheck);
        IosAnimHelper.applySpringTouch(binding.btnMergeAllDuplicates);
        IosAnimHelper.applySpringTouch(binding.btnDuplicateStateAction);

        binding.btnDuplicateBack.setOnClickListener(v -> finishScreen());
        binding.btnDuplicateRecheck.setOnClickListener(v -> {
            if (!isBusy) {
                checkForDuplicates();
            }
        });

        adapter = new DuplicateContactsAdapter(new DuplicateContactsAdapter.OnDuplicateActionListener() {
            @Override
            public void onMergeGroupClick(DuplicateContactsHelper.DuplicateGroup group) {
                confirmMergeGroup(group);
            }

            @Override
            public void onContactMemberClick(Contact contact) {
                if (contact == null || contact.id <= 0) {
                    return;
                }
                Intent intent = new Intent(DuplicateContactsActivity.this, ContactDetailActivity.class);
                intent.putExtra(ContactDetailActivity.EXTRA_CONTACT_ID, contact.id);
                intent.putExtra(ContactDetailActivity.EXTRA_PHONE_NUMBER, contact.getPrimaryPhone());
                detailLauncher.launch(intent);
                IosAnimHelper.applyOpenTransition(DuplicateContactsActivity.this);
            }
        });
        binding.rvDuplicateGroups.setLayoutManager(new LinearLayoutManager(this));
        binding.rvDuplicateGroups.setAdapter(adapter);
        LiquidGlassHelper.attachScrollGlassScrim(binding.rvDuplicateGroups, binding.duplicateHeaderScrim);

        binding.btnMergeAllDuplicates.setOnClickListener(v -> confirmMergeAll());
    }

    private void checkForDuplicates() {
        if (isBusy) {
            return;
        }
        if (!PermissionHelper.hasReadContacts(this)) {
            showPermissionRequiredState();
            return;
        }

        setBusy(true);
        showLoadingState(getString(R.string.duplicate_contacts_checking));
        contactsRepository.findDuplicateContacts(groups -> runOnUiThread(() -> {
            if (isFinishing() || isDestroyed()) {
                return;
            }
            setBusy(false);
            currentGroups.clear();
            if (groups != null) {
                currentGroups.addAll(groups);
            }
            renderDuplicateGroups();
        }));
    }

    private void renderDuplicateGroups() {
        if (currentGroups.isEmpty()) {
            showNoDuplicatesState();
            return;
        }
        int totalContacts = 0;
        for (DuplicateContactsHelper.DuplicateGroup group : currentGroups) {
            totalContacts += group.contacts.size();
        }
        binding.duplicateStateContainer.setVisibility(View.GONE);
        binding.rvDuplicateGroups.setVisibility(View.VISIBLE);
        binding.duplicateBottomScrim.setVisibility(View.VISIBLE);
        binding.duplicateBottomBar.setVisibility(View.VISIBLE);
        binding.tvDuplicateSummary.setText(getString(
                R.string.duplicate_contacts_summary, currentGroups.size(), totalContacts));
        adapter.submitGroups(currentGroups);
    }

    private void showLoadingState(String message) {
        binding.rvDuplicateGroups.setVisibility(View.GONE);
        binding.duplicateBottomScrim.setVisibility(View.GONE);
        binding.duplicateBottomBar.setVisibility(View.GONE);
        binding.duplicateStateContainer.setVisibility(View.VISIBLE);
        binding.progressDuplicateState.setVisibility(View.VISIBLE);
        binding.ivDuplicateStateIcon.setVisibility(View.GONE);
        binding.tvDuplicateStateTitle.setText(message);
        binding.tvDuplicateStateDesc.setVisibility(View.GONE);
        binding.btnDuplicateStateAction.setVisibility(View.GONE);
    }

    private void showNoDuplicatesState() {
        binding.rvDuplicateGroups.setVisibility(View.GONE);
        binding.duplicateBottomScrim.setVisibility(View.GONE);
        binding.duplicateBottomBar.setVisibility(View.GONE);
        binding.duplicateStateContainer.setVisibility(View.VISIBLE);
        binding.progressDuplicateState.setVisibility(View.GONE);
        binding.ivDuplicateStateIcon.setVisibility(View.VISIBLE);
        binding.ivDuplicateStateIcon.setImageResource(R.drawable.ic_check_circle_outline);
        binding.ivDuplicateStateIcon.setColorFilter(ContextCompat.getColor(this, R.color.ios_green));
        binding.tvDuplicateStateTitle.setText(R.string.duplicate_contacts_empty_title);
        binding.tvDuplicateStateDesc.setText(R.string.duplicate_contacts_empty_desc);
        binding.tvDuplicateStateDesc.setVisibility(View.VISIBLE);
        binding.tvDuplicateStateAction.setText(R.string.duplicate_contacts_check_again);
        binding.btnDuplicateStateAction.setVisibility(View.VISIBLE);
        binding.btnDuplicateStateAction.setOnClickListener(v -> checkForDuplicates());
    }

    private void showPermissionRequiredState() {
        binding.rvDuplicateGroups.setVisibility(View.GONE);
        binding.duplicateBottomScrim.setVisibility(View.GONE);
        binding.duplicateBottomBar.setVisibility(View.GONE);
        binding.duplicateStateContainer.setVisibility(View.VISIBLE);
        binding.progressDuplicateState.setVisibility(View.GONE);
        binding.ivDuplicateStateIcon.setVisibility(View.VISIBLE);
        binding.ivDuplicateStateIcon.setImageResource(R.drawable.ic_people);
        binding.ivDuplicateStateIcon.setColorFilter(ContextCompat.getColor(this, R.color.ios_blue));
        binding.tvDuplicateStateTitle.setText(R.string.duplicate_contacts_title);
        binding.tvDuplicateStateDesc.setText(R.string.duplicate_contacts_permission_desc);
        binding.tvDuplicateStateDesc.setVisibility(View.VISIBLE);
        binding.tvDuplicateStateAction.setText(R.string.duplicate_contacts_grant_permission);
        binding.btnDuplicateStateAction.setVisibility(View.VISIBLE);
        binding.btnDuplicateStateAction.setOnClickListener(v ->
                readWritePermissionsLauncher.launch(new String[]{
                        Manifest.permission.READ_CONTACTS,
                        Manifest.permission.WRITE_CONTACTS
                }));
    }

    private void confirmMergeGroup(DuplicateContactsHelper.DuplicateGroup group) {
        if (isBusy || group == null || group.contacts.size() < 2) {
            return;
        }
        String targetName = TextUtils.isEmpty(group.groupTitle)
                ? getString(R.string.duplicate_no_name)
                : group.groupTitle;
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(R.string.duplicate_confirm_merge_one_title)
                .setMessage(getString(
                        R.string.duplicate_confirm_merge_one_msg,
                        group.contacts.size(),
                        targetName))
                .setPositiveButton(R.string.merge_action, (d, which) -> startMergeGroup(group))
                .setNegativeButton(R.string.cancel, null)
                .create();
        LiquidGlassHelper.showGlassDialog(dialog);
    }

    private void confirmMergeAll() {
        if (isBusy || currentGroups.isEmpty()) {
            return;
        }
        int totalContacts = 0;
        for (DuplicateContactsHelper.DuplicateGroup group : currentGroups) {
            totalContacts += group.contacts.size();
        }
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(R.string.merge_duplicate_contacts)
                .setMessage(getString(
                        R.string.duplicate_confirm_merge_all_msg,
                        currentGroups.size(),
                        totalContacts))
                .setPositiveButton(R.string.merge_all_action, (d, which) -> startMergeAll())
                .setNegativeButton(R.string.cancel, null)
                .create();
        LiquidGlassHelper.showGlassDialog(dialog);
    }

    private void startMergeGroup(DuplicateContactsHelper.DuplicateGroup group) {
        if (!PermissionHelper.hasWriteContacts(this)) {
            pendingMergeGroup = group;
            pendingMergeAll = false;
            writePermissionLauncher.launch(Manifest.permission.WRITE_CONTACTS);
            return;
        }
        executeMergeGroup(group);
    }

    private void startMergeAll() {
        if (!PermissionHelper.hasWriteContacts(this)) {
            pendingMergeAll = true;
            pendingMergeGroup = null;
            writePermissionLauncher.launch(Manifest.permission.WRITE_CONTACTS);
            return;
        }
        executeMergeAll();
    }

    private void executeMergeGroup(DuplicateContactsHelper.DuplicateGroup group) {
        if (isBusy || group == null) {
            return;
        }
        List<Long> ids = new ArrayList<>(group.contacts.size());
        for (Contact c : group.contacts) {
            ids.add(c.id);
        }
        String targetName = TextUtils.isEmpty(group.groupTitle)
                ? getString(R.string.duplicate_no_name)
                : group.groupTitle;

        setBusy(true);
        contactsRepository.mergeDuplicateGroup(ids, (success, mergedGroups, removedCount, error) ->
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) {
                        return;
                    }
                    setBusy(false);
                    if (success) {
                        setResult(RESULT_OK);
                        Toast.makeText(
                                this,
                                getString(R.string.duplicate_merged_one_toast, targetName),
                                Toast.LENGTH_SHORT).show();
                        checkForDuplicates();
                    } else {
                        Toast.makeText(
                                this,
                                TextUtils.isEmpty(error)
                                        ? getString(R.string.duplicate_merge_failed_toast)
                                        : error,
                                Toast.LENGTH_SHORT).show();
                    }
                }));
    }

    private void executeMergeAll() {
        if (isBusy || currentGroups.isEmpty()) {
            return;
        }
        List<List<Long>> groupIds = new ArrayList<>(currentGroups.size());
        for (DuplicateContactsHelper.DuplicateGroup group : currentGroups) {
            List<Long> ids = new ArrayList<>(group.contacts.size());
            for (Contact c : group.contacts) {
                ids.add(c.id);
            }
            groupIds.add(ids);
        }

        setBusy(true);
        showLoadingState(getString(R.string.duplicate_merging));
        contactsRepository.mergeAllDuplicateGroups(groupIds, (success, mergedGroups, removedCount, error) ->
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) {
                        return;
                    }
                    setBusy(false);
                    if (success) {
                        setResult(RESULT_OK);
                        Toast.makeText(
                                this,
                                getString(R.string.duplicate_merged_all_toast, mergedGroups, removedCount),
                                Toast.LENGTH_SHORT).show();
                    } else {
                        Toast.makeText(
                                this,
                                TextUtils.isEmpty(error)
                                        ? getString(R.string.duplicate_merge_failed_toast)
                                        : error,
                                Toast.LENGTH_SHORT).show();
                    }
                    checkForDuplicates();
                }));
    }

    private void setBusy(boolean busy) {
        isBusy = busy;
        adapter.setActionsEnabled(!busy);
        binding.btnMergeAllDuplicates.setEnabled(!busy);
        binding.btnMergeAllDuplicates.setAlpha(busy ? 0.5f : 1f);
        binding.btnDuplicateRecheck.setEnabled(!busy);
        binding.btnDuplicateRecheck.setAlpha(busy ? 0.45f : 1f);
    }

    private void finishScreen() {
        finish();
        IosAnimHelper.applyCloseTransition(this);
    }
}
