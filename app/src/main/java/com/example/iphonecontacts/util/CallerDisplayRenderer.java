package com.example.iphonecontacts.util;

import android.content.Context;
import android.graphics.Typeface;
import android.net.Uri;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.bumptech.glide.Glide;
import com.example.iphonecontacts.R;

import java.util.Locale;

/**
 * Shared renderer for the 6 Caller Display Info layouts (Apple default, Minimal, Horizon,
 * Simple, Compact, Blueberry). Binds {@link R.layout#view_caller_display_stage} identically
 * across the Customize Call miniature preview, full-screen preview, and {@code InCallActivity}.
 */
public final class CallerDisplayRenderer {

    private CallerDisplayRenderer() {
    }

    public static void bind(
            @NonNull View stageRoot,
            @NonNull CallerDisplayConfig config,
            @NonNull String displayName,
            @NonNull String statusText,
            @Nullable String photoUri,
            @Nullable String phoneNumber,
            @Nullable String simLabel,
            float scale,
            boolean isPreview) {
        Context context = stageRoot.getContext();
        float density = context.getResources().getDisplayMetrics().density;

        LinearLayout centeredContainer = stageRoot.findViewById(R.id.caller_stage_centered);
        LinearLayout compactContainer = stageRoot.findViewById(R.id.caller_stage_compact);

        String resolvedName = TextUtils.isEmpty(displayName) ? context.getString(R.string.unknown) : displayName;
        String resolvedStatus = TextUtils.isEmpty(statusText)
                ? context.getString(R.string.caller_display_sample_status)
                : statusText;
        String resolvedSim = !TextUtils.isEmpty(simLabel)
                ? simLabel
                : context.getString(R.string.caller_display_sim_fallback);
        boolean hasDistinctNumber = !TextUtils.isEmpty(phoneNumber)
                && !phoneNumber.trim().equalsIgnoreCase(resolvedName.trim());

        if (config.style == CallerDisplayConfig.DisplayStyle.COMPACT) {
            centeredContainer.setVisibility(View.GONE);
            compactContainer.setVisibility(View.VISIBLE);
            bindCompact(
                    compactContainer,
                    config,
                    resolvedName,
                    resolvedStatus,
                    photoUri,
                    hasDistinctNumber ? phoneNumber : null,
                    resolvedSim,
                    scale,
                    density);
            return;
        }

        compactContainer.setVisibility(View.GONE);
        centeredContainer.setVisibility(View.VISIBLE);
        bindCentered(
                centeredContainer,
                config,
                resolvedName,
                resolvedStatus,
                photoUri,
                hasDistinctNumber ? phoneNumber : null,
                resolvedSim,
                scale,
                density,
                isPreview);
    }

    private static void bindCentered(
            @NonNull LinearLayout root,
            @NonNull CallerDisplayConfig config,
            @NonNull String displayName,
            @NonNull String statusText,
            @Nullable String photoUri,
            @Nullable String phoneNumber,
            @NonNull String simLabel,
            float scale,
            float density,
            boolean isPreview) {
        TextView tvStatusTop = root.findViewById(R.id.tv_stage_status_top);
        FrameLayout flAvatar = root.findViewById(R.id.fl_stage_avatar);
        TextView tvMonogram = root.findViewById(R.id.tv_stage_monogram);
        ImageView ivPhoto = root.findViewById(R.id.iv_stage_photo);
        TextView tvName = root.findViewById(R.id.tv_stage_name);
        TextView tvStatusBottom = root.findViewById(R.id.tv_stage_status_bottom);
        TextView tvNumber = root.findViewById(R.id.tv_stage_number);
        LinearLayout llSimRow = root.findViewById(R.id.ll_stage_sim_row);
        ImageView ivSimIcon = root.findViewById(R.id.iv_stage_sim_icon);
        TextView tvSimLabel = root.findViewById(R.id.tv_stage_sim_label);

        CallerDisplayConfig.DisplayStyle style = config.style;
        boolean isMinimal = style == CallerDisplayConfig.DisplayStyle.MINIMAL;
        boolean isHorizon = style == CallerDisplayConfig.DisplayStyle.HORIZON;
        boolean isSimple = style == CallerDisplayConfig.DisplayStyle.SIMPLE;
        boolean isBlueberry = style == CallerDisplayConfig.DisplayStyle.BLUEBERRY;
        boolean isApple = style == CallerDisplayConfig.DisplayStyle.APPLE;

        // 1. Order of Status (Minimal places Status below Name; all others place Status on top).
        if (isMinimal) {
            tvStatusTop.setVisibility(View.GONE);
            tvStatusBottom.setVisibility(View.VISIBLE);
            tvStatusBottom.setText(statusText);
            tvStatusBottom.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f * scale);
            setTopMargin(tvStatusBottom, Math.round(6f * scale * density));
        } else {
            tvStatusBottom.setVisibility(View.GONE);
            tvStatusTop.setVisibility(View.VISIBLE);
            tvStatusTop.setText(statusText);
            tvStatusTop.setTextSize(TypedValue.COMPLEX_UNIT_SP, (isApple ? 16f : 15f) * scale);
        }

        // 2. Avatar / Photo placement & visibility.
        // Note: In Apple live calls without a contact photo, preserve original Apple look (no circle).
        boolean hasPhoto = !TextUtils.isEmpty(photoUri);
        boolean shouldShowAvatar = config.showPhoto && (!isApple || hasPhoto || isPreview);
        if (shouldShowAvatar) {
            flAvatar.setVisibility(View.VISIBLE);
            float avatarDp = isApple ? 84f : (isSimple ? 58f : 62f);
            int avatarPx = Math.round(avatarDp * scale * density);
            ViewGroup.MarginLayoutParams avatarLp =
                    (ViewGroup.MarginLayoutParams) flAvatar.getLayoutParams();
            avatarLp.width = avatarPx;
            avatarLp.height = avatarPx;
            avatarLp.topMargin = Math.round((isMinimal ? 0f : 12f) * scale * density);
            avatarLp.bottomMargin = Math.round(10f * scale * density);
            flAvatar.setLayoutParams(avatarLp);
            bindAvatarVisual(flAvatar.getContext(), ivPhoto, tvMonogram, photoUri, displayName, 24f * scale);
        } else {
            flAvatar.setVisibility(View.GONE);
            Glide.with(ivPhoto.getContext()).clear(ivPhoto);
        }

        // Reorder photo before/after status_top for Apple vs Horizon/Simple/Blueberry cleanly:
        // In XML: status_top -> avatar -> name -> status_bottom -> number -> sim_row.
        // For Apple, photo sits on top of status_top; for Horizon/Simple/Blueberry, status_top sits on top of avatar.
        int desiredAvatarIndex = isApple ? 0 : 1;
        if (root.indexOfChild(flAvatar) != desiredAvatarIndex) {
            root.removeView(flAvatar);
            root.addView(flAvatar, desiredAvatarIndex);
        }
        if (isApple && shouldShowAvatar) {
            setTopMargin(flAvatar, 0);
            setBottomMargin(flAvatar, Math.round(12f * scale * density));
            setTopMargin(tvName, Math.round(4f * scale * density));
        } else {
            setTopMargin(tvName, Math.round((isMinimal ? 0f : 6f) * scale * density));
        }

        // 3. Name typography per style.
        if (isHorizon) {
            tvName.setText(displayName.toUpperCase(Locale.getDefault()));
            tvName.setTypeface(Typeface.DEFAULT_BOLD);
            tvName.setLetterSpacing(0.04f);
            tvName.setTextSize(TypedValue.COMPLEX_UNIT_SP, 28f * scale);
        } else if (isBlueberry) {
            tvName.setText(displayName);
            tvName.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            tvName.setLetterSpacing(-0.01f);
            tvName.setTextSize(TypedValue.COMPLEX_UNIT_SP, 28f * scale);
        } else if (isSimple) {
            tvName.setText(displayName);
            tvName.setTypeface(Typeface.DEFAULT_BOLD);
            tvName.setLetterSpacing(-0.01f);
            tvName.setTextSize(TypedValue.COMPLEX_UNIT_SP, 25f * scale);
        } else {
            tvName.setText(displayName);
            tvName.setTypeface(Typeface.DEFAULT_BOLD);
            tvName.setLetterSpacing(-0.02f);
            tvName.setTextSize(TypedValue.COMPLEX_UNIT_SP, 31f * scale);
        }

        // 4. Phone Number.
        if (config.showNumber && !TextUtils.isEmpty(phoneNumber)) {
            tvNumber.setVisibility(View.VISIBLE);
            tvNumber.setText(phoneNumber);
            tvNumber.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f * scale);
            setTopMargin(tvNumber, Math.round(5f * scale * density));
        } else {
            tvNumber.setVisibility(View.GONE);
        }

        // 5. SIM Card Row.
        if (config.showSim) {
            llSimRow.setVisibility(View.VISIBLE);
            tvSimLabel.setText(simLabel);
            tvSimLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f * scale);
            int simIconPx = Math.round(14f * scale * density);
            ViewGroup.MarginLayoutParams iconLp =
                    (ViewGroup.MarginLayoutParams) ivSimIcon.getLayoutParams();
            iconLp.width = simIconPx;
            iconLp.height = simIconPx;
            iconLp.setMarginEnd(Math.round(6f * scale * density));
            ivSimIcon.setLayoutParams(iconLp);
            setTopMargin(llSimRow, Math.round(8f * scale * density));
        } else {
            llSimRow.setVisibility(View.GONE);
        }
    }

    private static void bindCompact(
            @NonNull LinearLayout root,
            @NonNull CallerDisplayConfig config,
            @NonNull String displayName,
            @NonNull String statusText,
            @Nullable String photoUri,
            @Nullable String phoneNumber,
            @NonNull String simLabel,
            float scale,
            float density) {
        TextView tvStatus = root.findViewById(R.id.tv_compact_status);
        FrameLayout flAvatar = root.findViewById(R.id.fl_compact_avatar);
        TextView tvMonogram = root.findViewById(R.id.tv_compact_monogram);
        ImageView ivPhoto = root.findViewById(R.id.iv_compact_photo);
        TextView tvName = root.findViewById(R.id.tv_compact_name);
        TextView tvNumber = root.findViewById(R.id.tv_compact_number);
        LinearLayout llSimRow = root.findViewById(R.id.ll_compact_sim_row);
        ImageView ivSimIcon = root.findViewById(R.id.iv_compact_sim_icon);
        TextView tvSimLabel = root.findViewById(R.id.tv_compact_sim_label);

        tvStatus.setText(statusText);
        tvStatus.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f * scale);

        if (config.showPhoto) {
            flAvatar.setVisibility(View.VISIBLE);
            int avatarPx = Math.round(52f * scale * density);
            ViewGroup.MarginLayoutParams avatarLp =
                    (ViewGroup.MarginLayoutParams) flAvatar.getLayoutParams();
            avatarLp.width = avatarPx;
            avatarLp.height = avatarPx;
            avatarLp.setMarginEnd(Math.round(14f * scale * density));
            flAvatar.setLayoutParams(avatarLp);
            bindAvatarVisual(flAvatar.getContext(), ivPhoto, tvMonogram, photoUri, displayName, 21f * scale);
        } else {
            flAvatar.setVisibility(View.GONE);
            Glide.with(ivPhoto.getContext()).clear(ivPhoto);
        }

        tvName.setText(displayName);
        tvName.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f * scale);

        if (config.showNumber && !TextUtils.isEmpty(phoneNumber)) {
            tvNumber.setVisibility(View.VISIBLE);
            tvNumber.setText(phoneNumber);
            tvNumber.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f * scale);
        } else {
            tvNumber.setVisibility(View.GONE);
        }

        if (config.showSim) {
            llSimRow.setVisibility(View.VISIBLE);
            tvSimLabel.setText(simLabel);
            tvSimLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f * scale);
            int simIconPx = Math.round(13f * scale * density);
            ViewGroup.MarginLayoutParams iconLp =
                    (ViewGroup.MarginLayoutParams) ivSimIcon.getLayoutParams();
            iconLp.width = simIconPx;
            iconLp.height = simIconPx;
            iconLp.setMarginEnd(Math.round(6f * scale * density));
            ivSimIcon.setLayoutParams(iconLp);
            setTopMargin(llSimRow, Math.round(10f * scale * density));
        } else {
            llSimRow.setVisibility(View.GONE);
        }
    }

    private static void bindAvatarVisual(
            @NonNull Context context,
            @NonNull ImageView ivPhoto,
            @NonNull TextView tvMonogram,
            @Nullable String photoUri,
            @NonNull String displayName,
            float monogramSp) {
        if (!TextUtils.isEmpty(photoUri)) {
            tvMonogram.setVisibility(View.GONE);
            ivPhoto.setVisibility(View.VISIBLE);
            Glide.with(context)
                    .load(Uri.parse(photoUri))
                    .circleCrop()
                    .into(ivPhoto);
        } else {
            Glide.with(context).clear(ivPhoto);
            ivPhoto.setVisibility(View.GONE);
            tvMonogram.setVisibility(View.VISIBLE);
            tvMonogram.setText(extractInitial(displayName));
            tvMonogram.setTextSize(TypedValue.COMPLEX_UNIT_SP, monogramSp);
        }
    }

    @NonNull
    private static String extractInitial(@NonNull String name) {
        String trimmed = name.trim();
        for (int i = 0; i < trimmed.length(); i++) {
            char c = trimmed.charAt(i);
            if (Character.isLetterOrDigit(c)) {
                return String.valueOf(Character.toUpperCase(c));
            }
        }
        return "?";
    }

    private static void setTopMargin(@NonNull View view, int topMarginPx) {
        ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) view.getLayoutParams();
        if (lp.topMargin != topMarginPx) {
            lp.topMargin = topMarginPx;
            view.setLayoutParams(lp);
        }
    }

    private static void setBottomMargin(@NonNull View view, int bottomMarginPx) {
        ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) view.getLayoutParams();
        if (lp.bottomMargin != bottomMarginPx) {
            lp.bottomMargin = bottomMarginPx;
            view.setLayoutParams(lp);
        }
    }
}
