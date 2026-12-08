package com.example.iphonecontacts.util;

import android.content.Context;
import android.text.TextUtils;
import android.view.View;
import android.widget.ImageView;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.resource.drawable.DrawableTransitionOptions;
import com.example.iphonecontacts.R;

/**
 * Catalog and efficient Glide image-loading helper for call-screen wallpapers.
 *
 * <p>Persistence delegates directly to {@link ButtonStyleHelper}, reusing the app's single
 * SharedPreferences store ({@code "iphone_contacts_prefs"}) under the independent keys
 * {@link ButtonStyleHelper#KEY_INCOMING_CALL_WALLPAPER} and
 * {@link ButtonStyleHelper#KEY_OUTGOING_CALL_WALLPAPER}.
 */
public final class WallpaperCatalog {

    /**
     * Stable wallpaper identifiers mapped to drawable and title resources so persisted
     * selections remain valid across builds even if Android resource IDs change.
     */
    public enum WallpaperOption {
        DEFAULT("default", R.string.wallpaper_default, 0),
        WALLPAPER_01("wallpaper_01", R.string.wallpaper_01, R.drawable.wallpaper_01),
        WALLPAPER_02("wallpaper_02", R.string.wallpaper_02, R.drawable.wallpaper_02),
        WALLPAPER_03("wallpaper_03", R.string.wallpaper_03, R.drawable.wallpaper_03),
        WALLPAPER_04("wallpaper_04", R.string.wallpaper_04, R.drawable.wallpaper_04),
        WALLPAPER_05("wallpaper_05", R.string.wallpaper_05, R.drawable.wallpaper_05),
        WALLPAPER_06("wallpaper_06", R.string.wallpaper_06, R.drawable.wallpaper_06),
        WALLPAPER_07("wallpaper_07", R.string.wallpaper_07, R.drawable.wallpaper_07),
        WALLPAPER_08("wallpaper_08", R.string.wallpaper_08, R.drawable.wallpaper_08),
        WALLPAPER_09("wallpaper_09", R.string.wallpaper_09, R.drawable.wallpaper_09),
        WALLPAPER_10("wallpaper_10", R.string.wallpaper_10, R.drawable.wallpaper_10),
        WALLPAPER_11("wallpaper_11", R.string.wallpaper_11, R.drawable.wallpaper_11),
        WALLPAPER_12("wallpaper_12", R.string.wallpaper_12, R.drawable.wallpaper_12);

        @NonNull
        public final String id;
        @StringRes
        public final int titleRes;
        @DrawableRes
        public final int drawableRes;

        WallpaperOption(
                @NonNull String id,
                @StringRes int titleRes,
                @DrawableRes int drawableRes) {
            this.id = id;
            this.titleRes = titleRes;
            this.drawableRes = drawableRes;
        }

        @NonNull
        public static WallpaperOption fromId(@Nullable String id) {
            if (TextUtils.isEmpty(id)) {
                return DEFAULT;
            }
            for (WallpaperOption option : values()) {
                if (option.id.equals(id)) {
                    return option;
                }
            }
            return DEFAULT;
        }
    }

    private WallpaperCatalog() {
    }

    /**
     * Retrieves the persisted wallpaper for either incoming or outgoing calls.
     * Falls back to {@link WallpaperOption#DEFAULT} when no wallpaper has been chosen.
     */
    @NonNull
    public static WallpaperOption getSavedWallpaper(@NonNull Context context, boolean incomingCall) {
        String savedId = ButtonStyleHelper.getSavedWallpaperId(context, incomingCall);
        return WallpaperOption.fromId(savedId);
    }

    /**
     * Persists the selected wallpaper independently for incoming or outgoing calls.
     */
    public static void saveWallpaper(
            @NonNull Context context,
            boolean incomingCall,
            @NonNull WallpaperOption option) {
        ButtonStyleHelper.saveSelectedWallpaperId(context, incomingCall, option.id);
    }

    /**
     * Loads a downsampled thumbnail into a gallery or section-summary ImageView via Glide
     * so RecyclerView scrolling stays smooth without decoding full-resolution bitmaps.
     */
    public static void loadThumbnail(
            @NonNull ImageView imageView,
            @NonNull WallpaperOption option,
            int maxWidthPx,
            int maxHeightPx) {
        if (option == WallpaperOption.DEFAULT || option.drawableRes == 0) {
            Glide.with(imageView).clear(imageView);
            imageView.setImageResource(R.drawable.bg_wallpaper_thumb_default);
            return;
        }
        Glide.with(imageView)
                .load(option.drawableRes)
                .override(maxWidthPx, maxHeightPx)
                .centerCrop()
                .transition(DrawableTransitionOptions.withCrossFade(120))
                .into(imageView);
    }

    /**
     * Applies a full-screen call wallpaper (or restores the default Liquid Glass gradient when
     * {@link WallpaperOption#DEFAULT} is active) and toggles the readability scrim.
     */
    public static void applyCallScreenBackdrop(
            @NonNull View rootView,
            @NonNull ImageView wallpaperView,
            @Nullable View scrimView,
            @NonNull WallpaperOption option) {
        // Always ensure the fallback Liquid Glass gradient sits behind the wallpaper view.
        LiquidGlassHelper.applyDetailGradient(
                rootView,
                0xFF282B3A,
                0xFF1E2230,
                0xFF141722,
                0x3058628E);

        if (option == WallpaperOption.DEFAULT || option.drawableRes == 0) {
            Glide.with(wallpaperView).clear(wallpaperView);
            wallpaperView.setImageDrawable(null);
            wallpaperView.setVisibility(View.GONE);
            if (scrimView != null) {
                scrimView.setVisibility(View.GONE);
            }
            return;
        }

        wallpaperView.setVisibility(View.VISIBLE);
        if (scrimView != null) {
            scrimView.setVisibility(View.VISIBLE);
        }
        // Glide downsamples automatically to the ImageView bounds, avoiding OOM on high-res assets.
        Glide.with(wallpaperView)
                .load(option.drawableRes)
                .centerCrop()
                .dontAnimate()
                .into(wallpaperView);
    }
}
