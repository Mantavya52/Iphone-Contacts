package com.example.iphonecontacts.util;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;

import java.util.ArrayList;
import java.util.List;

/**
 * Runtime permission helpers for Contacts, Call Log, Calling, and Notifications.
 */
public final class PermissionHelper {

    public static final String[] CORE_RUNTIME_PERMISSIONS = new String[]{
            Manifest.permission.READ_CONTACTS,
            Manifest.permission.WRITE_CONTACTS,
            Manifest.permission.READ_CALL_LOG,
            Manifest.permission.WRITE_CALL_LOG,
            Manifest.permission.CALL_PHONE,
            Manifest.permission.READ_PHONE_STATE,
            Manifest.permission.READ_PHONE_NUMBERS
    };

    public static final String[] REQUIRED_PERMISSIONS = buildRequiredPermissions();

    private static String[] buildRequiredPermissions() {
        List<String> permissions = new ArrayList<>();
        for (String permission : CORE_RUNTIME_PERMISSIONS) {
            permissions.add(permission);
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permissions.add(Manifest.permission.POST_NOTIFICATIONS);
        }
        return permissions.toArray(new String[0]);
    }

    private PermissionHelper() {
    }

    public static boolean hasReadContacts(@NonNull Context context) {
        return ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS)
                == PackageManager.PERMISSION_GRANTED;
    }

    public static boolean hasWriteContacts(@NonNull Context context) {
        return ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_CONTACTS)
                == PackageManager.PERMISSION_GRANTED;
    }

    public static boolean hasReadCallLog(@NonNull Context context) {
        return ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALL_LOG)
                == PackageManager.PERMISSION_GRANTED;
    }

    public static boolean hasWriteCallLog(@NonNull Context context) {
        return ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_CALL_LOG)
                == PackageManager.PERMISSION_GRANTED;
    }

    public static boolean hasCallPhone(@NonNull Context context) {
        return ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE)
                == PackageManager.PERMISSION_GRANTED;
    }

    public static boolean hasReadPhoneState(@NonNull Context context) {
        return ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE)
                == PackageManager.PERMISSION_GRANTED;
    }

    public static boolean hasNotificationPermission(@NonNull Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            return true;
        }
        return ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
                == PackageManager.PERMISSION_GRANTED;
    }

    public static boolean hasCorePermissions(@NonNull Context context) {
        return hasReadContacts(context) && hasReadCallLog(context);
    }

    @NonNull
    public static String[] getMissingCoreRuntimePermissions(@NonNull Context context) {
        return getMissingPermissions(context, CORE_RUNTIME_PERMISSIONS);
    }

    @NonNull
    public static String[] getMissingRequiredPermissions(@NonNull Context context) {
        return getMissingPermissions(context, REQUIRED_PERMISSIONS);
    }

    @NonNull
    private static String[] getMissingPermissions(
            @NonNull Context context,
            @NonNull String[] permissions) {
        List<String> missing = new ArrayList<>();
        for (String permission : permissions) {
            if (ContextCompat.checkSelfPermission(context, permission)
                    != PackageManager.PERMISSION_GRANTED) {
                missing.add(permission);
            }
        }
        return missing.toArray(new String[0]);
    }

    public static boolean hasAllRequiredPermissions(@NonNull Context context) {
        return getMissingRequiredPermissions(context).length == 0;
    }
}
