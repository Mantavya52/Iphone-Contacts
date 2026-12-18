package com.example.iphonecontacts.ui.keypad;

import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.media.ToneGenerator;
import android.os.Build;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.example.iphonecontacts.R;
import com.example.iphonecontacts.data.repository.CallLogRepository;
import com.example.iphonecontacts.databinding.DialogKeypadMoreResultsBinding;
import com.example.iphonecontacts.databinding.FragmentKeypadBinding;
import com.example.iphonecontacts.ui.create.PickExistingContactActivity;
import com.example.iphonecontacts.ui.main.MainActivity;
import com.example.iphonecontacts.ui.main.MainViewModel;
import com.example.iphonecontacts.util.ContactActionHelper;
import com.example.iphonecontacts.util.IosAnimHelper;
import com.example.iphonecontacts.util.KeypadSoundPlayer;
import com.example.iphonecontacts.util.LiquidGlassHelper;
import com.example.iphonecontacts.util.LiquidMorphPopoverHelper;
import com.example.iphonecontacts.util.PhoneFormatUtils;
import com.example.iphonecontacts.util.SpeedDialPopupController;
import com.example.iphonecontacts.util.SpeedDialStore;

import java.util.Collections;
import java.util.List;

/**
 * iOS 26 Keypad / Dialer screen with live contact search card ("More Results"),
 * top-right Add Contact button, and Liquid Glass morphing popover.
 */
public class KeypadFragment extends Fragment {

    private FragmentKeypadBinding binding;
    private MainViewModel viewModel;
    private final StringBuilder dialed = new StringBuilder();
    private KeypadSoundPlayer soundPlayer;

    private List<MainViewModel.KeypadMatch> currentMatches = Collections.emptyList();
    private boolean isPopoverVisible = false;
    private LiquidGlassHelper.GlassButtonTintController addButtonTintController;
    private LiquidMorphPopoverHelper popoverMorphHelper;
    private OnBackPressedCallback popoverBackCallback;
    private Dialog moreResultsDialog;
    private SpeedDialPopupController speedDialPopup;
    private String pendingSpeedDialKey;

    private final ActivityResultLauncher<Intent> speedDialPickLauncher =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() != Activity.RESULT_OK || result.getData() == null
                        || pendingSpeedDialKey == null || getContext() == null) {
                    return;
                }
                String number = result.getData().getStringExtra(PickExistingContactActivity.EXTRA_RESULT_NUMBER);
                String name = result.getData().getStringExtra(PickExistingContactActivity.EXTRA_RESULT_NAME);
                if (!TextUtils.isEmpty(number)) {
                    SpeedDialStore.set(requireContext(), pendingSpeedDialKey, number, name);
                }
            });

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentKeypadBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        viewModel = new ViewModelProvider(requireActivity()).get(MainViewModel.class);

        soundPlayer = new KeypadSoundPlayer(requireContext());

        ViewCompat.setOnApplyWindowInsetsListener(binding.getRoot(), (v, insets) -> {
            Insets sys = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            if (binding != null) {
                int bottomPad = getResources().getDimensionPixelSize(
                        R.dimen.keypad_bottom_clearance) + sys.bottom;
                if (binding.keypadScroll.getPaddingBottom() != bottomPad) {
                    binding.keypadScroll.setPadding(
                            binding.keypadScroll.getPaddingLeft(),
                            binding.keypadScroll.getPaddingTop(),
                            binding.keypadScroll.getPaddingRight(),
                            bottomPad);
                }
            }
            return insets;
        });
        ViewCompat.requestApplyInsets(binding.getRoot());

        setupAddContactPopover();
        setupSpeedDial();
        setupKeypadKeys();
        setupActions();

        viewModel.getAllContacts().observe(getViewLifecycleOwner(), contacts -> updateDialedUi());
        updateDialedUi();
    }

    private void setupAddContactPopover() {
        addButtonTintController = new LiquidGlassHelper.GlassButtonTintController(binding.btnKeypadAddContact);
        IosAnimHelper.applySpringTouch(binding.btnKeypadAddContact, pressed -> {
            if (addButtonTintController != null) {
                addButtonTintController.setPressed(pressed);
            }
        });

        popoverBackCallback = new OnBackPressedCallback(false) {
            @Override
            public void handleOnBackPressed() {
                if (isVisible() && !isHidden() && isPopoverVisible) {
                    hidePopover();
                } else {
                    setEnabled(false);
                }
            }
        };

        popoverMorphHelper = LiquidMorphPopoverHelper.attach(
                binding.keypadPopoverScrim,
                binding.addContactPopoverCard,
                binding.btnKeypadAddContact);
        popoverMorphHelper.setBackdropSource(binding.keypadContentContainer);
        popoverMorphHelper.setAnchorTintController(addButtonTintController);
        popoverMorphHelper.setMorphListener(new LiquidMorphPopoverHelper.MorphListener() {
            @Override
            public void onCloseEnd() {
                if (popoverBackCallback != null) {
                    popoverBackCallback.setEnabled(false);
                }
            }
        });

        binding.btnKeypadAddContact.setOnClickListener(v -> togglePopover());
        binding.keypadPopoverScrim.setOnClickListener(v -> hidePopover());

        binding.optCreateNewContact.setOnClickListener(v -> {
            hidePopover();
            String num = dialed.toString().trim();
            if (getActivity() instanceof MainActivity) {
                ((MainActivity) getActivity()).launchCreateContact(num);
            }
        });

        binding.optAddToExistingContact.setOnClickListener(v -> {
            hidePopover();
            String num = dialed.toString().trim();
            if (getActivity() instanceof MainActivity) {
                ((MainActivity) getActivity()).launchPickExistingContact(num);
            }
        });
    }

    private void setupKeypadKeys() {
        bindKey(binding.key1, '1', ToneGenerator.TONE_DTMF_1);
        bindKey(binding.key2, '2', ToneGenerator.TONE_DTMF_2);
        bindKey(binding.key3, '3', ToneGenerator.TONE_DTMF_3);
        bindKey(binding.key4, '4', ToneGenerator.TONE_DTMF_4);
        bindKey(binding.key5, '5', ToneGenerator.TONE_DTMF_5);
        bindKey(binding.key6, '6', ToneGenerator.TONE_DTMF_6);
        bindKey(binding.key7, '7', ToneGenerator.TONE_DTMF_7);
        bindKey(binding.key8, '8', ToneGenerator.TONE_DTMF_8);
        bindKey(binding.key9, '9', ToneGenerator.TONE_DTMF_9);
        bindKey(binding.keyStar, '*', ToneGenerator.TONE_DTMF_S);
        bindKey(binding.key0, '0', ToneGenerator.TONE_DTMF_0);
        bindKey(binding.keyHash, '#', ToneGenerator.TONE_DTMF_P);

        binding.key0.setOnLongClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            dialed.append('+');
            updateDialedUi();
            return true;
        });
    }

    private void setupActions() {
        IosAnimHelper.applySpringTouch(binding.btnKeypadCall);
        binding.btnKeypadCall.setOnClickListener(v -> {
            String number = dialed.toString().trim();
            if (!TextUtils.isEmpty(number)) {
                PhoneFormatUtils.placeCall(requireContext(), number);
            } else {
                // Like iPhone / Android: with an empty keypad, fill in the last dialed number;
                // a second tap places the call.
                fillLastDialedNumber();
            }
        });

        binding.btnKeypadBackspace.setOnClickListener(v -> {
            if (dialed.length() > 0) {
                dialed.deleteCharAt(dialed.length() - 1);
                v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                updateDialedUi();
            }
        });

        binding.btnKeypadBackspace.setOnLongClickListener(v -> {
            dialed.setLength(0);
            updateDialedUi();
            return true;
        });

        binding.rowTopMatch.setOnClickListener(v -> {
            if (currentMatches == null || currentMatches.isEmpty()) {
                return;
            }
            MainViewModel.KeypadMatch top = currentMatches.get(0);
            String currentDigits = PhoneFormatUtils.normalizeDigits(dialed.toString());
            String matchedDigits = PhoneFormatUtils.normalizeDigits(top.matchedPhone);
            if (!TextUtils.isEmpty(matchedDigits) && matchedDigits.equals(currentDigits)) {
                if (getActivity() instanceof MainActivity) {
                    ((MainActivity) getActivity()).launchContactDetail(
                            top.contact.id, top.matchedPhone);
                }
            } else {
                fillDialedNumber(top.matchedPhone);
            }
        });

        binding.rowMoreResults.setOnClickListener(v -> {
            if (currentMatches != null && currentMatches.size() > 1) {
                showMoreResultsSheet();
            }
        });
    }

    private void fillLastDialedNumber() {
        new CallLogRepository(requireContext().getApplicationContext()).loadLastDialedNumber(number -> {
            if (TextUtils.isEmpty(number)) {
                return;
            }
            View root = binding != null ? binding.getRoot() : null;
            if (root == null) {
                return;
            }
            root.post(() -> {
                // Don't overwrite digits the user started typing while the lookup ran.
                if (binding != null && dialed.length() == 0) {
                    fillDialedNumber(number);
                }
            });
        });
    }

    private void bindKey(View keyView, char digit, int dtmfTone) {
        IosAnimHelper.applySpringTouch(keyView);
        keyView.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
            if (soundPlayer != null) {
                soundPlayer.play(dtmfTone);
            }
            dialed.append(digit);
            updateDialedUi();
        });
        if (SpeedDialStore.isAssignable(String.valueOf(digit))) {
            keyView.setOnLongClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                if (dialed.length() == 0 && speedDialPopup != null) {
                    SpeedDialStore.Entry entry = SpeedDialStore.get(requireContext(), String.valueOf(digit));
                    if (entry != null) {
                        // Assigned: call directly, no popup.
                        PhoneFormatUtils.placeCall(requireContext(), entry.number);
                    } else {
                        speedDialPopup.show(v, String.valueOf(digit));
                    }
                } else {
                    // Number already being typed: behave like a normal key press.
                    dialed.append(digit);
                    updateDialedUi();
                }
                return true;
            });
        }
    }

    private void setupSpeedDial() {
        speedDialPopup = new SpeedDialPopupController(
                binding.speedDialPopup.getRoot(),
                binding.speedDialPopup.speedDialCard,
                binding.key1,
                binding.keypadContentContainer,
                requireActivity().getOnBackPressedDispatcher(),
                getViewLifecycleOwner(),
                new SpeedDialPopupController.Listener() {
                    @Override
                    public void onPickContact(@NonNull String key) {
                        pendingSpeedDialKey = key;
                        Intent intent = new Intent(requireContext(), PickExistingContactActivity.class);
                        intent.putExtra(PickExistingContactActivity.EXTRA_PICK_FOR_RESULT, true);
                        speedDialPickLauncher.launch(intent);
                        IosAnimHelper.applyOpenTransition(requireActivity());
                    }

                    @Override
                    public void onRemove(@NonNull String key) {
                        if (getContext() != null) {
                            SpeedDialStore.clear(requireContext(), key);
                        }
                    }
                });
    }

    public void prefillDialedNumber(String number) {
        if (TextUtils.isEmpty(number)) {
            return;
        }
        dialed.setLength(0);
        dialed.append(number.trim());
        updateDialedUi();
    }

    private void fillDialedNumber(String number) {
        if (TextUtils.isEmpty(number)) {
            return;
        }
        dialed.setLength(0);
        dialed.append(number.trim());
        updateDialedUi();
    }

    private void updateDialedUi() {
        if (binding == null) {
            return;
        }
        String raw = dialed.toString();
        binding.tvDialedNumber.setText(PhoneFormatUtils.formatPhoneDisplay(raw));
        boolean hasDigits = !raw.isEmpty();
        binding.btnKeypadBackspace.setVisibility(hasDigits ? View.VISIBLE : View.INVISIBLE);
        binding.btnKeypadAddContact.setVisibility(hasDigits ? View.VISIBLE : View.INVISIBLE);

        if (!hasDigits) {
            currentMatches = Collections.emptyList();
            binding.keypadSearchCard.setVisibility(View.GONE);
            if (isPopoverVisible) {
                hidePopover();
            }
            return;
        }

        currentMatches = viewModel.searchContactsForKeypad(raw);
        if (currentMatches == null || currentMatches.isEmpty()) {
            binding.keypadSearchCard.setVisibility(View.GONE);
            return;
        }

        binding.keypadSearchCard.setVisibility(View.VISIBLE);
        MainViewModel.KeypadMatch top = currentMatches.get(0);
        String formattedNumber = PhoneFormatUtils.formatPhoneDisplay(top.matchedPhone);
        String topLabel = !TextUtils.isEmpty(top.contact.displayName)
                ? (TextUtils.isEmpty(formattedNumber)
                ? top.contact.displayName
                : top.contact.displayName + " " + formattedNumber)
                : formattedNumber;
        binding.tvTopMatchText.setText(topLabel);

        if (currentMatches.size() > 1) {
            int moreCount = currentMatches.size() - 1;
            binding.dividerKeypadSearch.setVisibility(View.VISIBLE);
            binding.rowMoreResults.setVisibility(View.VISIBLE);
            binding.tvMoreResultsText.setText(moreCount == 1
                    ? getString(R.string.more_result_singular, moreCount)
                    : getString(R.string.more_results_plural, moreCount));
        } else {
            binding.dividerKeypadSearch.setVisibility(View.GONE);
            binding.rowMoreResults.setVisibility(View.GONE);
        }
    }

    private void showMoreResultsSheet() {
        if (getContext() == null || currentMatches == null || currentMatches.isEmpty()) {
            return;
        }
        if (moreResultsDialog != null && moreResultsDialog.isShowing()) {
            moreResultsDialog.dismiss();
        }

        DialogKeypadMoreResultsBinding sheetBinding = DialogKeypadMoreResultsBinding.inflate(
                LayoutInflater.from(requireContext()));
        sheetBinding.tvMoreSheetTitle.setText(
                currentMatches.size() + " " + getString(R.string.keypad_results_title));

        Dialog dialog = new Dialog(requireContext());
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setContentView(sheetBinding.getRoot());
        dialog.setCancelable(true);
        dialog.setCanceledOnTouchOutside(true);

        KeypadSearchResultsAdapter adapter = new KeypadSearchResultsAdapter(
                new KeypadSearchResultsAdapter.OnKeypadResultListener() {
                    @Override
                    public void onResultSelected(MainViewModel.KeypadMatch match) {
                        fillDialedNumber(match.matchedPhone);
                        dialog.dismiss();
                    }

                    @Override
                    public void onResultInfoClicked(MainViewModel.KeypadMatch match) {
                        dialog.dismiss();
                        if (getActivity() instanceof MainActivity) {
                            ((MainActivity) getActivity()).launchContactDetail(
                                    match.contact.id, match.matchedPhone);
                        }
                    }

                    @Override
                    public void onResultCallClicked(MainViewModel.KeypadMatch match) {
                        dialog.dismiss();
                        ContactActionHelper.callContact(
                                requireContext(),
                                match.contact,
                                match.matchedPhone,
                                false,
                                () -> {
                                    if (viewModel != null) {
                                        viewModel.refreshAllData();
                                    }
                                });
                    }
                });
        adapter.submitResults(currentMatches, dialed.toString());

        sheetBinding.rvMoreResults.setLayoutManager(new LinearLayoutManager(requireContext()));
        sheetBinding.rvMoreResults.setAdapter(adapter);
        IosAnimHelper.applySpringTouch(sheetBinding.btnMoreSheetDone);
        sheetBinding.btnMoreSheetDone.setOnClickListener(v -> dialog.dismiss());

        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.setWindowAnimations(R.style.IosGlassDialogAnimation);
            WindowManager.LayoutParams params = window.getAttributes();
            float density = getResources().getDisplayMetrics().density;
            int sideMargin = Math.round(14f * density);
            int availWidth = getResources().getDisplayMetrics().widthPixels - (sideMargin * 2);
            int maxWidth = getResources().getDimensionPixelSize(R.dimen.ios_dialog_max_width);
            params.width = Math.min(availWidth, maxWidth);
            params.height = WindowManager.LayoutParams.WRAP_CONTENT;
            params.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
            params.y = Math.round(20f * density);
            int maxListHeight = Math.min(
                    Math.round(360f * density),
                    Math.round(getResources().getDisplayMetrics().heightPixels * 0.52f));
            ViewGroup.LayoutParams rvLp = sheetBinding.rvMoreResults.getLayoutParams();
            if (rvLp != null) {
                rvLp.height = maxListHeight;
                sheetBinding.rvMoreResults.setLayoutParams(rvLp);
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND);
                params.setBlurBehindRadius(44);
            }
            window.setAttributes(params);
            window.setDimAmount(0.32f);
        }

        moreResultsDialog = dialog;
        dialog.show();
    }

    private void togglePopover() {
        if (isPopoverVisible) {
            hidePopover();
        } else {
            showPopover();
        }
    }

    private void showPopover() {
        if (binding == null || popoverMorphHelper == null) {
            return;
        }
        isPopoverVisible = true;
        if (popoverBackCallback != null) {
            popoverBackCallback.remove();
            requireActivity().getOnBackPressedDispatcher().addCallback(
                    getViewLifecycleOwner(), popoverBackCallback);
            popoverBackCallback.setEnabled(true);
        }
        popoverMorphHelper.show();
    }

    private void hidePopover() {
        if (!isPopoverVisible && (popoverMorphHelper == null || !popoverMorphHelper.isShowingOrOpening())) {
            return;
        }
        isPopoverVisible = false;
        if (popoverMorphHelper != null) {
            popoverMorphHelper.dismiss();
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        // Pick up a changed keypad sound after returning from Settings.
        if (soundPlayer != null) {
            soundPlayer.reload();
        }
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (!hidden && soundPlayer != null) {
            soundPlayer.reload();
        }
        if (hidden) {
            isPopoverVisible = false;
            if (popoverMorphHelper != null) {
                popoverMorphHelper.dismissImmediate();
            }
            if (popoverBackCallback != null) {
                popoverBackCallback.setEnabled(false);
            }
            if (speedDialPopup != null) {
                speedDialPopup.dismissImmediate();
            }
            if (moreResultsDialog != null && moreResultsDialog.isShowing()) {
                moreResultsDialog.dismiss();
            }
        }
    }

    @Override
    public void onDestroyView() {
        if (speedDialPopup != null) {
            speedDialPopup.release();
            speedDialPopup = null;
        }
        if (moreResultsDialog != null) {
            if (moreResultsDialog.isShowing()) {
                moreResultsDialog.dismiss();
            }
            moreResultsDialog = null;
        }
        if (popoverBackCallback != null) {
            popoverBackCallback.setEnabled(false);
            popoverBackCallback.remove();
            popoverBackCallback = null;
        }
        if (popoverMorphHelper != null) {
            popoverMorphHelper.release();
            popoverMorphHelper = null;
        }
        if (addButtonTintController != null) {
            addButtonTintController.release();
            addButtonTintController = null;
        }
        if (soundPlayer != null) {
            soundPlayer.release();
            soundPlayer = null;
        }
        super.onDestroyView();
        binding = null;
    }
}
