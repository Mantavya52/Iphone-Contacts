package com.example.iphonecontacts.util;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.view.View;
import android.view.ViewPropertyAnimator;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.Interpolator;
import android.view.animation.PathInterpolator;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.RecyclerView;
import androidx.recyclerview.widget.SimpleItemAnimator;

import java.util.ArrayList;
import java.util.List;

/**
 * Concurrent iOS-style RecyclerView ItemAnimator where removals, moves, and insertions
 * animate together with smooth ease-out deceleration so list filter switches glide fluidly.
 */
public class IosListItemAnimator extends SimpleItemAnimator {

    private static final long MOVE_DURATION_MS = 400L;
    private static final long REMOVE_DURATION_MS = 240L;
    private static final long ADD_DURATION_MS = 350L;
    private static final long CHANGE_DURATION_MS = 300L;

    private final Interpolator moveInterpolator = new PathInterpolator(0.22f, 1.0f, 0.36f, 1.0f);
    private final Interpolator removeInterpolator = new DecelerateInterpolator(1.3f);
    private final Interpolator addOverlapInterpolator = input -> {
        float shifted = Math.max(0f, (input - 0.12f) / 0.88f);
        float inv = 1f - shifted;
        return 1f - inv * inv;
    };
    private final Interpolator addImmediateInterpolator = new DecelerateInterpolator(1.2f);

    private final ArrayList<RecyclerView.ViewHolder> pendingRemovals = new ArrayList<>();
    private final ArrayList<RecyclerView.ViewHolder> pendingAdditions = new ArrayList<>();
    private final ArrayList<MoveInfo> pendingMoves = new ArrayList<>();
    private final ArrayList<ChangeInfo> pendingChanges = new ArrayList<>();

    private final ArrayList<RecyclerView.ViewHolder> removeAnimations = new ArrayList<>();
    private final ArrayList<RecyclerView.ViewHolder> moveAnimations = new ArrayList<>();
    private final ArrayList<RecyclerView.ViewHolder> addAnimations = new ArrayList<>();
    private final ArrayList<RecyclerView.ViewHolder> changeAnimations = new ArrayList<>();

    private static final class MoveInfo {
        final RecyclerView.ViewHolder holder;
        final int fromX;
        final int fromY;
        final int toX;
        final int toY;

        MoveInfo(RecyclerView.ViewHolder holder, int fromX, int fromY, int toX, int toY) {
            this.holder = holder;
            this.fromX = fromX;
            this.fromY = fromY;
            this.toX = toX;
            this.toY = toY;
        }
    }

    private static final class ChangeInfo {
        RecyclerView.ViewHolder oldHolder;
        RecyclerView.ViewHolder newHolder;
        final int fromX;
        final int fromY;
        final int toX;
        final int toY;

        ChangeInfo(RecyclerView.ViewHolder oldHolder, RecyclerView.ViewHolder newHolder,
                   int fromX, int fromY, int toX, int toY) {
            this.oldHolder = oldHolder;
            this.newHolder = newHolder;
            this.fromX = fromX;
            this.fromY = fromY;
            this.toX = toX;
            this.toY = toY;
        }
    }

    public IosListItemAnimator() {
        setSupportsChangeAnimations(false);
        setMoveDuration(MOVE_DURATION_MS);
        setRemoveDuration(REMOVE_DURATION_MS);
        setAddDuration(ADD_DURATION_MS);
        setChangeDuration(CHANGE_DURATION_MS);
    }

    @Override
    public void runPendingAnimations() {
        boolean removalsPending = !pendingRemovals.isEmpty();
        boolean movesPending = !pendingMoves.isEmpty();
        boolean changesPending = !pendingChanges.isEmpty();
        boolean additionsPending = !pendingAdditions.isEmpty();
        if (!removalsPending && !movesPending && !changesPending && !additionsPending) {
            return;
        }

        if (removalsPending) {
            List<RecyclerView.ViewHolder> removals = new ArrayList<>(pendingRemovals);
            pendingRemovals.clear();
            for (RecyclerView.ViewHolder holder : removals) {
                animateRemoveImpl(holder);
            }
        }

        if (movesPending) {
            List<MoveInfo> moves = new ArrayList<>(pendingMoves);
            pendingMoves.clear();
            for (MoveInfo move : moves) {
                animateMoveImpl(move.holder, move.fromX, move.fromY, move.toX, move.toY);
            }
        }

        if (changesPending) {
            List<ChangeInfo> changes = new ArrayList<>(pendingChanges);
            pendingChanges.clear();
            for (ChangeInfo change : changes) {
                animateChangeImpl(change);
            }
        }

        if (additionsPending) {
            List<RecyclerView.ViewHolder> additions = new ArrayList<>(pendingAdditions);
            pendingAdditions.clear();
            Interpolator addInterpolator = movesPending ? addOverlapInterpolator : addImmediateInterpolator;
            for (RecyclerView.ViewHolder holder : additions) {
                animateAddImpl(holder, addInterpolator);
            }
        }
    }

    @Override
    public boolean animateRemove(RecyclerView.ViewHolder holder) {
        resetAnimation(holder);
        pendingRemovals.add(holder);
        return true;
    }

    @Override
    public boolean animateAdd(RecyclerView.ViewHolder holder) {
        resetAnimation(holder);
        holder.itemView.setAlpha(0f);
        pendingAdditions.add(holder);
        return true;
    }

    @Override
    public boolean animateMove(RecyclerView.ViewHolder holder, int fromX, int fromY, int toX, int toY) {
        View view = holder.itemView;
        fromX += (int) view.getTranslationX();
        fromY += (int) view.getTranslationY();
        resetAnimation(holder);
        int deltaX = toX - fromX;
        int deltaY = toY - fromY;
        if (deltaX == 0 && deltaY == 0) {
            dispatchMoveFinished(holder);
            return false;
        }
        if (deltaX != 0) {
            view.setTranslationX(-deltaX);
        }
        if (deltaY != 0) {
            view.setTranslationY(-deltaY);
        }
        pendingMoves.add(new MoveInfo(holder, fromX, fromY, toX, toY));
        return true;
    }

    @Override
    public boolean animateChange(RecyclerView.ViewHolder oldHolder, RecyclerView.ViewHolder newHolder,
                                 int fromX, int fromY, int toX, int toY) {
        if (oldHolder == newHolder) {
            return animateMove(oldHolder, fromX, fromY, toX, toY);
        }
        float prevTranslationX = oldHolder.itemView.getTranslationX();
        float prevTranslationY = oldHolder.itemView.getTranslationY();
        float prevAlpha = oldHolder.itemView.getAlpha();
        resetAnimation(oldHolder);
        int deltaX = (int) (toX - fromX - prevTranslationX);
        int deltaY = (int) (toY - fromY - prevTranslationY);
        oldHolder.itemView.setTranslationX(prevTranslationX);
        oldHolder.itemView.setTranslationY(prevTranslationY);
        oldHolder.itemView.setAlpha(prevAlpha);
        if (newHolder != null) {
            resetAnimation(newHolder);
            newHolder.itemView.setTranslationX(-deltaX);
            newHolder.itemView.setTranslationY(-deltaY);
            newHolder.itemView.setAlpha(0f);
        }
        pendingChanges.add(new ChangeInfo(oldHolder, newHolder, fromX, fromY, toX, toY));
        return true;
    }

    private void animateRemoveImpl(RecyclerView.ViewHolder holder) {
        View view = holder.itemView;
        ViewPropertyAnimator anim = view.animate();
        removeAnimations.add(holder);
        anim.setDuration(getRemoveDuration())
                .alpha(0f)
                .setInterpolator(removeInterpolator)
                .setListener(new AnimatorListenerAdapter() {
                    @Override
                    public void onAnimationStart(Animator animator) {
                        dispatchRemoveStarting(holder);
                    }

                    @Override
                    public void onAnimationCancel(Animator animator) {
                        view.setAlpha(1f);
                    }

                    @Override
                    public void onAnimationEnd(Animator animator) {
                        anim.setListener(null);
                        view.setAlpha(1f);
                        removeAnimations.remove(holder);
                        dispatchRemoveFinished(holder);
                        dispatchFinishedWhenDone();
                    }
                })
                .start();
    }

    private void animateMoveImpl(RecyclerView.ViewHolder holder, int fromX, int fromY, int toX, int toY) {
        View view = holder.itemView;
        int deltaX = toX - fromX;
        int deltaY = toY - fromY;
        if (deltaX != 0) {
            view.animate().translationX(0f);
        }
        if (deltaY != 0) {
            view.animate().translationY(0f);
        }
        // Keep moving rows visually above fading-out rows during concurrent transitions.
        view.setTranslationZ(2f);
        ViewPropertyAnimator anim = view.animate();
        moveAnimations.add(holder);
        anim.setDuration(getMoveDuration())
                .setInterpolator(moveInterpolator)
                .setListener(new AnimatorListenerAdapter() {
                    @Override
                    public void onAnimationStart(Animator animator) {
                        dispatchMoveStarting(holder);
                    }

                    @Override
                    public void onAnimationCancel(Animator animator) {
                        if (deltaX != 0) {
                            view.setTranslationX(0f);
                        }
                        if (deltaY != 0) {
                            view.setTranslationY(0f);
                        }
                        view.setTranslationZ(0f);
                    }

                    @Override
                    public void onAnimationEnd(Animator animator) {
                        anim.setListener(null);
                        view.setTranslationX(0f);
                        view.setTranslationY(0f);
                        view.setTranslationZ(0f);
                        moveAnimations.remove(holder);
                        dispatchMoveFinished(holder);
                        dispatchFinishedWhenDone();
                    }
                })
                .start();
    }

    private void animateAddImpl(RecyclerView.ViewHolder holder, Interpolator interpolator) {
        View view = holder.itemView;
        ViewPropertyAnimator anim = view.animate();
        addAnimations.add(holder);
        anim.alpha(1f)
                .setDuration(getAddDuration())
                .setInterpolator(interpolator)
                .setListener(new AnimatorListenerAdapter() {
                    @Override
                    public void onAnimationStart(Animator animator) {
                        dispatchAddStarting(holder);
                    }

                    @Override
                    public void onAnimationCancel(Animator animator) {
                        view.setAlpha(1f);
                    }

                    @Override
                    public void onAnimationEnd(Animator animator) {
                        anim.setListener(null);
                        view.setAlpha(1f);
                        addAnimations.remove(holder);
                        dispatchAddFinished(holder);
                        dispatchFinishedWhenDone();
                    }
                })
                .start();
    }

    private void animateChangeImpl(ChangeInfo changeInfo) {
        RecyclerView.ViewHolder oldHolder = changeInfo.oldHolder;
        View oldView = oldHolder == null ? null : oldHolder.itemView;
        RecyclerView.ViewHolder newHolder = changeInfo.newHolder;
        View newView = newHolder == null ? null : newHolder.itemView;

        if (oldView != null) {
            ViewPropertyAnimator oldAnim = oldView.animate();
            changeAnimations.add(oldHolder);
            oldAnim.setDuration(getChangeDuration())
                    .translationX(changeInfo.toX - changeInfo.fromX)
                    .translationY(changeInfo.toY - changeInfo.fromY)
                    .alpha(0f)
                    .setInterpolator(moveInterpolator)
                    .setListener(new AnimatorListenerAdapter() {
                        @Override
                        public void onAnimationStart(Animator animator) {
                            dispatchChangeStarting(changeInfo.oldHolder, true);
                        }

                        @Override
                        public void onAnimationEnd(Animator animator) {
                            oldAnim.setListener(null);
                            oldView.setAlpha(1f);
                            oldView.setTranslationX(0f);
                            oldView.setTranslationY(0f);
                            changeAnimations.remove(changeInfo.oldHolder);
                            dispatchChangeFinished(changeInfo.oldHolder, true);
                            dispatchFinishedWhenDone();
                        }
                    })
                    .start();
        }

        if (newView != null) {
            ViewPropertyAnimator newAnim = newView.animate();
            changeAnimations.add(newHolder);
            newAnim.setDuration(getChangeDuration())
                    .translationX(0f)
                    .translationY(0f)
                    .alpha(1f)
                    .setInterpolator(moveInterpolator)
                    .setListener(new AnimatorListenerAdapter() {
                        @Override
                        public void onAnimationStart(Animator animator) {
                            dispatchChangeStarting(changeInfo.newHolder, false);
                        }

                        @Override
                        public void onAnimationEnd(Animator animator) {
                            newAnim.setListener(null);
                            newView.setAlpha(1f);
                            newView.setTranslationX(0f);
                            newView.setTranslationY(0f);
                            changeAnimations.remove(changeInfo.newHolder);
                            dispatchChangeFinished(changeInfo.newHolder, false);
                            dispatchFinishedWhenDone();
                        }
                    })
                    .start();
        }
    }

    private void resetAnimation(RecyclerView.ViewHolder holder) {
        endAnimation(holder);
    }

    @Override
    public void endAnimation(@NonNull RecyclerView.ViewHolder item) {
        View view = item.itemView;
        view.animate().cancel();

        for (int i = pendingMoves.size() - 1; i >= 0; i--) {
            if (pendingMoves.get(i).holder == item) {
                view.setTranslationX(0f);
                view.setTranslationY(0f);
                view.setTranslationZ(0f);
                pendingMoves.remove(i);
                dispatchMoveFinished(item);
            }
        }

        for (int i = pendingChanges.size() - 1; i >= 0; i--) {
            ChangeInfo info = pendingChanges.get(i);
            if (endChangeAnimationIfNecessary(info, item)
                    && info.oldHolder == null && info.newHolder == null) {
                pendingChanges.remove(i);
            }
        }

        if (pendingRemovals.remove(item)) {
            view.setAlpha(1f);
            dispatchRemoveFinished(item);
        }

        if (pendingAdditions.remove(item)) {
            view.setAlpha(1f);
            dispatchAddFinished(item);
        }

        dispatchFinishedWhenDone();
    }

    @Override
    public void endAnimations() {
        for (int i = pendingMoves.size() - 1; i >= 0; i--) {
            MoveInfo info = pendingMoves.remove(i);
            View view = info.holder.itemView;
            view.setTranslationX(0f);
            view.setTranslationY(0f);
            view.setTranslationZ(0f);
            dispatchMoveFinished(info.holder);
        }
        for (int i = pendingRemovals.size() - 1; i >= 0; i--) {
            RecyclerView.ViewHolder holder = pendingRemovals.remove(i);
            holder.itemView.setAlpha(1f);
            dispatchRemoveFinished(holder);
        }
        for (int i = pendingAdditions.size() - 1; i >= 0; i--) {
            RecyclerView.ViewHolder holder = pendingAdditions.remove(i);
            holder.itemView.setAlpha(1f);
            dispatchAddFinished(holder);
        }
        for (int i = pendingChanges.size() - 1; i >= 0; i--) {
            ChangeInfo info = pendingChanges.remove(i);
            if (info.oldHolder != null) {
                endChangeAnimationIfNecessary(info, info.oldHolder);
            }
            if (info.newHolder != null) {
                endChangeAnimationIfNecessary(info, info.newHolder);
            }
        }

        if (!isRunning()) {
            return;
        }

        cancelAll(removeAnimations);
        cancelAll(moveAnimations);
        cancelAll(addAnimations);
        cancelAll(changeAnimations);
        dispatchAnimationsFinished();
    }

    @Override
    public boolean isRunning() {
        return !pendingAdditions.isEmpty()
                || !pendingChanges.isEmpty()
                || !pendingMoves.isEmpty()
                || !pendingRemovals.isEmpty()
                || !moveAnimations.isEmpty()
                || !removeAnimations.isEmpty()
                || !addAnimations.isEmpty()
                || !changeAnimations.isEmpty();
    }

    @Override
    public boolean canReuseUpdatedViewHolder(@NonNull RecyclerView.ViewHolder viewHolder,
                                             @NonNull List<Object> payloads) {
        return !payloads.isEmpty() || super.canReuseUpdatedViewHolder(viewHolder, payloads);
    }

    private boolean endChangeAnimationIfNecessary(ChangeInfo info, @Nullable RecyclerView.ViewHolder item) {
        boolean oldItem = false;
        if (info.newHolder == item) {
            info.newHolder = null;
        } else if (info.oldHolder == item) {
            info.oldHolder = null;
            oldItem = true;
        } else {
            return false;
        }
        item.itemView.setAlpha(1f);
        item.itemView.setTranslationX(0f);
        item.itemView.setTranslationY(0f);
        dispatchChangeFinished(item, oldItem);
        return true;
    }

    private static void cancelAll(List<RecyclerView.ViewHolder> holders) {
        for (int i = holders.size() - 1; i >= 0; i--) {
            holders.get(i).itemView.animate().cancel();
        }
    }

    private void dispatchFinishedWhenDone() {
        if (!isRunning()) {
            dispatchAnimationsFinished();
        }
    }
}
