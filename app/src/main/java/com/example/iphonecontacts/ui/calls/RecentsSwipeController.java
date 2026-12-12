package com.example.iphonecontacts.ui.calls;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.graphics.Rect;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.Interpolator;
import android.view.animation.PathInterpolator;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.RecyclerView;

import com.example.iphonecontacts.data.model.CallLogItem;
import com.example.iphonecontacts.databinding.ItemCallRecentBinding;

/**
 * Handles iOS 26 style horizontal left-swipe actions on Recent call rows in {@link CallsFragment}:
 * - Partial left swipe snaps open to reveal circular Remind Me (blue) and Delete (red) buttons.
 * - Full left swipe past ~65% row width morphs to Delete with haptic tick and removes on release.
 */
public final class RecentsSwipeController {

    public interface SwipeActionListener {
        void onSwipeDeleteTriggered(@NonNull CallLogItem item);
    }

    private static final float BUTTON_SIZE_DP = 44f;
    private static final float OPEN_WIDTH_DP = 126f;
    private static final float STRETCH_TRANSITION_DP = 64f;
    private static final float TRAILING_GAP_DP = 28f;
    private static final float FULL_SWIPE_RATIO = 0.65f;
    private static final float SNAP_OPEN_RATIO = 0.42f;
    private static final long SNAP_DURATION_MS = 230L;
    private static final long MORPH_DURATION_MS = 150L;
    private static final long DELETE_SLIDE_DURATION_MS = 175L;

    private final RecyclerView recyclerView;
    private final RecentsAdapter adapter;
    private final SwipeActionListener listener;
    private final float density;
    private final float buttonSizePx;
    private final float openWidthPx;
    private final float stretchTransitionPx;
    private final float trailingGapPx;
    private final int touchSlop;
    private final Interpolator springEaseOut = new PathInterpolator(0.22f, 1.0f, 0.36f, 1.0f);
    private final Interpolator deleteEaseOut = new DecelerateInterpolator(1.4f);

    private boolean enabled = true;
    private boolean inputPaused = false;
    private boolean attached = false;

    @Nullable
    private RecentsAdapter.RecentHolder openHolder;
    @Nullable
    private Long openItemId;

    @Nullable
    private RecentsAdapter.RecentHolder activeHolder;
    @Nullable
    private CallLogItem activeItem;
    @Nullable
    private VelocityTracker velocityTracker;

    private boolean isTracking = false;
    private boolean isDragging = false;
    private boolean fullSwipeActive = false;
    private boolean closedAnotherRowOnDown = false;
    private float downX;
    private float downY;
    private float startTx;
    private float fullSwipeMorph = 0f;

    @Nullable
    private ValueAnimator snapAnimator;
    @Nullable
    private ValueAnimator morphAnimator;
    @Nullable
    private ValueAnimator deleteAnimator;

    private final RecyclerView.OnItemTouchListener itemTouchListener =
            new RecyclerView.OnItemTouchListener() {
                @Override
                public boolean onInterceptTouchEvent(@NonNull RecyclerView rv, @NonNull MotionEvent e) {
                    return handleInterceptTouch(rv, e);
                }

                @Override
                public void onTouchEvent(@NonNull RecyclerView rv, @NonNull MotionEvent e) {
                    handleTouchEvent(e);
                }

                @Override
                public void onRequestDisallowInterceptTouchEvent(boolean disallowIntercept) {
                    if (disallowIntercept && !isDragging) {
                        cancelActiveDrag(true);
                    }
                }
            };

    private final RecyclerView.OnScrollListener scrollListener = new RecyclerView.OnScrollListener() {
        @Override
        public void onScrollStateChanged(@NonNull RecyclerView rv, int newState) {
            if (newState == RecyclerView.SCROLL_STATE_DRAGGING && openHolder != null) {
                closeOpenRow(true);
            }
        }
    };

    public RecentsSwipeController(
            @NonNull RecyclerView recyclerView,
            @NonNull RecentsAdapter adapter,
            @NonNull SwipeActionListener listener) {
        this.recyclerView = recyclerView;
        this.adapter = adapter;
        this.listener = listener;
        this.density = recyclerView.getResources().getDisplayMetrics().density;
        this.buttonSizePx = BUTTON_SIZE_DP * density;
        this.openWidthPx = OPEN_WIDTH_DP * density;
        this.stretchTransitionPx = STRETCH_TRANSITION_DP * density;
        this.trailingGapPx = TRAILING_GAP_DP * density;
        this.touchSlop = ViewConfiguration.get(recyclerView.getContext()).getScaledTouchSlop();
    }

    public void attach() {
        if (attached) {
            return;
        }
        attached = true;
        recyclerView.addOnItemTouchListener(itemTouchListener);
        recyclerView.addOnScrollListener(scrollListener);
    }

    public void detach() {
        if (!attached) {
            return;
        }
        attached = false;
        recyclerView.removeOnItemTouchListener(itemTouchListener);
        recyclerView.removeOnScrollListener(scrollListener);
        cancelAllAnimators();
        recycleVelocityTracker();
        openHolder = null;
        openItemId = null;
        activeHolder = null;
        activeItem = null;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
        if (!enabled) {
            cancelActiveDrag(true);
            closeOpenRow(true);
        }
    }

    /**
     * Pauses swipe input without closing an already-open row (used while a row-anchored popover is open).
     */
    public void setInputPaused(boolean paused) {
        this.inputPaused = paused;
        if (paused) {
            cancelActiveDrag(false);
        }
    }

    public boolean hasOpenRow() {
        return openHolder != null || openItemId != null;
    }

    /**
     * If any row is currently snapped open, closes it and returns true.
     */
    public boolean closeIfOpen() {
        if (openHolder != null) {
            closeOpenRow(true);
            closedAnotherRowOnDown = false;
            return true;
        }
        if (closedAnotherRowOnDown) {
            closedAnotherRowOnDown = false;
            return true;
        }
        return false;
    }

    public void closeOpenRow(boolean animate) {
        RecentsAdapter.RecentHolder target = openHolder;
        openHolder = null;
        openItemId = null;
        if (target == null) {
            return;
        }
        if (animate) {
            animateToPosition(target, 0f, false, null);
        } else {
            cancelSnapAnimator();
            cancelMorphAnimator();
            fullSwipeActive = false;
            fullSwipeMorph = 0f;
            resetHolderSwipeState(target);
        }
    }

    /**
     * Animates the row for the given item off-screen to the left and invokes the delete callback.
     */
    public void animateDeleteItem(@NonNull CallLogItem item) {
        RecentsAdapter.RecentHolder target = openHolder;
        if (target == null || !isHolderBoundToItem(target, item)) {
            target = findHolderForItem(item);
        }
        if (target == null) {
            openHolder = null;
            openItemId = null;
            listener.onSwipeDeleteTriggered(item);
            return;
        }
        animateDeleteHolder(target, item);
    }

    /**
     * Resets all swipe-related views and transforms on a ViewHolder (used on bind/recycle).
     */
    public static void resetHolderSwipeState(@NonNull RecentsAdapter.RecentHolder holder) {
        ItemCallRecentBinding b = holder.binding;
        b.getRoot().setAlpha(1f);
        b.recentRowBody.setTranslationX(0f);
        b.recentRowBody.setAlpha(1f);
        b.recentRowDivider.setTranslationX(0f);
        b.recentRowDivider.setAlpha(1f);
        b.swipeActionsContainer.setVisibility(View.GONE);
        b.swipeActionsContainer.setAlpha(1f);
        b.swipeActionsContainer.setClipBounds(null);
        b.btnSwipeRemind.setScaleX(1f);
        b.btnSwipeRemind.setScaleY(1f);
        b.btnSwipeRemind.setAlpha(1f);
        b.btnSwipeRemind.setTranslationX(0f);
        b.swipeDeleteCapsule.reset();
        b.btnSwipeDelete.setScaleX(1f);
        b.btnSwipeDelete.setScaleY(1f);
        b.btnSwipeDelete.setAlpha(1f);
        b.btnSwipeDelete.setTranslationX(0f);
        b.ivSwipeDeleteIcon.setTranslationX(0f);
        b.ivSwipeDeleteIcon.setScaleX(1f);
        b.ivSwipeDeleteIcon.setScaleY(1f);
        b.ivSwipeDeleteIcon.setAlpha(1f);
    }

    private boolean handleInterceptTouch(@NonNull RecyclerView rv, @NonNull MotionEvent e) {
        if (inputPaused) {
            return false;
        }
        if (!enabled || (deleteAnimator != null && deleteAnimator.isRunning())) {
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                closeOpenRow(true);
            }
            return false;
        }

        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                isTracking = false;
                isDragging = false;
                closedAnotherRowOnDown = false;
                activeHolder = null;
                activeItem = null;

                if (rv.getScrollState() != RecyclerView.SCROLL_STATE_IDLE) {
                    closeOpenRow(true);
                    return false;
                }

                View child = rv.findChildViewUnder(e.getX(), e.getY());
                if (child == null) {
                    closeOpenRow(true);
                    return false;
                }
                RecyclerView.ViewHolder vh = rv.getChildViewHolder(child);
                if (!(vh instanceof RecentsAdapter.RecentHolder)) {
                    closeOpenRow(true);
                    return false;
                }

                RecentsAdapter.RecentHolder rh = (RecentsAdapter.RecentHolder) vh;
                if (e.getY() > rh.itemView.getTop() + rh.binding.recentRowBody.getBottom()) {
                    closeOpenRow(true);
                    return false;
                }
                int pos = rh.getBindingAdapterPosition();
                CallLogItem item = adapter.getCallItemAt(pos);
                if (item == null) {
                    closeOpenRow(true);
                    return false;
                }

                if (openHolder != null && openHolder != rh) {
                    closedAnotherRowOnDown = true;
                    closeOpenRow(true);
                }

                cancelSnapAnimator();
                downX = e.getX();
                downY = e.getY();
                startTx = rh.binding.recentRowBody.getTranslationX();
                activeHolder = rh;
                activeItem = item;
                isTracking = true;
                fullSwipeActive = isPastFullSwipe(rh, -startTx);
                fullSwipeMorph = fullSwipeActive ? 1f : 0f;
                return false;
            }

            case MotionEvent.ACTION_MOVE: {
                if (!isTracking || activeHolder == null) {
                    return false;
                }
                float dx = e.getX() - downX;
                float dy = e.getY() - downY;

                if (Math.abs(dy) > touchSlop && Math.abs(dy) > Math.abs(dx)) {
                    isTracking = false;
                    if (openHolder != null) {
                        closeOpenRow(true);
                    }
                    return false;
                }

                if (Math.abs(dx) > touchSlop && Math.abs(dx) > Math.abs(dy) * 1.15f) {
                    // Do not capture right-swipes on an already closed row.
                    if (startTx >= -0.5f && dx > 0f) {
                        isTracking = false;
                        return false;
                    }
                    isDragging = true;
                    activeHolder.itemView.cancelLongPress();
                    activeHolder.itemView.setPressed(false);
                    if (rv.getParent() != null) {
                        rv.getParent().requestDisallowInterceptTouchEvent(true);
                    }
                    initVelocityTracker(e);
                    float rowWidth = Math.max(1f, activeHolder.itemView.getWidth());
                    float clampedTx = Math.max(-rowWidth, Math.min(0f, startTx + dx));
                    applySwipeProgress(activeHolder, clampedTx, true);
                    return true;
                }
                return false;
            }

            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                isTracking = false;
                isDragging = false;
                activeHolder = null;
                activeItem = null;
                return false;
        }
        return false;
    }

    private void handleTouchEvent(@NonNull MotionEvent e) {
        if (!isDragging || activeHolder == null || activeItem == null) {
            return;
        }

        if (velocityTracker != null) {
            velocityTracker.addMovement(e);
        }

        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_MOVE: {
                float dx = e.getX() - downX;
                float rowWidth = Math.max(1f, activeHolder.itemView.getWidth());
                float rawTx = startTx + dx;
                float clampedTx = Math.max(-rowWidth, Math.min(0f, rawTx));
                applySwipeProgress(activeHolder, clampedTx, true);
                break;
            }

            case MotionEvent.ACTION_UP: {
                float vx = 0f;
                if (velocityTracker != null) {
                    velocityTracker.computeCurrentVelocity(1000);
                    vx = velocityTracker.getXVelocity();
                }
                recycleVelocityTracker();

                RecentsAdapter.RecentHolder holder = activeHolder;
                CallLogItem item = activeItem;
                float currentTx = holder.binding.recentRowBody.getTranslationX();
                float absTx = -currentTx;
                float rowWidth = Math.max(1f, holder.itemView.getWidth());

                isTracking = false;
                isDragging = false;
                activeHolder = null;
                activeItem = null;

                if (absTx >= rowWidth * FULL_SWIPE_RATIO && vx <= 450f) {
                    animateDeleteHolder(holder, item);
                } else {
                    boolean shouldOpen = (absTx >= openWidthPx * SNAP_OPEN_RATIO && vx <= 450f)
                            || (vx < -500f && absTx > openWidthPx * 0.12f);
                    if (shouldOpen) {
                        openHolder = holder;
                        openItemId = item.id;
                        animateToPosition(holder, -openWidthPx, false, null);
                    } else {
                        openHolder = null;
                        openItemId = null;
                        animateToPosition(holder, 0f, false, null);
                    }
                }
                break;
            }

            case MotionEvent.ACTION_CANCEL:
                cancelActiveDrag(true);
                break;
        }
    }

    private void cancelActiveDrag(boolean snapBack) {
        recycleVelocityTracker();
        RecentsAdapter.RecentHolder holder = activeHolder;
        CallLogItem item = activeItem;
        isTracking = false;
        isDragging = false;
        activeHolder = null;
        activeItem = null;

        if (holder != null && snapBack) {
            float absTx = -holder.binding.recentRowBody.getTranslationX();
            if (absTx >= openWidthPx * SNAP_OPEN_RATIO && item != null) {
                openHolder = holder;
                openItemId = item.id;
                animateToPosition(holder, -openWidthPx, false, null);
            } else {
                openHolder = null;
                openItemId = null;
                animateToPosition(holder, 0f, false, null);
            }
        }
    }

    private void applySwipeProgress(
            @NonNull RecentsAdapter.RecentHolder holder,
            float tx,
            boolean allowHaptics) {
        ItemCallRecentBinding b = holder.binding;
        b.recentRowBody.setTranslationX(tx);
        b.recentRowDivider.setTranslationX(tx);

        float absTx = -tx;
        if (absTx <= 0.5f) {
            b.swipeActionsContainer.setVisibility(View.GONE);
            b.swipeActionsContainer.setClipBounds(null);
            fullSwipeActive = false;
            fullSwipeMorph = 0f;
            cancelMorphAnimator();
            return;
        }

        if (b.swipeActionsContainer.getVisibility() != View.VISIBLE) {
            b.swipeActionsContainer.setVisibility(View.VISIBLE);
        }

        int containerW = b.swipeActionsContainer.getWidth();
        int containerH = b.swipeActionsContainer.getHeight();
        if (containerW > 0 && containerH > 0) {
            if (absTx < containerW) {
                int clipLeft = Math.max(0, (int) Math.floor(containerW - absTx));
                b.swipeActionsContainer.setClipBounds(new Rect(clipLeft, 0, containerW, containerH));
            } else {
                b.swipeActionsContainer.setClipBounds(null);
            }
        }

        boolean nowFullSwipe = isPastFullSwipe(holder, absTx);
        if (allowHaptics && nowFullSwipe != fullSwipeActive) {
            fullSwipeActive = nowFullSwipe;
            holder.itemView.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            animateMorphTo(holder, nowFullSwipe ? 1f : 0f);
        } else if (!allowHaptics && nowFullSwipe != fullSwipeActive) {
            fullSwipeActive = nowFullSwipe;
            animateMorphTo(holder, nowFullSwipe ? 1f : 0f);
        }

        updateButtonTransforms(holder, absTx);
    }

    private void updateButtonTransforms(@NonNull RecentsAdapter.RecentHolder holder, float absTx) {
        ItemCallRecentBinding b = holder.binding;

        if (absTx <= openWidthPx) {
            float rawDeleteP = clamp(absTx / (openWidthPx * 0.52f), 0f, 1f);
            float rawRemindP = clamp((absTx - openWidthPx * 0.16f) / (openWidthPx * 0.84f), 0f, 1f);
            float deleteP = easeOutQuad(rawDeleteP);
            float remindP = easeOutQuad(rawRemindP);

            // Blue Remind Me circle emerges smoothly behind the row.
            float remindScale = 0.45f + 0.55f * remindP;
            b.btnSwipeRemind.setScaleX(remindScale);
            b.btnSwipeRemind.setScaleY(remindScale);
            b.btnSwipeRemind.setAlpha(remindP);
            b.btnSwipeRemind.setTranslationX((1f - remindP) * (28f * density));

            // Red Delete circle emerges cleanly from the right edge.
            float deleteScale = 0.50f + 0.50f * deleteP;
            float rightOffset = (1f - deleteP) * (18f * density);
            b.swipeDeleteCapsule.setCapsuleState(buttonSizePx, deleteScale, rightOffset, deleteP);
            b.btnSwipeDelete.setScaleX(deleteScale);
            b.btnSwipeDelete.setScaleY(deleteScale);
            b.btnSwipeDelete.setAlpha(deleteP);
            b.btnSwipeDelete.setTranslationX(rightOffset);
            b.ivSwipeDeleteIcon.setTranslationX(0f);
            b.ivSwipeDeleteIcon.setScaleX(1f);
            b.ivSwipeDeleteIcon.setScaleY(1f);
            b.ivSwipeDeleteIcon.setAlpha(1f);
            return;
        }

        // Beyond snap-open (~126dp): red capsule stretches continuously leftward with the row,
        // trash icon leads near the left cap, and blue Remind Me fades out cleanly.
        float extraPull = absTx - openWidthPx;
        float tStretch = clamp(extraPull / stretchTransitionPx, 0f, 1f);
        float easedStretch = easeOutQuad(tStretch);

        float remindFade = 1f - clamp(tStretch / 0.60f, 0f, 1f);
        float remindScale = 0.35f + 0.65f * remindFade;
        b.btnSwipeRemind.setScaleX(remindScale);
        b.btnSwipeRemind.setScaleY(remindScale);
        b.btnSwipeRemind.setAlpha(remindFade);
        b.btnSwipeRemind.setTranslationX(-10f * density * (1f - remindFade));

        float maxCapsuleW = b.swipeDeleteCapsule.getWidth() > 0
                ? b.swipeDeleteCapsule.getWidth()
                : Math.max(buttonSizePx, holder.itemView.getWidth() - 32f * density);
        float targetFullW = clamp(absTx - trailingGapPx, buttonSizePx, maxCapsuleW);
        float pillWidth = buttonSizePx + (targetFullW - buttonSizePx) * easedStretch;

        float armedCapsuleScale = 1f + 0.05f * fullSwipeMorph;
        b.swipeDeleteCapsule.setCapsuleState(pillWidth, armedCapsuleScale, 0f, 1f);

        b.btnSwipeDelete.setScaleX(1f);
        b.btnSwipeDelete.setScaleY(1f);
        b.btnSwipeDelete.setAlpha(1f);
        b.btnSwipeDelete.setTranslationX(0f);

        float iconLeadTx = -(pillWidth - buttonSizePx);
        b.ivSwipeDeleteIcon.setTranslationX(iconLeadTx);
        float iconScale = 1f + 0.12f * fullSwipeMorph;
        b.ivSwipeDeleteIcon.setScaleX(iconScale);
        b.ivSwipeDeleteIcon.setScaleY(iconScale);
        b.ivSwipeDeleteIcon.setAlpha(1f);
    }

    private void animateMorphTo(@NonNull RecentsAdapter.RecentHolder holder, float targetMorph) {
        cancelMorphAnimator();
        float startMorph = fullSwipeMorph;
        if (Math.abs(startMorph - targetMorph) < 0.01f) {
            fullSwipeMorph = targetMorph;
            return;
        }
        morphAnimator = ValueAnimator.ofFloat(startMorph, targetMorph);
        morphAnimator.setDuration(MORPH_DURATION_MS);
        morphAnimator.setInterpolator(springEaseOut);
        morphAnimator.addUpdateListener(anim -> {
            fullSwipeMorph = (float) anim.getAnimatedValue();
            float absTx = -holder.binding.recentRowBody.getTranslationX();
            updateButtonTransforms(holder, absTx);
        });
        morphAnimator.start();
    }

    private void animateToPosition(
            @NonNull RecentsAdapter.RecentHolder holder,
            float targetTx,
            boolean allowHaptics,
            @Nullable Runnable onEnd) {
        cancelSnapAnimator();
        float start = holder.binding.recentRowBody.getTranslationX();
        if (Math.abs(start - targetTx) < 0.5f) {
            applySwipeProgress(holder, targetTx, allowHaptics);
            if (onEnd != null) {
                onEnd.run();
            }
            return;
        }
        snapAnimator = ValueAnimator.ofFloat(start, targetTx);
        snapAnimator.setDuration(SNAP_DURATION_MS);
        snapAnimator.setInterpolator(springEaseOut);
        snapAnimator.addUpdateListener(anim -> {
            float val = (float) anim.getAnimatedValue();
            applySwipeProgress(holder, val, allowHaptics);
        });
        snapAnimator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                snapAnimator = null;
                if (targetTx >= -0.5f) {
                    resetHolderSwipeState(holder);
                }
                if (onEnd != null) {
                    onEnd.run();
                }
            }
        });
        snapAnimator.start();
    }

    private void animateDeleteHolder(
            @NonNull RecentsAdapter.RecentHolder holder,
            @NonNull CallLogItem item) {
        cancelSnapAnimator();
        cancelMorphAnimator();
        if (deleteAnimator != null) {
            deleteAnimator.cancel();
            deleteAnimator = null;
        }
        openHolder = null;
        openItemId = null;
        fullSwipeActive = false;
        fullSwipeMorph = 1f;

        holder.itemView.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK);

        float rowWidth = Math.max(holder.itemView.getWidth(), 300f * density);
        float startTx = holder.binding.recentRowBody.getTranslationX();
        float startAlpha = holder.binding.recentRowBody.getAlpha();
        float startPillW = Math.max(
                buttonSizePx,
                buttonSizePx - holder.binding.ivSwipeDeleteIcon.getTranslationX());
        float endPillW = Math.max(startPillW, rowWidth - 32f * density);

        if (holder.binding.swipeActionsContainer.getVisibility() != View.VISIBLE) {
            holder.binding.swipeActionsContainer.setVisibility(View.VISIBLE);
        }
        holder.binding.swipeActionsContainer.setClipBounds(null);
        holder.binding.btnSwipeRemind.setAlpha(0f);

        deleteAnimator = ValueAnimator.ofFloat(0f, 1f);
        deleteAnimator.setDuration(DELETE_SLIDE_DURATION_MS);
        deleteAnimator.setInterpolator(deleteEaseOut);
        deleteAnimator.addUpdateListener(anim -> {
            float t = (float) anim.getAnimatedValue();
            float tx = startTx + (-rowWidth - startTx) * t;
            holder.binding.recentRowBody.setTranslationX(tx);
            holder.binding.recentRowDivider.setTranslationX(tx);
            float bodyAlpha = startAlpha * (1f - t);
            holder.binding.recentRowBody.setAlpha(bodyAlpha);
            holder.binding.recentRowDivider.setAlpha(bodyAlpha);

            float curPillW = startPillW + (endPillW - startPillW) * t;
            holder.binding.swipeDeleteCapsule.setCapsuleState(curPillW, 1f, 0f, 1f - t);
            holder.binding.ivSwipeDeleteIcon.setTranslationX(-(curPillW - buttonSizePx));
            holder.binding.ivSwipeDeleteIcon.setAlpha(1f - t);
            holder.binding.swipeActionsContainer.setAlpha(1f - t * 0.85f);
        });
        deleteAnimator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                deleteAnimator = null;
                holder.itemView.setAlpha(0f);
                listener.onSwipeDeleteTriggered(item);
            }
        });
        deleteAnimator.start();
    }

    private boolean isPastFullSwipe(@NonNull RecentsAdapter.RecentHolder holder, float absTx) {
        float rowWidth = holder.itemView.getWidth();
        if (rowWidth <= 0f) {
            return false;
        }
        return absTx >= rowWidth * FULL_SWIPE_RATIO;
    }

    private boolean isHolderBoundToItem(
            @NonNull RecentsAdapter.RecentHolder holder,
            @NonNull CallLogItem item) {
        int pos = holder.getBindingAdapterPosition();
        CallLogItem bound = adapter.getCallItemAt(pos);
        return bound != null && bound.id == item.id;
    }

    @Nullable
    private RecentsAdapter.RecentHolder findHolderForItem(@NonNull CallLogItem item) {
        for (int i = 0; i < recyclerView.getChildCount(); i++) {
            View child = recyclerView.getChildAt(i);
            RecyclerView.ViewHolder vh = recyclerView.getChildViewHolder(child);
            if (vh instanceof RecentsAdapter.RecentHolder) {
                RecentsAdapter.RecentHolder rh = (RecentsAdapter.RecentHolder) vh;
                if (isHolderBoundToItem(rh, item)) {
                    return rh;
                }
            }
        }
        return null;
    }

    private void initVelocityTracker(@NonNull MotionEvent initialEvent) {
        recycleVelocityTracker();
        velocityTracker = VelocityTracker.obtain();
        velocityTracker.addMovement(initialEvent);
    }

    private void recycleVelocityTracker() {
        if (velocityTracker != null) {
            velocityTracker.recycle();
            velocityTracker = null;
        }
    }

    private void cancelSnapAnimator() {
        if (snapAnimator != null) {
            snapAnimator.cancel();
            snapAnimator = null;
        }
    }

    private void cancelMorphAnimator() {
        if (morphAnimator != null) {
            morphAnimator.cancel();
            morphAnimator = null;
        }
    }

    private void cancelAllAnimators() {
        cancelSnapAnimator();
        cancelMorphAnimator();
        if (deleteAnimator != null) {
            deleteAnimator.cancel();
            deleteAnimator = null;
        }
    }

    private static float clamp(float val, float min, float max) {
        return Math.max(min, Math.min(max, val));
    }

    private static float easeOutQuad(float t) {
        float inv = 1f - t;
        return 1f - inv * inv;
    }
}
