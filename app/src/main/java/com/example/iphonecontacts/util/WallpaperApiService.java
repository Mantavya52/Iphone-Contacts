package com.example.iphonecontacts.util;

import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import javax.net.ssl.HttpsURLConnection;

/**
 * Fetches dynamic call-screen wallpapers and categories from the remote content API.
 */
public final class WallpaperApiService {

    public static final class ApiResult {
        @NonNull
        public final List<String> categories;
        @NonNull
        public final List<WallpaperCatalog.WallpaperOption> wallpapers;

        public ApiResult(
                @NonNull List<String> categories,
                @NonNull List<WallpaperCatalog.WallpaperOption> wallpapers) {
            this.categories = categories;
            this.wallpapers = wallpapers;
        }
    }

    public interface Callback {
        void onSuccess(@NonNull ApiResult result);
        void onError(@NonNull String message);
    }

    private static final String API_URL = "https://data.webixsolution.com/api/get-content-list";
    private static final String POST_BODY =
            "token=BVtBBP0vJ9ll9b6kaxNK&parent_id=0&application_id=3&category_id=0&is_view_all=1";

    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor();
    private static final Handler MAIN_HANDLER = new Handler(Looper.getMainLooper());

    private WallpaperApiService() {
    }

    public static void fetchWallpapers(@NonNull Callback callback) {
        EXECUTOR.execute(() -> {
            HttpsURLConnection conn = null;
            try {
                conn = (HttpsURLConnection) new URL(API_URL).openConnection();
                conn.setRequestMethod("POST");
                conn.setConnectTimeout(15000);
                conn.setReadTimeout(15000);
                conn.setDoOutput(true);
                conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");

                try (OutputStream os = conn.getOutputStream()) {
                    os.write(POST_BODY.getBytes(StandardCharsets.UTF_8));
                }

                int code = conn.getResponseCode();
                if (code != HttpsURLConnection.HTTP_OK) {
                    postError(callback, "Server error: " + code);
                    return;
                }

                StringBuilder sb = new StringBuilder();
                try (BufferedReader reader = new BufferedReader(
                        new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        sb.append(line);
                    }
                }

                ApiResult parsed = parseResponse(sb.toString());
                MAIN_HANDLER.post(() -> callback.onSuccess(parsed));
            } catch (Exception e) {
                postError(callback, e.getMessage() != null ? e.getMessage() : "Network error");
            } finally {
                if (conn != null) {
                    conn.disconnect();
                }
            }
        });
    }

    @NonNull
    private static ApiResult parseResponse(@NonNull String json) throws Exception {
        JSONObject root = new JSONObject(json);
        if (root.optInt("sucess", 0) != 1) {
            throw new IllegalStateException(root.optString("message", "Failed to load wallpapers"));
        }

        List<String> categories = new ArrayList<>();
        categories.add(WallpaperCatalog.WallpaperOption.CATEGORY_ALL);

        List<WallpaperCatalog.WallpaperOption> wallpapers = new ArrayList<>();
        JSONArray data = root.optJSONArray("data");
        if (data != null) {
            for (int i = 0; i < data.length(); i++) {
                JSONObject catObj = data.optJSONObject(i);
                if (catObj == null) {
                    continue;
                }

                JSONArray subContent = catObj.optJSONArray("sub_content");
                if (subContent == null) {
                    continue;
                }

                for (int j = 0; j < subContent.length(); j++) {
                    JSONObject subObj = subContent.optJSONObject(j);
                    if (subObj == null) {
                        continue;
                    }

                    String rawTitle = subObj.optString("title", "").trim();
                    JSONArray links = subObj.optJSONArray("link");
                    if (links == null || links.length() == 0) {
                        continue;
                    }

                    String categoryTitle = normalizeCategoryTitle(rawTitle);
                    if (!categories.contains(categoryTitle)) {
                        categories.add(categoryTitle);
                    }

                    for (int k = 0; k < links.length(); k++) {
                        String url = links.optString(k, "").trim();
                        if (!url.isEmpty()) {
                            wallpapers.add(new WallpaperCatalog.WallpaperOption(
                                    url,
                                    categoryTitle,
                                    categoryTitle,
                                    url));
                        }
                    }
                }
            }
        }
        return new ApiResult(categories, wallpapers);
    }

    @NonNull
    private static String normalizeCategoryTitle(@NonNull String rawTitle) {
        if (rawTitle.isEmpty() || "bglink".equalsIgnoreCase(rawTitle)) {
            return "Featured";
        }
        return rawTitle;
    }

    private static void postError(@NonNull Callback callback, @NonNull String message) {
        MAIN_HANDLER.post(() -> callback.onError(message));
    }
}
