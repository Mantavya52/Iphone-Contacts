package com.example.iphonecontacts.util;

import android.content.Context;
import android.text.TextUtils;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.OnBackPressedDispatcher;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.lifecycle.LifecycleOwner;

import com.example.iphonecontacts.R;

/**
 * Shows the Speed Dial popup ("Set speed dial number" / "Speed dial for ...") with the same
 * liquid glass morph used by the Calls filter popover, morphing out of the tapped keypad key.
 */
public final class SpeedDialPopupController {

    public interface Listener {
        /** User chose "Set" or "Edit": pick a contact for this key. */
        void onPickContact(@NonNull String key);

        /** User chose "Remove" on an assigned key. */
        void onRemove(@NonNull String key);
    }

    private final Context context;
    private final ViewGroup scrim;
    private final TextView tvMessage;
    private final TextView btnPrimary;
    private final TextView btnSecondary;
    private final LiquidMorphPopoverHelper morphHelper;
    private final OnBackPressedCallback backCallback;
    private final Listener listener;

    private String activeKey;

    public SpeedDialPopupController(
            @NonNull ViewGroup scrim,
            @NonNull View card,
            @NonNull View initialAnchor,
            @Nullable View backdropSource,
            @NonNull OnBackPressedDispatcher dispatcher,
            @NonNull LifecycleOwner owner,
            @NonNull Listener listener) {
        this.context = scrim.getContext();
        this.scrim = scrim;
        this.listener = listener;
        tvMessage = card.findViewById(R.id.tv_speed_dial_message);
        btnPrimary = card.findViewById(R.id.btn_speed_dial_primary);
        btnSecondary = card.findViewById(R.id.btn_speed_dial_secondary);

        final OnBackPressedCallback back = new OnBackPressedCallback(false) {
            @Override
            public void handleOnBackPressed() {
                dismiss();
            }
        };
        backCallback = back;
        dispatcher.addCallback(owner, back);

        morphHelper = LiquidMorphPopoverHelper.attach(scrim, card, initialAnchor);
        if (backdropSource != null) {
            morphHelper.setBackdropSource(backdropSource);
        }
        morphHelper.setMorphListener(new LiquidMorphPopoverHelper.MorphListener() {
            @Override
            public void onCloseEnd() {
                back.setEnabled(false);
            }
        });

        scrim.setOnClickListener(v -> dismiss());
        card.setOnClickListener(v -> {
            // Consume clicks inside the card so the scrim does not dismiss it.
        });
        IosAnimHelper.applySpringTouch(btnPrimary);
        IosAnimHelper.applySpringTouch(btnSecondary);
    }

    public void show(@NonNull View anchor, @NonNull String key) {
        if (morphHelper.isShowingOrOpening()) {
            return;
        }
        activeKey = key;
        morphHelper.setAnchorView(anchor);

        SpeedDialStore.Entry entry = SpeedDialStore.get(context, key);
        if (entry == null) {
            tvMessage.setText(R.string.speed_dial_set_message);
            btnSecondary.setText(R.string.cancel);
            btnSecondary.setOnClickListener(v -> dismiss());
            btnPrimary.setText(R.string.speed_dial_set);
            btnPrimary.setTextColor(ContextCompat.getColor(context, R.color.ios_blue));
            btnPrimary.setOnClickListener(v -> {
                dismiss();
                listener.onPickContact(key);
            });
        } else {
            String formatted = PhoneFormatUtils.formatPhoneDisplay(entry.number);
            String number = TextUtils.isEmpty(formatted) ? entry.number : formatted;
            tvMessage.setText(TextUtils.isEmpty(entry.name)
                    ? context.getString(R.string.speed_dial_for_number, number)
                    : context.getString(R.string.speed_dial_for_contact, entry.name, number));
            btnSecondary.setText(R.string.speed_dial_edit);
            btnSecondary.setOnClickListener(v -> {
                dismiss();
                listener.onPickContact(key);
            });
            btnPrimary.setText(R.string.remove);
            btnPrimary.setTextColor(ContextCompat.getColor(context, R.color.ios_red));
            btnPrimary.setOnClickListener(v -> {
                dismiss();
                listener.onRemove(key);
            });
        }

        backCallback.setEnabled(true);
        morphHelper.show();
    }

    public boolean isShowing() {
        return morphHelper.isShowingOrOpening();
    }

    public void dismiss() {
        if (morphHelper.isShowingOrOpening()) {
            morphHelper.dismiss();
        }
    }

    public void dismissImmediate() {
        morphHelper.dismissImmediate();
        backCallback.setEnabled(false);
    }

    public void release() {
        backCallback.setEnabled(false);
        backCallback.remove();
        morphHelper.release();
    }

    @Nullable
    public String getActiveKey() {
        return activeKey;
    }
}
