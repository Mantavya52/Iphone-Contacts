package com.example.iphonecontacts.data.repository;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.iphonecontacts.data.model.Contact;
import com.example.iphonecontacts.data.model.MyCard;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;

/**
 * App-private repository for the user's own "My Card" personal details.
 * Stored in SharedPreferences + internal app files, completely isolated from device contacts.
 */
public class MyCardRepository {

    private static final String PREFS_NAME = "ios_my_card_prefs";
    private static final String KEY_MY_CARD_JSON = "my_card_json";
    private static final String PHOTO_FILE_NAME = "my_card_photo.jpg";

    private static volatile MyCardRepository instance;

    private final Context appContext;
    private final SharedPreferences prefs;

    private MyCardRepository(@NonNull Context context) {
        this.appContext = context.getApplicationContext();
        this.prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    public static MyCardRepository getInstance(@NonNull Context context) {
        if (instance == null) {
            synchronized (MyCardRepository.class) {
                if (instance == null) {
                    instance = new MyCardRepository(context);
                }
            }
        }
        return instance;
    }

    @NonNull
    public synchronized MyCard loadMyCard() {
        String raw = prefs.getString(KEY_MY_CARD_JSON, null);
        MyCard card = new MyCard();
        if (TextUtils.isEmpty(raw)) {
            return card;
        }
        try {
            JSONObject obj = new JSONObject(raw);
            card.firstName = obj.optString("firstName", "");
            card.lastName = obj.optString("lastName", "");
            card.pronouns = obj.optString("pronouns", "");
            card.company = obj.optString("company", "");
            card.street = obj.optString("street", "");
            card.city = obj.optString("city", "");
            card.state = obj.optString("state", "");
            card.postalCode = obj.optString("postalCode", "");
            card.country = obj.optString("country", "");
            card.birthdayIso = obj.optString("birthdayIso", "");
            card.notes = obj.optString("notes", "");
            card.photoPath = obj.optString("photoPath", "");
            card.photoUpdatedAt = obj.optLong("photoUpdatedAt", 0L);

            if (!TextUtils.isEmpty(card.photoPath) && !new File(card.photoPath).exists()) {
                card.photoPath = "";
                card.photoUpdatedAt = 0L;
            }

            JSONArray phonesArr = obj.optJSONArray("phones");
            if (phonesArr != null) {
                for (int i = 0; i < phonesArr.length(); i++) {
                    JSONObject pObj = phonesArr.optJSONObject(i);
                    if (pObj == null) {
                        continue;
                    }
                    String num = pObj.optString("number", "").trim();
                    if (TextUtils.isEmpty(num)) {
                        continue;
                    }
                    String label = pObj.optString("label", "mobile");
                    boolean isPrimary = pObj.optBoolean("isPrimary", false);
                    boolean isDefault = pObj.optBoolean("isDefault", false);
                    card.phones.add(new Contact.PhoneEntry(num, label, isPrimary, isDefault));
                }
            }

            JSONArray emailsArr = obj.optJSONArray("emails");
            if (emailsArr != null) {
                for (int i = 0; i < emailsArr.length(); i++) {
                    JSONObject eObj = emailsArr.optJSONObject(i);
                    if (eObj == null) {
                        continue;
                    }
                    String addr = eObj.optString("address", "").trim();
                    if (TextUtils.isEmpty(addr)) {
                        continue;
                    }
                    String label = eObj.optString("label", "home");
                    card.emails.add(new Contact.EmailEntry(addr, label));
                }
            }
        } catch (Exception ignored) {
        }
        return card;
    }

    public synchronized void saveMyCard(
            @NonNull MyCard card,
            @Nullable byte[] newPhotoBytes,
            boolean removePhoto) {
        File photoFile = new File(appContext.getFilesDir(), PHOTO_FILE_NAME);
        if (removePhoto) {
            if (photoFile.exists()) {
                //noinspection ResultOfMethodCallIgnored
                photoFile.delete();
            }
            card.photoPath = "";
            card.photoUpdatedAt = 0L;
        } else if (newPhotoBytes != null && newPhotoBytes.length > 0) {
            try (FileOutputStream fos = new FileOutputStream(photoFile, false)) {
                fos.write(newPhotoBytes);
                fos.flush();
                card.photoPath = photoFile.getAbsolutePath();
                card.photoUpdatedAt = System.currentTimeMillis();
            } catch (IOException ignored) {
            }
        } else if (!TextUtils.isEmpty(card.photoPath) && !new File(card.photoPath).exists()) {
            card.photoPath = "";
            card.photoUpdatedAt = 0L;
        }

        persistJson(card);
    }

    public synchronized void updateNotes(@Nullable String notes) {
        MyCard card = loadMyCard();
        card.notes = notes == null ? "" : notes.trim();
        persistJson(card);
    }

    public synchronized boolean updatePhoto(@Nullable byte[] photoBytes) {
        if (photoBytes == null || photoBytes.length == 0) {
            return false;
        }
        MyCard card = loadMyCard();
        saveMyCard(card, photoBytes, false);
        return !TextUtils.isEmpty(card.photoPath);
    }

    public synchronized void clearMyCard() {
        File photoFile = new File(appContext.getFilesDir(), PHOTO_FILE_NAME);
        if (photoFile.exists()) {
            //noinspection ResultOfMethodCallIgnored
            photoFile.delete();
        }
        prefs.edit().remove(KEY_MY_CARD_JSON).apply();
    }

    private void persistJson(@NonNull MyCard card) {
        try {
            JSONObject obj = new JSONObject();
            obj.put("firstName", safeTrim(card.firstName));
            obj.put("lastName", safeTrim(card.lastName));
            obj.put("pronouns", safeTrim(card.pronouns));
            obj.put("company", safeTrim(card.company));
            obj.put("street", safeTrim(card.street));
            obj.put("city", safeTrim(card.city));
            obj.put("state", safeTrim(card.state));
            obj.put("postalCode", safeTrim(card.postalCode));
            obj.put("country", safeTrim(card.country));
            obj.put("birthdayIso", safeTrim(card.birthdayIso));
            obj.put("notes", safeTrim(card.notes));
            obj.put("photoPath", card.photoPath == null ? "" : card.photoPath);
            obj.put("photoUpdatedAt", card.photoUpdatedAt);

            JSONArray phonesArr = new JSONArray();
            for (Contact.PhoneEntry p : card.getValidPhones()) {
                JSONObject pObj = new JSONObject();
                pObj.put("number", p.number.trim());
                pObj.put("label", TextUtils.isEmpty(p.label) ? "mobile" : p.label);
                pObj.put("isPrimary", p.isPrimary);
                pObj.put("isDefault", p.isDefault);
                phonesArr.put(pObj);
            }
            obj.put("phones", phonesArr);

            JSONArray emailsArr = new JSONArray();
            for (Contact.EmailEntry e : card.getValidEmails()) {
                JSONObject eObj = new JSONObject();
                eObj.put("address", e.address.trim());
                eObj.put("label", TextUtils.isEmpty(e.label) ? "home" : e.label);
                emailsArr.put(eObj);
            }
            obj.put("emails", emailsArr);

            prefs.edit().putString(KEY_MY_CARD_JSON, obj.toString()).apply();
        } catch (Exception ignored) {
        }
    }

    private static String safeTrim(@Nullable String s) {
        return s == null ? "" : s.trim();
    }
}
