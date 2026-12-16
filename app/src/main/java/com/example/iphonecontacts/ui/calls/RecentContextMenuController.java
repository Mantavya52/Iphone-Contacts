package com.example.iphonecontacts.ui.calls;

import android.content.Context;
import android.text.TextUtils;
import android.transition.ChangeBounds;
import android.transition.Fade;
import android.transition.TransitionManager;
import android.transition.TransitionSet;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewTreeObserver;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.OnBackPressedDispatcher;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.lifecycle.LifecycleOwner;

import com.example.iphonecontacts.R;
import com.example.iphonecontacts.data.model.CallLogItem;
import com.example.iphonecontacts.data.model.Contact;
import com.example.iphonecontacts.databinding.FragmentCallsBinding;
import com.example.iphonecontacts.databinding.LayoutRecentContextMenuBinding;
import com.example.iphonecontacts.util.CallReminderHelper;
import com.example.iphonecontacts.util.ContactActionHelper;
import com.example.iphonecontacts.util.ExternalAppActionHelper;
import com.example.iphonecontacts.util.ExternalAppActionHelper.ActionCategory;
import com.example.iphonecontacts.util.ExternalAppActionHelper.AppTarget;
import com.example.iphonecontacts.util.LiquidGlassHelper;
import com.example.iphonecontacts.util.PhoneFormatUtils;

/**
 * Manages the iOS 26 Liquid Glass long-click context menu and Message/Call/Video submenus
 * for Recent call rows in {@link CallsFragment}.
 */
public final class RecentContextMenuController {

    public interface OnDeleteRequestedListener {
        void onDeleteRequested(@NonNull CallLogItem item);
    }

    public interface OnReminderOptionSelectedListener {
        void onReminderOptionSelected(@NonNull CallLogItem item, long triggerAtMillis);
    }

    public interface ContactResolver {
        @Nullable
        Contact resolveContact(@NonNull CallLogItem item);
    }

    public interface OnUnknownContactActionListener {
        void onAddToExistingContact(@NonNull CallLogItem item);
        void onCreateNewContact(@NonNull CallLogItem item);
    }

    private final FragmentCallsBinding callsBinding;
    private final LayoutRecentContextMenuBinding menuBinding;
    private final OnDeleteRequestedListener deleteListener;
    @Nullable
    private final OnReminderOptionSelectedListener reminderListener;
    @Nullable
    private final ContactResolver contactResolver;
    @Nullable
    private final Runnable onDefaultUpdated;
    @Nullable
    private final OnUnknownContactActionListener unknownContactListener;
    private final OnBackPressedCallback backCallback;

    @Nullable
    private CallLogItem activeItem;
    @Nullable
    private ActionCategory activeCategory;
    @Nullable
    private CallReminderHelper.ReminderOption[] activeReminderOptions;
    private boolean isShowing = false;
    private boolean isReminderMode = false;
    private boolean classicMode = false;
    private boolean placedAbovePreview = true;
    private int previewTopPx = 0;
    private int previewHeightPx = 0;

    public RecentContextMenuController(
            @NonNull FragmentCallsBinding callsBinding,
            @NonNull OnDeleteRequestedListener deleteListener) {
        this(callsBinding, deleteListener, null, null, null);
    }

    public RecentContextMenuController(
            @NonNull FragmentCallsBinding callsBinding,
            @NonNull OnDeleteRequestedListener deleteListener,
            @Nullable OnReminderOptionSelectedListener reminderListener) {
        this(callsBinding, deleteListener, reminderListener, null, null);
    }

    public RecentContextMenuController(
            @NonNull FragmentCallsBinding callsBinding,
            @NonNull OnDeleteRequestedListener deleteListener,
            @Nullable OnReminderOptionSelectedListener reminderListener,
            @Nullable ContactResolver contactResolver,
            @Nullable Runnable onDefaultUpdated) {
        this(callsBinding, deleteListener, reminderListener, contactResolver, onDefaultUpdated, null);
    }

    public RecentContextMenuController(
            @NonNull FragmentCallsBinding callsBinding,
            @NonNull OnDeleteRequestedListener deleteListener,
            @Nullable OnReminderOptionSelectedListener reminderListener,
            @Nullable ContactResolver contactResolver,
            @Nullable Runnable onDefaultUpdated,
            @Nullable OnUnknownContactActionListener unknownContactListener) {
        this.callsBinding = callsBinding;
        this.menuBinding = callsBinding.recentContextMenu;
        this.deleteListener = deleteListener;
        this.reminderListener = reminderListener;
        this.contactResolver = contactResolver;
        this.onDefaultUpdated = onDefaultUpdated;
        this.unknownContactListener = unknownContactListener;

        this.backCallback = new OnBackPressedCallback(false) {
            @Override
            public void handleOnBackPressed() {
                if (!isShowing) {
                    setEnabled(false);
                    return;
                }
                if (!isReminderMode && activeCategory != null) {
                    showMainMenu();
                } else {
                    dismiss();
                }
            }
        };

        setupListeners();
    }

    private void setupListeners() {
        menuBinding.contextMenuScrim.setOnClickListener(v -> dismiss());
        menuBinding.contextMenuCard.setOnClickListener(v -> {
            // Consume clicks inside the glass card so they don't dismiss the scrim.
        });

        menuBinding.rowCtxMessage.setOnClickListener(v -> showSubmenu(ActionCategory.MESSAGE));
        menuBinding.rowCtxCall.setOnClickListener(v -> showSubmenu(ActionCategory.CALL));
        menuBinding.rowCtxVideo.setOnClickListener(v -> showSubmenu(ActionCategory.VIDEO));
        menuBinding.rowCtxDelete.setOnClickListener(v -> dismissAndDelete());

        menuBinding.rowSubHeader.setOnClickListener(v -> showMainMenu());
        menuBinding.rowSubNumber.setOnClickListener(v -> triggerAppAction(AppTarget.NATIVE));
        menuBinding.rowSubNativeApp.setOnClickListener(v -> triggerAppAction(AppTarget.NATIVE));
        menuBinding.rowSubSnapchat.setOnClickListener(v -> triggerAppAction(AppTarget.SNAPCHAT));
        menuBinding.rowSubWhatsapp.setOnClickListener(v -> triggerAppAction(AppTarget.WHATSAPP));

        menuBinding.rowRemind1h.setOnClickListener(v -> triggerReminderSelection(0));
        menuBinding.rowRemindTonight.setOnClickListener(v -> triggerReminderSelection(1));
        menuBinding.rowRemindTomorrow.setOnClickListener(v -> triggerReminderSelection(2));

        menuBinding.rowUnknownCall.setOnClickListener(v -> triggerDirectUnknownAction(ActionCategory.CALL));
        menuBinding.rowUnknownMessage.setOnClickListener(v -> triggerDirectUnknownAction(ActionCategory.MESSAGE));
        menuBinding.rowUnknownAddExisting.setOnClickListener(v -> {
            CallLogItem target = activeItem;
            dismiss();
            if (target != null && unknownContactListener != null) {
                unknownContactListener.onAddToExistingContact(target);
            }
        });
        menuBinding.rowUnknownCreateNew.setOnClickListener(v -> {
            CallLogItem target = activeItem;
            dismiss();
            if (target != null && unknownContactListener != null) {
                unknownContactListener.onCreateNewContact(target);
            }
        });
        menuBinding.rowUnknownDelete.setOnClickListener(v -> dismissAndDelete());
    }

    public boolean isShowing() {
        return isShowing;
    }

    public void show(
            @NonNull CallLogItem item,
            @NonNull View anchorRow,
            @NonNull LifecycleOwner lifecycleOwner,
            @NonNull OnBackPressedDispatcher backDispatcher) {
        isReminderMode = false;
        anchorRow.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        if (isKnownContact(item)) {
            resetToMainMenuImmediate();
        } else {
            resetToUnknownMenuImmediate();
        }
        showOverlayForAnchor(item, anchorRow, lifecycleOwner, backDispatcher);
    }

    public void showReminderMenu(
            @NonNull CallLogItem item,
            @NonNull View anchorRow,
            @NonNull LifecycleOwner lifecycleOwner,
            @NonNull OnBackPressedDispatcher backDispatcher) {
        isReminderMode = true;
        anchorRow.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
        bindReminderOptionsImmediate();
        showOverlayForAnchor(item, anchorRow, lifecycleOwner, backDispatcher);
    }

    private void showOverlayForAnchor(
            @NonNull CallLogItem item,
            @NonNull View anchorRow,
            @NonNull LifecycleOwner lifecycleOwner,
            @NonNull OnBackPressedDispatcher backDispatcher) {
        activeItem = item;
        activeCategory = null;
        isShowing = true;

        backCallback.remove();
        backDispatcher.addCallback(lifecycleOwner, backCallback);
        backCallback.setEnabled(true);

        bindPreviewRow(item);

        menuBinding.contextMenuScrim.animate().cancel();
        menuBinding.contextPreviewCard.animate().cancel();
        menuBinding.contextMenuCard.animate().cancel();

        menuBinding.contextMenuScrim.setVisibility(View.VISIBLE);
        menuBinding.contextMenuScrim.setAlpha(0f);
        LiquidGlassHelper.applyBackdropBlur(callsBinding.callsContentContainer, true, 16f);

        menuBinding.contextPreviewCard.setAlpha(0f);
        menuBinding.contextPreviewCard.setScaleX(0.96f);
        menuBinding.contextPreviewCard.setScaleY(0.96f);
        menuBinding.contextMenuCard.setAlpha(0f);

        ViewTreeObserver vto = menuBinding.contextMenuCard.getViewTreeObserver();
        vto.addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
            @Override
            public boolean onPreDraw() {
                if (menuBinding.contextMenuCard.getViewTreeObserver().isAlive()) {
                    menuBinding.contextMenuCard.getViewTreeObserver().removeOnPreDrawListener(this);
                }
                if (!isShowing) {
                    return true;
                }
                int[] scrimLoc = new int[2];
                int[] rowLoc = new int[2];
                menuBinding.contextMenuScrim.getLocationInWindow(scrimLoc);
                anchorRow.getLocationInWindow(rowLoc);

                int rawTop = rowLoc[1] - scrimLoc[1];
                previewHeightPx = Math.max(anchorRow.getHeight(), dpToPx(62));

                int scrimHeight = menuBinding.contextMenuScrim.getHeight();
                if (scrimHeight <= 0) {
                    scrimHeight = callsBinding.getRoot().getHeight();
                }
                int topSafeMargin = dpToPx(12);
                int bottomClearance = (int) callsBinding.getRoot().getResources()
                        .getDimension(R.dimen.ios_list_bottom_clearance) + getSystemBottomInset();
                int maxPreviewTop = Math.max(topSafeMargin, scrimHeight - bottomClearance - previewHeightPx);
                previewTopPx = clamp(rawTop, topSafeMargin, maxPreviewTop);

                setTranslationYImmediate(menuBinding.contextPreviewCard, previewTopPx);
                positionMenuCardRelativeToPreview(false);
                animateShow();
                return true;
            }
        });
    }

    public void dismiss() {
        if (!isShowing) {
            return;
        }
        isShowing = false;
        activeCategory = null;
        backCallback.setEnabled(false);
        LiquidGlassHelper.applyBackdropBlur(callsBinding.callsContentContainer, false, 0f);

        menuBinding.contextMenuCard.animate()
                .scaleX(0.88f)
                .scaleY(0.88f)
                .alpha(0f)
                .setDuration(130)
                .setInterpolator(new DecelerateInterpolator(1.3f))
                .start();

        menuBinding.contextPreviewCard.animate()
                .scaleX(0.97f)
                .scaleY(0.97f)
                .alpha(0f)
                .setDuration(130)
                .start();

        menuBinding.contextMenuScrim.animate()
                .alpha(0f)
                .setDuration(140)
                .withEndAction(() -> {
                    if (!isShowing) {
                        menuBinding.contextMenuScrim.setVisibility(View.GONE);
                        menuBinding.contextPreviewCard.setScaleX(1f);
                        menuBinding.contextPreviewCard.setScaleY(1f);
                        menuBinding.contextMenuCard.setScaleX(1f);
                        menuBinding.contextMenuCard.setScaleY(1f);
                    }
                })
                .start();
    }

    public void dismissImmediate() {
        isShowing = false;
        activeCategory = null;
        backCallback.setEnabled(false);
        LiquidGlassHelper.applyBackdropBlur(callsBinding.callsContentContainer, false, 0f);

        menuBinding.contextMenuScrim.animate().cancel();
        menuBinding.contextPreviewCard.animate().cancel();
        menuBinding.contextMenuCard.animate().cancel();
        menuBinding.contextMenuScrim.setVisibility(View.GONE);
        menuBinding.contextMenuScrim.setAlpha(1f);
        menuBinding.contextPreviewCard.setScaleX(1f);
        menuBinding.contextPreviewCard.setScaleY(1f);
        menuBinding.contextPreviewCard.setAlpha(1f);
        menuBinding.contextMenuCard.setScaleX(1f);
        menuBinding.contextMenuCard.setScaleY(1f);
        menuBinding.contextMenuCard.setAlpha(1f);
    }

    public void setClassicMode(boolean classicMode) {
        this.classicMode = classicMode;
    }

    public void release() {
        dismissImmediate();
        backCallback.remove();
        activeItem = null;
    }

    private void bindPreviewRow(@NonNull CallLogItem item) {
        RecentsAdapter.bindRecentRowContent(menuBinding.contextPreviewRow, item, false, classicMode);
        menuBinding.contextPreviewRow.recentRowDivider.setVisibility(View.GONE);
        menuBinding.contextPreviewRow.getRoot().setClickable(false);
        menuBinding.contextPreviewRow.getRoot().setFocusable(false);
        menuBinding.contextPreviewRow.btnRecentCall.setClickable(false);
        menuBinding.contextPreviewRow.btnRecentCall.setFocusable(false);
    }

    private void resetToMainMenuImmediate() {
        menuBinding.contextMainMenu.setVisibility(View.VISIBLE);
        menuBinding.contextSubmenu.setVisibility(View.GONE);
        menuBinding.contextReminderMenu.setVisibility(View.GONE);
        menuBinding.contextUnknownMenu.setVisibility(View.GONE);
    }

    private void resetToUnknownMenuImmediate() {
        menuBinding.contextMainMenu.setVisibility(View.GONE);
        menuBinding.contextSubmenu.setVisibility(View.GONE);
        menuBinding.contextReminderMenu.setVisibility(View.GONE);
        menuBinding.contextUnknownMenu.setVisibility(View.VISIBLE);
    }

    private void bindReminderOptionsImmediate() {
        Context context = callsBinding.getRoot().getContext();
        activeReminderOptions = CallReminderHelper.buildPresetOptions(context);
        if (activeReminderOptions.length >= 3) {
            menuBinding.tvRemind1h.setText(activeReminderOptions[0].label);
            menuBinding.tvRemindTonight.setText(activeReminderOptions[1].label);
            menuBinding.tvRemindTomorrow.setText(activeReminderOptions[2].label);
        }
        menuBinding.contextMainMenu.setVisibility(View.GONE);
        menuBinding.contextSubmenu.setVisibility(View.GONE);
        menuBinding.contextUnknownMenu.setVisibility(View.GONE);
        menuBinding.contextReminderMenu.setVisibility(View.VISIBLE);
    }

    private void triggerReminderSelection(int index) {
        CallLogItem item = activeItem;
        CallReminderHelper.ReminderOption[] options = activeReminderOptions;
        dismiss();
        if (item != null && options != null && index >= 0 && index < options.length
                && reminderListener != null) {
            reminderListener.onReminderOptionSelected(item, options[index].triggerAtMillis);
        }
    }

    private void showMainMenu() {
        activeCategory = null;
        beginCardTransition();
        menuBinding.contextSubmenu.setVisibility(View.GONE);
        menuBinding.contextReminderMenu.setVisibility(View.GONE);
        menuBinding.contextMainMenu.setVisibility(View.VISIBLE);
        menuBinding.contextMenuCard.post(() -> {
            if (isShowing) {
                positionMenuCardRelativeToPreview(true);
            }
        });
    }

    private void showSubmenu(@NonNull ActionCategory category) {
        if (activeItem == null) {
            return;
        }
        activeCategory = category;

        int iconRes;
        int titleRes;
        if (category == ActionCategory.MESSAGE) {
            iconRes = R.drawable.ic_message_outline;
            titleRes = R.string.context_message;
            menuBinding.rowSubNativeApp.setVisibility(View.VISIBLE);
            menuBinding.tvSubNativeApp.setText(R.string.app_messages);
        } else if (category == ActionCategory.CALL) {
            iconRes = R.drawable.ic_phone_outline;
            titleRes = R.string.context_call;
            menuBinding.rowSubNativeApp.setVisibility(View.VISIBLE);
            menuBinding.tvSubNativeApp.setText(R.string.app_phone);
        } else {
            iconRes = R.drawable.ic_video_outline;
            titleRes = R.string.context_video;
            menuBinding.rowSubNativeApp.setVisibility(View.GONE);
        }

        menuBinding.ivSubHeaderIcon.setImageResource(iconRes);
        menuBinding.tvSubHeaderTitle.setText(titleRes);
        menuBinding.tvSubPhoneLabel.setText(R.string.label_mobile);

        String formattedNumber = PhoneFormatUtils.formatPhoneDisplay(activeItem.number);
        menuBinding.tvSubPhoneNumber.setText(
                TextUtils.isEmpty(formattedNumber) ? menuBinding.getRoot().getContext().getString(R.string.unknown) : formattedNumber);

        beginCardTransition();
        menuBinding.contextMainMenu.setVisibility(View.GONE);
        menuBinding.contextSubmenu.setVisibility(View.VISIBLE);
        menuBinding.contextMenuCard.post(() -> {
            if (isShowing) {
                positionMenuCardRelativeToPreview(true);
            }
        });
    }

    private void triggerAppAction(@NonNull AppTarget target) {
        CallLogItem item = activeItem;
        ActionCategory category = activeCategory;
        if (item == null || category == null) {
            return;
        }
        dispatchNativeOrExternalAction(item, category, target);
    }

    private void triggerDirectUnknownAction(@NonNull ActionCategory category) {
        CallLogItem item = activeItem;
        if (item == null) {
            return;
        }
        dispatchNativeOrExternalAction(item, category, AppTarget.NATIVE);
    }

    private void dispatchNativeOrExternalAction(
            @NonNull CallLogItem item,
            @NonNull ActionCategory category,
            @NonNull AppTarget target) {
        Context context = callsBinding.getRoot().getContext();
        Contact contact = contactResolver != null ? contactResolver.resolveContact(item) : null;
        dismiss();
        if (target == AppTarget.NATIVE && !TextUtils.isEmpty(item.number)) {
            if (category == ActionCategory.CALL) {
                ContactActionHelper.callContact(context, contact, item.number, false, onDefaultUpdated);
                return;
            }
            if (category == ActionCategory.MESSAGE) {
                ContactActionHelper.messageContact(context, contact, item.number, onDefaultUpdated);
                return;
            }
        }
        ExternalAppActionHelper.performAction(context, category, target, item.contactId, item.number);
    }

    private void dismissAndDelete() {
        CallLogItem target = activeItem;
        dismiss();
        if (target != null) {
            deleteListener.onDeleteRequested(target);
        }
    }

    private boolean isKnownContact(@NonNull CallLogItem item) {
        if (contactResolver != null && contactResolver.resolveContact(item) != null) {
            return true;
        }
        return item.contactId > 0;
    }

    private void beginCardTransition() {
        TransitionSet set = new TransitionSet()
                .addTransition(new ChangeBounds())
                .addTransition(new Fade())
                .setDuration(170)
                .setInterpolator(new DecelerateInterpolator(1.4f));
        TransitionManager.beginDelayedTransition(menuBinding.contextMenuCard, set);
    }

    private void positionMenuCardRelativeToPreview(boolean animateY) {
        int scrimHeight = menuBinding.contextMenuScrim.getHeight();
        int menuHeight = menuBinding.contextMenuCard.getHeight();
        if (scrimHeight <= 0 || menuHeight <= 0) {
            return;
        }

        int topSafeMargin = dpToPx(12);
        int gapPx = dpToPx(10);
        int bottomClearance = (int) callsBinding.getRoot().getResources()
                .getDimension(R.dimen.ios_list_bottom_clearance) + getSystemBottomInset();
        int maxMenuTop = Math.max(topSafeMargin, scrimHeight - bottomClearance - menuHeight);

        int targetY;
        int aboveTop = previewTopPx - gapPx - menuHeight;
        if (aboveTop >= topSafeMargin) {
            placedAbovePreview = true;
            targetY = Math.min(aboveTop, maxMenuTop);
        } else {
            placedAbovePreview = false;
            int belowTop = previewTopPx + previewHeightPx + gapPx;
            targetY = clamp(belowTop, topSafeMargin, maxMenuTop);
        }

        if (animateY) {
            menuBinding.contextMenuCard.animate()
                    .translationY(targetY)
                    .setDuration(170)
                    .setInterpolator(new DecelerateInterpolator(1.4f))
                    .start();
        } else {
            setTranslationYImmediate(menuBinding.contextMenuCard, targetY);
        }
    }

    private void animateShow() {
        menuBinding.contextMenuScrim.animate()
                .alpha(1f)
                .setDuration(170)
                .start();

        menuBinding.contextPreviewCard.animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(200)
                .setInterpolator(new OvershootInterpolator(0.95f))
                .start();

        float pivotX = menuBinding.contextMenuCard.getWidth() * 0.85f;
        float pivotY = placedAbovePreview ? menuBinding.contextMenuCard.getHeight() : 0f;
        menuBinding.contextMenuCard.setPivotX(pivotX);
        menuBinding.contextMenuCard.setPivotY(pivotY);
        menuBinding.contextMenuCard.setScaleX(0.80f);
        menuBinding.contextMenuCard.setScaleY(0.80f);
        menuBinding.contextMenuCard.animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(220)
                .setInterpolator(new OvershootInterpolator(1.05f))
                .start();
    }

    private void setTranslationYImmediate(@NonNull View view, float translationY) {
        view.setTranslationY(translationY);
    }

    private int getSystemBottomInset() {
        WindowInsetsCompat rootInsets = ViewCompat.getRootWindowInsets(callsBinding.getRoot());
        return rootInsets != null
                ? rootInsets.getInsets(WindowInsetsCompat.Type.systemBars()).bottom
                : 0;
    }

    private int dpToPx(int dp) {
        return Math.round(dp * callsBinding.getRoot().getResources().getDisplayMetrics().density);
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}
