package com.example.iphonecontacts.ui.keypad;

import android.media.AudioManager;
import android.media.ToneGenerator;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.HapticFeedbackConstants;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;

import com.example.iphonecontacts.data.model.Contact;
import com.example.iphonecontacts.databinding.FragmentKeypadBinding;
import com.example.iphonecontacts.ui.main.MainActivity;
import com.example.iphonecontacts.ui.main.MainViewModel;
import com.example.iphonecontacts.util.IosAnimHelper;
import com.example.iphonecontacts.util.PhoneFormatUtils;

/**
 * iOS Keypad / Dialer screen (Image 4) with DTMF tones, haptics, and Add Number flow.
 */
public class KeypadFragment extends Fragment {

    private FragmentKeypadBinding binding;
    private MainViewModel viewModel;
    private final StringBuilder dialed = new StringBuilder();
    private ToneGenerator toneGenerator;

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

        try {
            toneGenerator = new ToneGenerator(AudioManager.STREAM_DTMF, 65);
        } catch (Exception ignored) {
            toneGenerator = null;
        }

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

        IosAnimHelper.applySpringTouch(binding.btnKeypadCall);
        binding.btnKeypadCall.setOnClickListener(v -> {
            String number = dialed.toString().trim();
            if (!TextUtils.isEmpty(number)) {
                PhoneFormatUtils.placeCall(requireContext(), number);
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

        binding.btnAddNumber.setOnClickListener(v -> {
            String num = dialed.toString().trim();
            if (!TextUtils.isEmpty(num) && getActivity() instanceof MainActivity) {
                ((MainActivity) getActivity()).launchCreateContact(num);
            }
        });

        updateDialedUi();
    }

    private void bindKey(View keyView, char digit, int dtmfTone) {
        IosAnimHelper.applySpringTouch(keyView);
        keyView.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
            if (toneGenerator != null) {
                try {
                    toneGenerator.startTone(dtmfTone, 120);
                } catch (Exception ignored) {
                }
            }
            dialed.append(digit);
            updateDialedUi();
        });
    }

    private void updateDialedUi() {
        String raw = dialed.toString();
        binding.tvDialedNumber.setText(PhoneFormatUtils.formatPhoneDisplay(raw));
        boolean hasDigits = !raw.isEmpty();
        binding.btnKeypadBackspace.setVisibility(hasDigits ? View.VISIBLE : View.INVISIBLE);
        binding.btnAddNumber.setVisibility(hasDigits ? View.VISIBLE : View.INVISIBLE);

        if (hasDigits) {
            Contact match = viewModel.findContactByPhone(raw);
            if (match != null && !TextUtils.isEmpty(match.displayName)) {
                binding.tvMatchedContact.setText(match.displayName);
                binding.tvMatchedContact.setVisibility(View.VISIBLE);
            } else {
                binding.tvMatchedContact.setVisibility(View.GONE);
            }
        } else {
            binding.tvMatchedContact.setVisibility(View.GONE);
        }
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        if (toneGenerator != null) {
            toneGenerator.release();
            toneGenerator = null;
        }
        binding = null;
    }
}
