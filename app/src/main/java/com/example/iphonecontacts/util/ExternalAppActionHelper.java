package com.example.iphonecontacts.util;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.ContactsContract;
import android.text.TextUtils;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.example.iphonecontacts.R;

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
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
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
        String[] proj = new String[]{ContactsContract.Data._ID, ContactsContract.Data.MIMETYPE};
        try (Cursor c = context.getContentResolver().query(
                ContactsContract.Data.CONTENT_URI, proj, selection, args, null)) {
            if (c != null && c.moveToFirst()) {
                long id = c.getLong(0);
                String mime = c.getString(1);
                if (id > 0 && !TextUtils.isEmpty(mime)) {
                    return new DataRowMatch(id, mime);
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

    private static void showAppNotAvailable(@NonNull Context context) {
        Toast.makeText(context, R.string.app_not_available, Toast.LENGTH_SHORT).show();
    }

    private static final class DataRowMatch {
        final long dataId;
        final String mimeType;

        DataRowMatch(long dataId, String mimeType) {
            this.dataId = dataId;
            this.mimeType = mimeType;
        }
    }
}
