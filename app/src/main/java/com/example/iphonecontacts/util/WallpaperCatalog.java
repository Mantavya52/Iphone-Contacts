package com.example.iphonecontacts.util;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;
import android.view.View;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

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

    private static final String KEY_INCOMING_WALLPAPER_TITLE = "incoming_call_wallpaper_title";
    private static final String KEY_OUTGOING_WALLPAPER_TITLE = "outgoing_call_wallpaper_title";

    /**
     * Represents either the built-in Liquid Glass default backdrop or a remote wallpaper
     * received from the content API.
     */
    public static final class WallpaperOption {
        public static final String DEFAULT_ID = "default";
        public static final String CATEGORY_ALL = "All";

        @NonNull
        public static final WallpaperOption DEFAULT =
                new WallpaperOption(DEFAULT_ID, "Liquid Glass", CATEGORY_ALL, null);

        @NonNull
        public final String id;
        @NonNull
        public final String title;
        @NonNull
        public final String category;
        @Nullable
        public final String imageUrl;

        public WallpaperOption(
                @NonNull String id,
                @NonNull String title,
                @NonNull String category,
                @Nullable String imageUrl) {
            this.id = id;
            this.title = title;
            this.category = category;
            this.imageUrl = imageUrl;
        }

        public boolean isDefault() {
            return DEFAULT_ID.equals(id) || TextUtils.isEmpty(imageUrl);
        }
    }

    private WallpaperCatalog() {
    }

    /**
     * Retrieves the persisted wallpaper for either incoming or outgoing calls.
     * Falls back to {@link WallpaperOption#DEFAULT} when no remote wallpaper has been chosen.
     */
    @NonNull
    public static WallpaperOption getSavedWallpaper(@NonNull Context context, boolean incomingCall) {
        String savedId = ButtonStyleHelper.getSavedWallpaperId(context, incomingCall);
        if (TextUtils.isEmpty(savedId)
                || WallpaperOption.DEFAULT_ID.equals(savedId)
                || !savedId.startsWith("http")) {
            return WallpaperOption.DEFAULT;
        }
        SharedPreferences prefs = context.getApplicationContext()
                .getSharedPreferences(ButtonStyleHelper.PREFS_NAME, Context.MODE_PRIVATE);
        String titleKey = incomingCall ? KEY_INCOMING_WALLPAPER_TITLE : KEY_OUTGOING_WALLPAPER_TITLE;
        String savedTitle = prefs.getString(titleKey, "");
        if (TextUtils.isEmpty(savedTitle)) {
            savedTitle = context.getString(R.string.wallpaper_screen_title);
        }
        return new WallpaperOption(savedId, savedTitle, savedTitle, savedId);
    }

    /**
     * Persists the selected wallpaper independently for incoming or outgoing calls.
     */
    public static void saveWallpaper(
            @NonNull Context context,
            boolean incomingCall,
            @NonNull WallpaperOption option) {
        ButtonStyleHelper.saveSelectedWallpaperId(context, incomingCall, option.id);
        SharedPreferences prefs = context.getApplicationContext()
                .getSharedPreferences(ButtonStyleHelper.PREFS_NAME, Context.MODE_PRIVATE);
        String titleKey = incomingCall ? KEY_INCOMING_WALLPAPER_TITLE : KEY_OUTGOING_WALLPAPER_TITLE;
        prefs.edit().putString(titleKey, option.title).commit();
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
        if (option.isDefault()) {
            Glide.with(imageView).clear(imageView);
            imageView.setImageResource(R.drawable.bg_wallpaper_thumb_default);
            return;
        }
        Glide.with(imageView)
                .load(option.imageUrl)
                .placeholder(R.drawable.bg_wallpaper_thumb_default)
                .error(R.drawable.bg_wallpaper_thumb_default)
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

        if (option.isDefault()) {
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
                .load(option.imageUrl)
                .centerCrop()
                .dontAnimate()
                .into(wallpaperView);
    }
}
