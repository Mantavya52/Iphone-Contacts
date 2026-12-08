package com.example.iphonecontacts;

import android.app.Application;

import com.example.iphonecontacts.util.ButtonStyleHelper;

/**
 * Custom {@link Application} subclass responsible for retrieving and applying the user's saved
 * Light/Dark theme before any Activity is created or displayed, preventing an initial flash
 * of the wrong theme on cold start, after removal from recents, force-stop, or device reboot.
 */
public class IPhoneContactsApplication extends Application {

    @Override
    public void onCreate() {
        super.onCreate();
        // Retrieve saved theme preference from SharedPreferences and apply it globally
        // before any Activity inflates its layout or renders its UI.
        ButtonStyleHelper.applySavedTheme(this);
    }
}
