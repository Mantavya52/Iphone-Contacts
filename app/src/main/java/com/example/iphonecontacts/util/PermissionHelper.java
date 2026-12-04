package com.example.iphonecontacts.util;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;

import androidx.core.content.ContextCompat;

/**
 * Runtime permission helpers for Contacts, Call Log, and Calling.
 */
public final class PermissionHelper {

    public static final String[] REQUIRED_PERMISSIONS = new String[]{
            Manifest.permission.READ_CONTACTS,
            Manifest.permission.WRITE_CONTACTS,
            Manifest.permission.READ_CALL_LOG,
            Manifest.permission.WRITE_CALL_LOG,
            Manifest.permission.CALL_PHONE
    };

    private PermissionHelper() {
    }

    public static boolean hasReadContacts(Context context) {
        return ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS)
                == PackageManager.PERMISSION_GRANTED;
    }

    public static boolean hasWriteContacts(Context context) {
        return ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_CONTACTS)
                == PackageManager.PERMISSION_GRANTED;
    }

    public static boolean hasReadCallLog(Context context) {
        return ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALL_LOG)
                == PackageManager.PERMISSION_GRANTED;
    }

    public static boolean hasWriteCallLog(Context context) {
        return ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_CALL_LOG)
                == PackageManager.PERMISSION_GRANTED;
    }

    public static boolean hasCallPhone(Context context) {
        return ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE)
                == PackageManager.PERMISSION_GRANTED;
    }

    public static boolean hasCorePermissions(Context context) {
        return hasReadContacts(context) && hasReadCallLog(context);
    }
}
