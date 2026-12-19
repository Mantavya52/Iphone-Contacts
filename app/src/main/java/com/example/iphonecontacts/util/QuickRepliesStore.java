package com.example.iphonecontacts.util;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;

import androidx.annotation.NonNull;

import com.example.iphonecontacts.R;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Persists user-managed predefined SMS quick-reply messages for incoming calls.
 * Users may create any number of messages, and select up to {@link #MAX_SELECTED}
 * to show on the incoming call screen alongside Custom Message.
 */
public final class QuickRepliesStore {

    public static final int MAX_SELECTED = 5;

    private static final String KEY_REPLIES_JSON = "quick_replies_json";
    private static final String FIELD_ID = "id";
    private static final String FIELD_TEXT = "text";
    private static final String FIELD_SELECTED = "selected";

    public static final class QuickReply {
        @NonNull
        public final String id;
        @NonNull
        public final String text;
        public final boolean selected;

        public QuickReply(@NonNull String id, @NonNull String text, boolean selected) {
            this.id = id;
            this.text = text;
            this.selected = selected;
        }
    }

    private QuickRepliesStore() {
    }

    @NonNull
    public static List<QuickReply> getAll(@NonNull Context context) {
        SharedPreferences prefs = prefs(context);
        if (!prefs.contains(KEY_REPLIES_JSON)) {
            List<QuickReply> defaults = buildDefaults(context);
            save(context, defaults);
            return defaults;
        }
        String raw = prefs.getString(KEY_REPLIES_JSON, "[]");
        List<QuickReply> items = new ArrayList<>();
        int selectedCount = 0;
        try {
            JSONArray array = new JSONArray(raw);
            for (int i = 0; i < array.length(); i++) {
                JSONObject obj = array.optJSONObject(i);
                if (obj == null) {
                    continue;
                }
                String id = obj.optString(FIELD_ID, "");
                String text = obj.optString(FIELD_TEXT, "").trim();
                boolean selected = obj.optBoolean(FIELD_SELECTED, false);
                if (TextUtils.isEmpty(text)) {
                    continue;
                }
                if (TextUtils.isEmpty(id)) {
                    id = UUID.randomUUID().toString();
                }
                if (selected) {
                    if (selectedCount >= MAX_SELECTED) {
                        selected = false;
                    } else {
                        selectedCount++;
                    }
                }
                items.add(new QuickReply(id, text, selected));
            }
        } catch (JSONException ignored) {
            return buildDefaults(context);
        }
        return items;
    }

    @NonNull
    public static List<String> getSelectedTexts(@NonNull Context context) {
        List<String> selected = new ArrayList<>();
        for (QuickReply item : getAll(context)) {
            if (item.selected && selected.size() < MAX_SELECTED) {
                selected.add(item.text);
            }
        }
        return selected;
    }

    public static int getSelectedCount(@NonNull Context context) {
        int count = 0;
        for (QuickReply item : getAll(context)) {
            if (item.selected) {
                count++;
            }
        }
        return count;
    }

    /**
     * Adds a new predefined message. Auto-selects it if fewer than {@link #MAX_SELECTED}
     * messages are currently selected.
     */
    public static void add(@NonNull Context context, @NonNull String text) {
        String trimmed = text.trim();
        if (TextUtils.isEmpty(trimmed)) {
            return;
        }
        List<QuickReply> items = getAll(context);
        int selectedCount = 0;
        for (QuickReply item : items) {
            if (item.selected) {
                selectedCount++;
            }
        }
        boolean autoSelect = selectedCount < MAX_SELECTED;
        items.add(new QuickReply(UUID.randomUUID().toString(), trimmed, autoSelect));
        save(context, items);
    }

    public static void update(@NonNull Context context, @NonNull String id, @NonNull String newText) {
        String trimmed = newText.trim();
        if (TextUtils.isEmpty(trimmed)) {
            return;
        }
        List<QuickReply> items = getAll(context);
        boolean changed = false;
        for (int i = 0; i < items.size(); i++) {
            QuickReply item = items.get(i);
            if (item.id.equals(id)) {
                items.set(i, new QuickReply(item.id, trimmed, item.selected));
                changed = true;
                break;
            }
        }
        if (changed) {
            save(context, items);
        }
    }

    public static void delete(@NonNull Context context, @NonNull String id) {
        List<QuickReply> items = getAll(context);
        boolean removed = false;
        for (int i = items.size() - 1; i >= 0; i--) {
            if (items.get(i).id.equals(id)) {
                items.remove(i);
                removed = true;
                break;
            }
        }
        if (removed) {
            save(context, items);
        }
    }

    /**
     * Updates the selected state for the given message.
     *
     * @return {@code true} if the change was applied, or {@code false} if enabling selection
     *         would exceed {@link #MAX_SELECTED}.
     */
    public static boolean setSelected(@NonNull Context context, @NonNull String id, boolean selected) {
        List<QuickReply> items = getAll(context);
        int selectedCount = 0;
        int targetIndex = -1;
        for (int i = 0; i < items.size(); i++) {
            QuickReply item = items.get(i);
            if (item.selected) {
                selectedCount++;
            }
            if (item.id.equals(id)) {
                targetIndex = i;
            }
        }
        if (targetIndex < 0) {
            return false;
        }
        QuickReply target = items.get(targetIndex);
        if (target.selected == selected) {
            return true;
        }
        if (selected && selectedCount >= MAX_SELECTED) {
            return false;
        }
        items.set(targetIndex, new QuickReply(target.id, target.text, selected));
        save(context, items);
        return true;
    }

    @NonNull
    private static List<QuickReply> buildDefaults(@NonNull Context context) {
        List<QuickReply> defaults = new ArrayList<>(3);
        defaults.add(new QuickReply(
                "default_1", context.getString(R.string.in_call_quick_reply_1), true));
        defaults.add(new QuickReply(
                "default_2", context.getString(R.string.in_call_quick_reply_2), true));
        defaults.add(new QuickReply(
                "default_3", context.getString(R.string.in_call_quick_reply_3), true));
        return defaults;
    }

    private static void save(@NonNull Context context, @NonNull List<QuickReply> items) {
        JSONArray array = new JSONArray();
        for (QuickReply item : items) {
            JSONObject obj = new JSONObject();
            try {
                obj.put(FIELD_ID, item.id);
                obj.put(FIELD_TEXT, item.text);
                obj.put(FIELD_SELECTED, item.selected);
                array.put(obj);
            } catch (JSONException ignored) {
            }
        }
        prefs(context).edit().putString(KEY_REPLIES_JSON, array.toString()).commit();
    }

    private static SharedPreferences prefs(@NonNull Context context) {
        return context.getApplicationContext()
                .getSharedPreferences(ButtonStyleHelper.PREFS_NAME, Context.MODE_PRIVATE);
    }
}
