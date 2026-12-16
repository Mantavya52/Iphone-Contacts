package com.example.iphonecontacts.ui.onboarding;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.RecyclerView;

import com.example.iphonecontacts.R;
import com.example.iphonecontacts.databinding.ItemLanguageOnboardingRowBinding;
import com.example.iphonecontacts.util.AppLanguageStore;
import com.example.iphonecontacts.util.IosAnimHelper;

/**
 * Adapter displaying the supported languages with country flags, Liquid Glass cards,
 * rounded-square selection indicators, and a tapping hand guide on the first row.
 */
public class LanguageSelectionAdapter
        extends RecyclerView.Adapter<LanguageSelectionAdapter.LanguageViewHolder> {

    public interface OnLanguageClickListener {
        void onLanguageSelected(int position);
    }

    private final AppLanguageStore.Language[] languages;
    private final OnLanguageClickListener listener;

    private int selectedPosition = RecyclerView.NO_POSITION;
    private boolean showHandGuide = true;
    @Nullable
    private LanguageViewHolder activeHandHolder;

    public LanguageSelectionAdapter(
            @NonNull AppLanguageStore.Language[] languages,
            @NonNull OnLanguageClickListener listener) {
        this.languages = languages;
        this.listener = listener;
    }

    public void setSelectionState(int selectedPosition, boolean showHandGuide) {
        int previousSelected = this.selectedPosition;
        boolean hadHandGuide = this.showHandGuide;
        this.selectedPosition = selectedPosition;
        this.showHandGuide = showHandGuide;

        if (hadHandGuide && !showHandGuide && activeHandHolder != null) {
            activeHandHolder.stopHandAnimation(true);
            activeHandHolder = null;
        }
        if (previousSelected != RecyclerView.NO_POSITION && previousSelected != selectedPosition) {
            notifyItemChanged(previousSelected);
        }
        if (selectedPosition != RecyclerView.NO_POSITION) {
            notifyItemChanged(selectedPosition);
        }
        if (hadHandGuide != showHandGuide && selectedPosition != 0) {
            notifyItemChanged(0);
        }
    }

    public void releaseAnimations() {
        if (activeHandHolder != null) {
            activeHandHolder.stopHandAnimation(false);
            activeHandHolder = null;
        }
    }

    @NonNull
    @Override
    public LanguageViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        ItemLanguageOnboardingRowBinding binding = ItemLanguageOnboardingRowBinding.inflate(
                LayoutInflater.from(parent.getContext()), parent, false);
        return new LanguageViewHolder(binding);
    }

    @Override
    public void onBindViewHolder(@NonNull LanguageViewHolder holder, int position) {
        holder.bind(languages[position], position == selectedPosition, position == 0 && showHandGuide);
        if (position == 0 && showHandGuide) {
            activeHandHolder = holder;
        } else if (activeHandHolder == holder) {
            activeHandHolder = null;
        }
    }

    @Override
    public void onViewRecycled(@NonNull LanguageViewHolder holder) {
        super.onViewRecycled(holder);
        holder.stopHandAnimation(false);
        if (activeHandHolder == holder) {
            activeHandHolder = null;
        }
    }

    @Override
    public void onDetachedFromRecyclerView(@NonNull RecyclerView recyclerView) {
        super.onDetachedFromRecyclerView(recyclerView);
        releaseAnimations();
    }

    @Override
    public int getItemCount() {
        return languages.length;
    }

    class LanguageViewHolder extends RecyclerView.ViewHolder {

        private final ItemLanguageOnboardingRowBinding binding;
        @Nullable
        private AnimatorSet handAnimatorSet;
        private boolean animCancelled = false;

        LanguageViewHolder(@NonNull ItemLanguageOnboardingRowBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
            IosAnimHelper.applySpringTouch(binding.languageRowCard);
        }

        void bind(
                @NonNull AppLanguageStore.Language language,
                boolean isSelected,
                boolean showGuide) {
            binding.ivLanguageFlag.setImageResource(language.flagRes);
            binding.tvLanguageName.setText(language.nativeName);

            binding.languageRowCard.setBackgroundResource(
                    isSelected ? R.drawable.bg_glass_style_card_selected : R.drawable.bg_glass_list_row);
            binding.checkboxContainer.setBackgroundResource(
                    isSelected
                            ? R.drawable.bg_language_checkbox_selected
                            : R.drawable.bg_language_checkbox_unselected);
            binding.ivCheckboxCheck.setVisibility(isSelected ? View.VISIBLE : View.GONE);

            binding.languageRowCard.setOnClickListener(v -> {
                int pos = getBindingAdapterPosition();
                if (pos != RecyclerView.NO_POSITION) {
                    listener.onLanguageSelected(pos);
                }
            });

            if (showGuide) {
                startHandAnimation();
            } else {
                stopHandAnimation(false);
            }
        }

        private void startHandAnimation() {
            stopHandAnimation(false);
            animCancelled = false;
            binding.tapHandContainer.setVisibility(View.VISIBLE);
            binding.tapHandContainer.setAlpha(1f);

            float density = binding.getRoot().getResources().getDisplayMetrics().density;
            float offset = 4f * density;

            binding.ivTapHand.setTranslationX(offset);
            binding.ivTapHand.setTranslationY(offset);
            binding.ivTapHand.setScaleX(1f);
            binding.ivTapHand.setScaleY(1f);
            binding.tapRippleDot.setScaleX(0.75f);
            binding.tapRippleDot.setScaleY(0.75f);
            binding.tapRippleDot.setAlpha(0.75f);
            binding.tapRippleRing.setScaleX(0.35f);
            binding.tapRippleRing.setScaleY(0.35f);
            binding.tapRippleRing.setAlpha(0f);

            // 1. Hand moves down-left and presses in
            AnimatorSet pressDown = new AnimatorSet();
            pressDown.playTogether(
                    ObjectAnimator.ofFloat(binding.ivTapHand, View.TRANSLATION_X, offset, 0f),
                    ObjectAnimator.ofFloat(binding.ivTapHand, View.TRANSLATION_Y, offset, 0f),
                    ObjectAnimator.ofFloat(binding.ivTapHand, View.SCALE_X, 1f, 0.87f),
                    ObjectAnimator.ofFloat(binding.ivTapHand, View.SCALE_Y, 1f, 0.87f),
                    ObjectAnimator.ofFloat(binding.tapRippleDot, View.SCALE_X, 0.75f, 1.15f),
                    ObjectAnimator.ofFloat(binding.tapRippleDot, View.SCALE_Y, 0.75f, 1.15f),
                    ObjectAnimator.ofFloat(binding.tapRippleDot, View.ALPHA, 0.75f, 1f));
            pressDown.setDuration(260L);
            pressDown.setInterpolator(new DecelerateInterpolator(1.4f));

            // 2. Blue concentric ripple expands from fingertip while hand lifts back
            AnimatorSet rippleExpand = new AnimatorSet();
            rippleExpand.playTogether(
                    ObjectAnimator.ofFloat(binding.tapRippleRing, View.SCALE_X, 0.35f, 1.7f),
                    ObjectAnimator.ofFloat(binding.tapRippleRing, View.SCALE_Y, 0.35f, 1.7f),
                    ObjectAnimator.ofFloat(binding.tapRippleRing, View.ALPHA, 0.95f, 0f));
            rippleExpand.setDuration(520L);
            rippleExpand.setInterpolator(new DecelerateInterpolator(1.5f));

            AnimatorSet release = new AnimatorSet();
            release.playTogether(
                    ObjectAnimator.ofFloat(binding.ivTapHand, View.TRANSLATION_X, 0f, offset),
                    ObjectAnimator.ofFloat(binding.ivTapHand, View.TRANSLATION_Y, 0f, offset),
                    ObjectAnimator.ofFloat(binding.ivTapHand, View.SCALE_X, 0.87f, 1f),
                    ObjectAnimator.ofFloat(binding.ivTapHand, View.SCALE_Y, 0.87f, 1f),
                    ObjectAnimator.ofFloat(binding.tapRippleDot, View.SCALE_X, 1.15f, 0.75f),
                    ObjectAnimator.ofFloat(binding.tapRippleDot, View.SCALE_Y, 1.15f, 0.75f),
                    ObjectAnimator.ofFloat(binding.tapRippleDot, View.ALPHA, 1f, 0.75f));
            release.setDuration(260L);
            release.setInterpolator(new OvershootInterpolator(1.1f));

            AnimatorSet tapEffect = new AnimatorSet();
            tapEffect.playTogether(rippleExpand, release);

            ValueAnimator pause = ValueAnimator.ofFloat(0f, 1f);
            pause.setDuration(360L);

            AnimatorSet cycle = new AnimatorSet();
            cycle.playSequentially(pressDown, tapEffect, pause);
            cycle.addListener(new AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(Animator animation) {
                    if (!animCancelled && binding.tapHandContainer.isAttachedToWindow()) {
                        cycle.start();
                    }
                }
            });
            handAnimatorSet = cycle;
            cycle.start();
        }

        void stopHandAnimation(boolean animateFadeOut) {
            animCancelled = true;
            if (handAnimatorSet != null) {
                handAnimatorSet.removeAllListeners();
                handAnimatorSet.cancel();
                handAnimatorSet = null;
            }
            if (animateFadeOut && binding.tapHandContainer.getVisibility() == View.VISIBLE) {
                binding.tapHandContainer.animate()
                        .alpha(0f)
                        .setDuration(140L)
                        .withEndAction(() -> {
                            binding.tapHandContainer.setVisibility(View.GONE);
                            binding.tapHandContainer.setAlpha(1f);
                        })
                        .start();
            } else {
                binding.tapHandContainer.animate().cancel();
                binding.tapHandContainer.setVisibility(View.GONE);
                binding.tapHandContainer.setAlpha(1f);
            }
        }
    }
}
