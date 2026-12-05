package com.example.iphonecontacts.util;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.ContactsContract;
import android.telephony.TelephonyManager;
import android.text.TextUtils;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.iphonecontacts.R;

import java.lang.ref.WeakReference;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Resolves and launches Message, Call, and Video actions across native Phone/Messages,
 * Snapchat, and WhatsApp, showing an "App not available" toast when the target app is missing.
 */
public final class ExternalAppActionHelper {

    public enum ActionCategory {
        MESSAGE,
        CALL,
        VIDEO
    }

    public enum AppTarget {
        NATIVE,
        SNAPCHAT,
        WHATSAPP
    }

    private static final String PKG_WHATSAPP = "com.whatsapp";
    private static final String PKG_WHATSAPP_BUSINESS = "com.whatsapp.w4b";
    private static final String PKG_SNAPCHAT = "com.snapchat.android";

    private static final String MIME_WA_MESSAGE = "vnd.android.cursor.item/vnd.com.whatsapp.profile";
    private static final String MIME_WA_CALL = "vnd.android.cursor.item/vnd.com.whatsapp.voip.call";
    private static final String MIME_WA_VIDEO = "vnd.android.cursor.item/vnd.com.whatsapp.video.call";
    private static final String MIME_SNAPCHAT_PREFIX = "vnd.android.cursor.item/vnd.com.snapchat.android";

    private static final String EXTRA_VIDEO_STATE = "android.telecom.extra.START_CALL_WITH_VIDEO_STATE";
    private static final int VIDEO_STATE_BIDIRECTIONAL = 3;

    private static final ExecutorService QUERY_EXECUTOR = Executors.newSingleThreadExecutor();
    private static final Handler MAIN_HANDLER = new Handler(Looper.getMainLooper());

    private ExternalAppActionHelper() {
    }

    /**
     * Launches the requested communication action for a contact/phone number or shows a toast
     * when the target application is unavailable.
     */
    public static void performAction(
            @NonNull Context context,
            @NonNull ActionCategory category,
            @NonNull AppTarget target,
            long contactId,
            @Nullable String phoneNumber) {
        Context appContext = context.getApplicationContext();
        String trimmedNumber = phoneNumber == null ? "" : phoneNumber.trim();

        switch (target) {
            case NATIVE:
                launchNativeAction(appContext, category, trimmedNumber);
                break;
            case SNAPCHAT:
                launchThirdPartyAction(appContext, PKG_SNAPCHAT, MIME_SNAPCHAT_PREFIX, true,
                        contactId, trimmedNumber, false);
                break;
            case WHATSAPP:
                String waMime = category == ActionCategory.CALL
                        ? MIME_WA_CALL
                        : (category == ActionCategory.VIDEO ? MIME_WA_VIDEO : MIME_WA_MESSAGE);
                launchThirdPartyAction(appContext, PKG_WHATSAPP, waMime, false,
                        contactId, trimmedNumber, true);
                break;
        }
    }

    /**
     * Opens the user's WhatsApp chat when tapping Audio Call or Video Call in the WhatsApp
     * popover. Shows "App not found" if WhatsApp is not installed, or an unavailable error toast
     * if the contact/number cannot be opened in WhatsApp.
     */
    public static void performWhatsAppCallAction(
            @NonNull Context context,
            @NonNull ActionCategory category,
            long contactId,
            @Nullable String phoneNumber) {
        Context appContext = context.getApplicationContext();
        String whatsappPkg = resolveInstalledWhatsAppPackage(appContext);
        if (whatsappPkg == null) {
            Toast.makeText(appContext, R.string.app_not_found, Toast.LENGTH_SHORT).show();
            return;
        }

        String trimmedNumber = phoneNumber == null ? "" : phoneNumber.trim();
        if (contactId <= 0 && TextUtils.isEmpty(trimmedNumber)) {
            showWhatsAppUnavailable(appContext, category);
            return;
        }

        WeakReference<Context> callerRef = new WeakReference<>(context);

        if (!PermissionHelper.hasReadContacts(appContext)) {
            Context launchCtx = getUsableLaunchContext(callerRef, appContext);
            String digits = formatWhatsAppDigits(appContext, trimmedNumber);
            if (!tryOpenWhatsAppChatByNumber(launchCtx, whatsappPkg, digits)) {
                showWhatsAppUnavailable(appContext, category);
            }
            return;
        }

        QUERY_EXECUTOR.execute(() -> {
            long targetContactId = contactId;
            if (targetContactId <= 0 && !TextUtils.isEmpty(trimmedNumber)) {
                targetContactId = lookupContactIdByPhone(appContext, trimmedNumber);
            }
            DataRowMatch chatMatch = targetContactId > 0
                    ? queryContactDataRow(appContext, targetContactId, MIME_WA_MESSAGE, false)
                    : null;
            String jidDigits = extractJidDigits(chatMatch != null ? chatMatch.data1 : null);
            String bestDigits = !TextUtils.isEmpty(jidDigits)
                    ? jidDigits
                    : formatWhatsAppDigits(appContext, trimmedNumber);
            final DataRowMatch finalChatMatch = chatMatch;

            MAIN_HANDLER.post(() -> {
                Context launchCtx = getUsableLaunchContext(callerRef, appContext);
                if (tryOpenWhatsAppChatByNumber(launchCtx, whatsappPkg, bestDigits)) {
                    return;
                }
                if (finalChatMatch != null && tryLaunchDataRow(launchCtx, whatsappPkg, finalChatMatch)) {
                    return;
                }
                showWhatsAppUnavailable(appContext, category);
            });
        });
    }

    @Nullable
    private static String resolveInstalledWhatsAppPackage(@NonNull Context context) {
        if (isPackageInstalled(context, PKG_WHATSAPP)) {
            return PKG_WHATSAPP;
        }
        if (isPackageInstalled(context, PKG_WHATSAPP_BUSINESS)) {
            return PKG_WHATSAPP_BUSINESS;
        }
        return null;
    }

    @NonNull
    private static Context getUsableLaunchContext(
            @NonNull WeakReference<Context> callerRef,
            @NonNull Context appContext) {
        Context caller = callerRef.get();
        if (caller instanceof Activity) {
            Activity act = (Activity) caller;
            if (!act.isFinishing() && !act.isDestroyed()) {
                return act;
            }
        }
        return appContext;
    }

    private static boolean tryOpenWhatsAppChatByNumber(
            @NonNull Context context,
            @NonNull String whatsappPkg,
            @NonNull String digits) {
        if (digits.length() < 7) {
            return false;
        }
        boolean needsNewTask = !(context instanceof Activity);

        Intent waIntent = new Intent(
                Intent.ACTION_VIEW,
                Uri.parse("whatsapp://send?phone=" + Uri.encode(digits)));
        waIntent.setPackage(whatsappPkg);
        if (needsNewTask) {
            waIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        }
        try {
            if (waIntent.resolveActivity(context.getPackageManager()) != null) {
                context.startActivity(waIntent);
                return true;
            }
        } catch (Exception ignored) {
        }

        Intent webWaIntent = new Intent(
                Intent.ACTION_VIEW,
                Uri.parse("https://api.whatsapp.com/send?phone=" + Uri.encode(digits)));
        webWaIntent.setPackage(whatsappPkg);
        if (needsNewTask) {
            webWaIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        }
        try {
            if (webWaIntent.resolveActivity(context.getPackageManager()) != null) {
                context.startActivity(webWaIntent);
                return true;
            }
        } catch (Exception ignored) {
        }
        return false;
    }

    @NonNull
    private static String extractJidDigits(@Nullable String data1) {
        if (TextUtils.isEmpty(data1)) {
            return "";
        }
        int atIdx = data1.indexOf('@');
        String userPart = atIdx > 0 ? data1.substring(0, atIdx) : data1;
        return PhoneFormatUtils.normalizeDigits(userPart);
    }

    @NonNull
    private static String formatWhatsAppDigits(@NonNull Context context, @NonNull String rawNumber) {
        String trimmed = rawNumber.trim();
        String digits = PhoneFormatUtils.normalizeDigits(trimmed);
        if (TextUtils.isEmpty(digits)) {
            return "";
        }
        if (trimmed.startsWith("+")) {
            return digits;
        }
        if (digits.startsWith("00") && digits.length() > 10) {
            return digits.substring(2);
        }
        if (digits.length() == 11 && digits.startsWith("0")) {
            String cc = resolveCountryCallingCode(context);
            return TextUtils.isEmpty(cc) ? digits : (cc + digits.substring(1));
        }
        if (digits.length() == 10) {
            String cc = resolveCountryCallingCode(context);
            return TextUtils.isEmpty(cc) ? digits : (cc + digits);
        }
        return digits;
    }

    @NonNull
    private static String resolveCountryCallingCode(@NonNull Context context) {
        String iso = "";
        try {
            TelephonyManager tm = (TelephonyManager) context.getSystemService(Context.TELEPHONY_SERVICE);
            if (tm != null) {
                iso = tm.getSimCountryIso();
                if (TextUtils.isEmpty(iso)) {
                    iso = tm.getNetworkCountryIso();
                }
            }
        } catch (Exception ignored) {
        }
        if (TextUtils.isEmpty(iso)) {
            iso = Locale.getDefault().getCountry();
        }
        if (TextUtils.isEmpty(iso)) {
            return "";
        }
        String code = COUNTRY_CALLING_CODES.get(iso.toUpperCase(Locale.US));
        return code == null ? "" : code;
    }

    private static final Map<String, String> COUNTRY_CALLING_CODES = createCountryCallingCodes();

    private static Map<String, String> createCountryCallingCodes() {
        Map<String, String> map = new HashMap<>();
        map.put("IN", "91");
        map.put("US", "1");
        map.put("CA", "1");
        map.put("GB", "44");
        map.put("AU", "61");
        map.put("AE", "971");
        map.put("SA", "966");
        map.put("SG", "65");
        map.put("DE", "49");
        map.put("FR", "33");
        map.put("PK", "92");
        map.put("BD", "880");
        map.put("NP", "977");
        map.put("LK", "94");
        return map;
    }

    private static void launchNativeAction(
            @NonNull Context context,
            @NonNull ActionCategory category,
            @NonNull String phoneNumber) {
        if (TextUtils.isEmpty(phoneNumber)) {
            showAppNotAvailable(context);
            return;
        }

        if (category == ActionCategory.MESSAGE) {
            Intent sms = new Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + Uri.encode(phoneNumber)));
            if (!tryStartActivity(context, sms)) {
                showAppNotAvailable(context);
            }
            return;
        }

        String action = PermissionHelper.hasCallPhone(context)
                ? Intent.ACTION_CALL
                : Intent.ACTION_DIAL;
        Intent telIntent = new Intent(action, Uri.parse("tel:" + Uri.encode(phoneNumber)));
        if (category == ActionCategory.VIDEO) {
            telIntent.putExtra(EXTRA_VIDEO_STATE, VIDEO_STATE_BIDIRECTIONAL);
        }
        if (tryStartActivity(context, telIntent)) {
            return;
        }
        if (Intent.ACTION_CALL.equals(action)) {
            Intent dialFallback = new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(phoneNumber)));
            if (category == ActionCategory.VIDEO) {
                dialFallback.putExtra(EXTRA_VIDEO_STATE, VIDEO_STATE_BIDIRECTIONAL);
            }
            if (tryStartActivity(context, dialFallback)) {
                return;
            }
        }
        showAppNotAvailable(context);
    }

    private static void launchThirdPartyAction(
            @NonNull Context context,
            @NonNull String packageName,
            @NonNull String mimeOrPrefix,
            boolean prefixMatch,
            long contactId,
            @NonNull String phoneNumber,
            boolean useWhatsAppDeepLinkFallback) {
        if (!isPackageInstalled(context, packageName)) {
            showAppNotAvailable(context);
            return;
        }

        if (contactId > 0 && PermissionHelper.hasReadContacts(context)) {
            QUERY_EXECUTOR.execute(() -> {
                DataRowMatch match = queryContactDataRow(context, contactId, mimeOrPrefix, prefixMatch);
                MAIN_HANDLER.post(() -> {
                    if (match != null && tryLaunchDataRow(context, packageName, match)) {
                        return;
                    }
                    launchThirdPartyFallback(context, packageName, phoneNumber, useWhatsAppDeepLinkFallback);
                });
            });
        } else {
            launchThirdPartyFallback(context, packageName, phoneNumber, useWhatsAppDeepLinkFallback);
        }
    }

    private static void launchThirdPartyFallback(
            @NonNull Context context,
            @NonNull String packageName,
            @NonNull String phoneNumber,
            boolean useWhatsAppDeepLink) {
        if (useWhatsAppDeepLink) {
            String digits = PhoneFormatUtils.normalizeDigits(phoneNumber);
            if (!TextUtils.isEmpty(digits)) {
                Intent waIntent = new Intent(
                        Intent.ACTION_VIEW,
                        Uri.parse("whatsapp://send?phone=" + Uri.encode(digits)));
                waIntent.setPackage(packageName);
                waIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                if (waIntent.resolveActivity(context.getPackageManager()) != null) {
                    try {
                        context.startActivity(waIntent);
                        return;
                    } catch (Exception ignored) {
                    }
                }
            }
        }

        Intent launchIntent = context.getPackageManager().getLaunchIntentForPackage(packageName);
        if (launchIntent != null) {
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            try {
                context.startActivity(launchIntent);
                return;
            } catch (Exception ignored) {
            }
        }
        showAppNotAvailable(context);
    }

    private static boolean tryLaunchDataRow(
            @NonNull Context context,
            @NonNull String packageName,
            @NonNull DataRowMatch match) {
        Uri dataUri = Uri.withAppendedPath(ContactsContract.Data.CONTENT_URI, String.valueOf(match.dataId));
        Intent intent = new Intent(Intent.ACTION_VIEW);
        intent.setDataAndType(dataUri, match.mimeType);
        intent.setPackage(packageName);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        if (!(context instanceof Activity)) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        }
        if (intent.resolveActivity(context.getPackageManager()) == null) {
            return false;
        }
        try {
            context.startActivity(intent);
            return true;
        } catch (Exception ignored) {
            return false;
        }
    }

    @Nullable
    private static DataRowMatch queryContactDataRow(
            @NonNull Context context,
            long contactId,
            @NonNull String mimeOrPrefix,
            boolean prefixMatch) {
        String selection = ContactsContract.Data.CONTACT_ID + "=? AND "
                + ContactsContract.Data.MIMETYPE + (prefixMatch ? " LIKE ?" : "=?");
        String[] args = new String[]{
                String.valueOf(contactId),
                prefixMatch ? (mimeOrPrefix + "%") : mimeOrPrefix
        };
        String[] proj = new String[]{
                ContactsContract.Data._ID,
                ContactsContract.Data.MIMETYPE,
                ContactsContract.Data.DATA1
        };
        try (Cursor c = context.getContentResolver().query(
                ContactsContract.Data.CONTENT_URI, proj, selection, args, null)) {
            if (c != null && c.moveToFirst()) {
                long id = c.getLong(0);
                String mime = c.getString(1);
                String data1 = c.getString(2);
                if (id > 0 && !TextUtils.isEmpty(mime)) {
                    return new DataRowMatch(id, mime, data1);
                }
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    private static boolean tryStartActivity(@NonNull Context context, @NonNull Intent intent) {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (intent.resolveActivity(context.getPackageManager()) == null) {
            return false;
        }
        try {
            context.startActivity(intent);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    public static boolean isPackageInstalled(@NonNull Context context, @NonNull String packageName) {
        PackageManager pm = context.getPackageManager();
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0));
            } else {
                pm.getPackageInfo(packageName, 0);
            }
            return true;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    private static long lookupContactIdByPhone(@NonNull Context context, @NonNull String phoneNumber) {
        Uri lookupUri = Uri.withAppendedPath(
                ContactsContract.PhoneLookup.CONTENT_FILTER_URI,
                Uri.encode(phoneNumber));
        String[] proj = new String[]{ContactsContract.PhoneLookup._ID};
        try (Cursor c = context.getContentResolver().query(lookupUri, proj, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                return c.getLong(0);
            }
        } catch (Exception ignored) {
        }
        return -1;
    }

    private static void showWhatsAppUnavailable(@NonNull Context context, @NonNull ActionCategory category) {
        int msgRes = category == ActionCategory.VIDEO
                ? R.string.wa_video_unavailable
                : R.string.wa_audio_unavailable;
        Toast.makeText(context, msgRes, Toast.LENGTH_SHORT).show();
    }

    private static void showAppNotAvailable(@NonNull Context context) {
        Toast.makeText(context, R.string.app_not_available, Toast.LENGTH_SHORT).show();
    }

    private static final class DataRowMatch {
        final long dataId;
        final String mimeType;
        @Nullable
        final String data1;

        DataRowMatch(long dataId, String mimeType, @Nullable String data1) {
            this.dataId = dataId;
            this.mimeType = mimeType;
            this.data1 = data1;
        }
    }
}
