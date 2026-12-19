package com.example.iphonecontacts.ui.main;

import android.Manifest;
import android.app.role.RoleManager;
import android.content.Intent;
import android.content.res.Configuration;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.telecom.Call;
import android.telecom.TelecomManager;
import android.text.TextUtils;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.OvershootInterpolator;

import java.util.Locale;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentTransaction;
import androidx.lifecycle.ViewModelProvider;

import com.example.iphonecontacts.R;
import com.example.iphonecontacts.call.CallManager;
import com.example.iphonecontacts.call.OngoingCallNotificationState;
import com.example.iphonecontacts.databinding.ActivityMainBinding;
import com.example.iphonecontacts.ui.call.InCallActivity;
import com.example.iphonecontacts.ui.calls.CallsFragment;
import com.example.iphonecontacts.ui.contacts.ContactsDirectoryFragment;
import com.example.iphonecontacts.ui.create.CreateEditContactActivity;
import com.example.iphonecontacts.ui.create.PickExistingContactActivity;
import com.example.iphonecontacts.ui.detail.ContactDetailActivity;
import com.example.iphonecontacts.ui.detail.MyCardActivity;
import com.example.iphonecontacts.ui.favorites.FavoriteContactsPickerFragment;
import com.example.iphonecontacts.ui.favorites.FavoritesFragment;
import com.example.iphonecontacts.ui.keypad.KeypadFragment;
import com.example.iphonecontacts.ui.onboarding.LanguageSelectionActivity;
import com.example.iphonecontacts.ui.search.SearchFragment;
import com.example.iphonecontacts.ui.settings.ButtonStyleActivity;
import com.example.iphonecontacts.ui.settings.LedLightActivity;
import com.example.iphonecontacts.ui.settings.SettingsActivity;
import com.example.iphonecontacts.ui.settings.WallpaperActivity;
import com.example.iphonecontacts.util.AppLanguageStore;
import com.example.iphonecontacts.util.ButtonStyleHelper;
import com.example.iphonecontacts.util.IosAnimHelper;
import com.example.iphonecontacts.util.PermissionHelper;

/**
 * Single host Activity managing Calls, Contacts Directory, Keypad, and Search fragments
 * with a persistent floating iOS pill navigation bar and detached circular Search button.
 */
public class MainActivity extends AppCompatActivity {

    public static final String EXTRA_OPEN_CALLS_TAB = "extra_open_calls_tab";

    public enum Tab {
        FAVORITES,
        CALLS,
        CONTACTS,
        KEYPAD
    }

    private static final String PREFS_PERMISSIONS = "startup_permissions_prefs";
    private static final String KEY_INITIAL_RUNTIME_PERMISSIONS_REQUESTED =
            "initial_runtime_permissions_requested";
    private static final String STATE_PENDING_INITIAL_NOTIFICATION_PERM =
            "state_pending_initial_notification_perm";
    private static final String STATE_PENDING_INITIAL_RUNTIME_PERMS =
            "state_pending_initial_runtime_perms";
    private static final String STATE_DEFAULT_DIALER_IN_FLIGHT = "state_default_dialer_in_flight";
    private static final String STATE_NOTIFICATION_PERM_IN_FLIGHT =
            "state_notification_perm_in_flight";
    private static final String STATE_RUNTIME_PERMS_IN_FLIGHT = "state_runtime_perms_in_flight";
    private static final String STATE_UNIFIED_FAVORITES_OPEN = "state_unified_favorites_open";

    private ActivityMainBinding binding;
    private MainViewModel viewModel;

    private Tab currentTab = Tab.CALLS;
    private boolean isSearchOpen = false;
    private boolean isFavoritePickerOpen = false;
    private boolean isUnifiedFavoritesOpen = false;
    private boolean isClassicMode = true;

    private boolean pendingInitialNotificationPermission = false;
    private boolean pendingInitialRuntimePermissions = false;
    private boolean isDefaultDialerPromptInFlight = false;
    private boolean isNotificationPermissionPromptInFlight = false;
    private boolean isRuntimePermissionPromptInFlight = false;
    private boolean isInternalChildActivityInFlight = false;
    private boolean shouldCheckDefaultDialerOnResume = false;
    private int lastLeftInset = 0;
    private int lastTopInset = 0;
    private int lastRightInset = 0;

    private final Handler ongoingCallHandler = new Handler(Looper.getMainLooper());
    private final Runnable ongoingCallStateObserver = this::updateOngoingCallBanner;
    private final Runnable ongoingCallTimerRunnable = new Runnable() {
        @Override
        public void run() {
            updateOngoingCallBanner();
        }
    };

    private FavoritesFragment favoritesFragment;
    private FavoriteContactsPickerFragment favoritePickerFragment;
    private CallsFragment callsFragment;
    private ContactsDirectoryFragment directoryFragment;
    private KeypadFragment keypadFragment;
    private SearchFragment searchFragment;

    private final ActivityResultLauncher<String[]> permissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestMultiplePermissions(), result -> {
                isRuntimePermissionPromptInFlight = false;
                updatePermissionUiAndLoad();
                updateDefaultDialerBanner();
            });

    private final ActivityResultLauncher<String> notificationPermissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
                isNotificationPermissionPromptInFlight = false;
                continueInitialPermissionSequence();
            });

    private final ActivityResultLauncher<Intent> defaultDialerLauncher =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
                isDefaultDialerPromptInFlight = false;
                if (isDefaultPhoneApp()) {
                    updatePermissionUiAndLoad();
                }
                updateDefaultDialerBanner();
                continueInitialPermissionSequence();
            });

    private final ActivityResultLauncher<Intent> childActivityLauncher =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
                isInternalChildActivityInFlight = false;
                if (result.getResultCode() == RESULT_OK) {
                    viewModel.refreshAllData();
                    Intent data = result.getData();
                    if (data != null) {
                        if (data.getBooleanExtra(ContactDetailActivity.EXTRA_OPEN_SEARCH, false)) {
                            openSearch();
                        } else if (data.hasExtra(ContactDetailActivity.EXTRA_SELECTED_TAB)) {
                            String tabName = data.getStringExtra(ContactDetailActivity.EXTRA_SELECTED_TAB);
                            if (tabName != null) {
                                try {
                                    selectTab(Tab.valueOf(tabName));
                                } catch (IllegalArgumentException ignored) {
                                }
                            }
                        }
                    }
                }
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        // Ensure saved theme is applied before super.onCreate/setContentView even if launched directly.
        ButtonStyleHelper.applySavedTheme(this);
        super.onCreate(savedInstanceState);
        if (!AppLanguageStore.isOnboardingCompleted(this)) {
            Intent onboarding = new Intent(this, LanguageSelectionActivity.class);
            if (getIntent() != null) {
                onboarding.putExtra(
                        LanguageSelectionActivity.EXTRA_FORWARD_INTENT,
                        new Intent(getIntent()));
            }
            startActivity(onboarding);
            finish();
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                //noinspection deprecation
                overridePendingTransition(0, 0);
            }
            return;
        }
        WindowCompat.enableEdgeToEdge(getWindow());
        boolean isNight = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        WindowInsetsControllerCompat controller =
                WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
        controller.setAppearanceLightStatusBars(!isNight);
        controller.setAppearanceLightNavigationBars(!isNight);
        binding = ActivityMainBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        viewModel = new ViewModelProvider(this).get(MainViewModel.class);

        setupInsets();
        setupBottomBar();
        setupOngoingCallBanner();
        setupFragments(savedInstanceState);
        setupBackHandler();
        observeLayoutMode();
        updatePermissionUiAndLoad();
        updateDefaultDialerBanner();
        updateOngoingCallBanner();
        handleDialIntent(getIntent());

        if (savedInstanceState == null) {
            if (!hasRequestedInitialRuntimePermissions()) {
                pendingInitialNotificationPermission = true;
                pendingInitialRuntimePermissions = true;
            }
            if (!requestDefaultPhoneAppPrompt()) {
                continueInitialPermissionSequence();
            }
        } else {
            pendingInitialNotificationPermission = savedInstanceState.getBoolean(
                    STATE_PENDING_INITIAL_NOTIFICATION_PERM, false);
            pendingInitialRuntimePermissions = savedInstanceState.getBoolean(
                    STATE_PENDING_INITIAL_RUNTIME_PERMS, false);
            isDefaultDialerPromptInFlight = savedInstanceState.getBoolean(
                    STATE_DEFAULT_DIALER_IN_FLIGHT, false);
            isNotificationPermissionPromptInFlight = savedInstanceState.getBoolean(
                    STATE_NOTIFICATION_PERM_IN_FLIGHT, false);
            isRuntimePermissionPromptInFlight = savedInstanceState.getBoolean(
                    STATE_RUNTIME_PERMS_IN_FLIGHT, false);
            isUnifiedFavoritesOpen = savedInstanceState.getBoolean(
                    STATE_UNIFIED_FAVORITES_OPEN, false);
        }
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putBoolean(
                STATE_PENDING_INITIAL_NOTIFICATION_PERM, pendingInitialNotificationPermission);
        outState.putBoolean(STATE_PENDING_INITIAL_RUNTIME_PERMS, pendingInitialRuntimePermissions);
        outState.putBoolean(STATE_DEFAULT_DIALER_IN_FLIGHT, isDefaultDialerPromptInFlight);
        outState.putBoolean(STATE_NOTIFICATION_PERM_IN_FLIGHT, isNotificationPermissionPromptInFlight);
        outState.putBoolean(STATE_RUNTIME_PERMS_IN_FLIGHT, isRuntimePermissionPromptInFlight);
        outState.putBoolean(STATE_UNIFIED_FAVORITES_OPEN, isUnifiedFavoritesOpen);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleDialIntent(intent);
    }

    private void handleDialIntent(Intent intent) {
        if (intent == null) {
            return;
        }
        if (intent.getBooleanExtra(EXTRA_OPEN_CALLS_TAB, false)) {
            selectTab(Tab.CALLS);
            return;
        }
        String action = intent.getAction();
        if (Intent.ACTION_DIAL.equals(action) || Intent.ACTION_VIEW.equals(action)) {
            selectTab(Tab.KEYPAD);
            Uri data = intent.getData();
            if (data != null && "tel".equalsIgnoreCase(data.getScheme())) {
                String number = data.getSchemeSpecificPart();
                if (!TextUtils.isEmpty(number) && keypadFragment != null) {
                    binding.getRoot().post(() -> keypadFragment.prefillDialedNumber(number));
                }
            }
        }
    }

    private boolean isDefaultPhoneApp() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            RoleManager roleManager = getSystemService(RoleManager.class);
            if (roleManager != null && roleManager.isRoleAvailable(RoleManager.ROLE_DIALER)) {
                return roleManager.isRoleHeld(RoleManager.ROLE_DIALER);
            }
        }
        TelecomManager telecomManager = getSystemService(TelecomManager.class);
        return telecomManager != null
                && getPackageName().equals(telecomManager.getDefaultDialerPackage());
    }

    private boolean requestDefaultPhoneAppPrompt() {
        if (isDefaultPhoneApp() || isDefaultDialerPromptInFlight) {
            return false;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            RoleManager roleManager = getSystemService(RoleManager.class);
            if (roleManager != null && roleManager.isRoleAvailable(RoleManager.ROLE_DIALER)) {
                try {
                    isDefaultDialerPromptInFlight = true;
                    defaultDialerLauncher.launch(
                            roleManager.createRequestRoleIntent(RoleManager.ROLE_DIALER));
                    return true;
                } catch (Exception ignored) {
                    isDefaultDialerPromptInFlight = false;
                }
            }
        }
        Intent intent = new Intent(TelecomManager.ACTION_CHANGE_DEFAULT_DIALER);
        intent.putExtra(TelecomManager.EXTRA_CHANGE_DEFAULT_DIALER_PACKAGE_NAME, getPackageName());
        try {
            isDefaultDialerPromptInFlight = true;
            defaultDialerLauncher.launch(intent);
            return true;
        } catch (Exception ignored) {
            isDefaultDialerPromptInFlight = false;
            return false;
        }
    }

    private boolean hasRequestedInitialRuntimePermissions() {
        return getSharedPreferences(PREFS_PERMISSIONS, MODE_PRIVATE)
                .getBoolean(KEY_INITIAL_RUNTIME_PERMISSIONS_REQUESTED, false);
    }

    private void markInitialRuntimePermissionsRequested() {
        getSharedPreferences(PREFS_PERMISSIONS, MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_INITIAL_RUNTIME_PERMISSIONS_REQUESTED, true)
                .apply();
    }

    /**
     * Advances the first-launch permission sequence after Default Phone App:
     * 1) Notification permission (Android 13+), then 2) Core runtime permissions group.
     */
    private void continueInitialPermissionSequence() {
        if (pendingInitialNotificationPermission) {
            pendingInitialNotificationPermission = false;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                    && !PermissionHelper.hasNotificationPermission(this)
                    && !isNotificationPermissionPromptInFlight) {
                isNotificationPermissionPromptInFlight = true;
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS);
                return;
            }
        }
        if (pendingInitialRuntimePermissions) {
            pendingInitialRuntimePermissions = false;
            requestInitialRuntimePermissionsIfNeeded();
        }
    }

    private void requestInitialRuntimePermissionsIfNeeded() {
        markInitialRuntimePermissionsRequested();
        requestPermissionGroup(PermissionHelper.getMissingCoreRuntimePermissions(this));
    }

    private void requestMissingRequiredPermissions() {
        requestPermissionGroup(PermissionHelper.getMissingRequiredPermissions(this));
    }

    private void requestPermissionGroup(@NonNull String[] missing) {
        if (isRuntimePermissionPromptInFlight || missing.length == 0) {
            return;
        }
        isRuntimePermissionPromptInFlight = true;
        permissionLauncher.launch(missing);
    }

    @Override
    protected void onStart() {
        super.onStart();
        CallManager.getInstance().addCallStateObserver(ongoingCallStateObserver);
        updateOngoingCallBanner();
    }

    @Override
    protected void onStop() {
        CallManager.getInstance().removeCallStateObserver(ongoingCallStateObserver);
        ongoingCallHandler.removeCallbacks(ongoingCallTimerRunnable);
        super.onStop();
        if (!isChangingConfigurations()
                && !isDefaultDialerPromptInFlight
                && !isNotificationPermissionPromptInFlight
                && !isRuntimePermissionPromptInFlight
                && !isInternalChildActivityInFlight) {
            shouldCheckDefaultDialerOnResume = true;
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        isInternalChildActivityInFlight = false;
        if (viewModel != null) {
            viewModel.refreshBlockedState();
        }
        updatePermissionUiAndLoad();
        updateDefaultDialerBanner();
        updateOngoingCallBanner();

        if (shouldCheckDefaultDialerOnResume
                && !isDefaultDialerPromptInFlight
                && !isNotificationPermissionPromptInFlight
                && !isRuntimePermissionPromptInFlight) {
            shouldCheckDefaultDialerOnResume = false;
            requestDefaultPhoneAppPrompt();
        }
    }

    private void setupInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.getRoot(), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            lastLeftInset = systemBars.left;
            lastTopInset = systemBars.top;
            lastRightInset = systemBars.right;
            applyTopInsets();
            int dockHorizPad = getResources().getDimensionPixelSize(R.dimen.ios_bottom_dock_horizontal_padding);
            int bottomPad = getResources().getDimensionPixelSize(R.dimen.ios_bottom_dock_bottom_padding)
                    + systemBars.bottom;
            binding.bottomNavContainer.setPadding(
                    dockHorizPad + systemBars.left,
                    0,
                    dockHorizPad + systemBars.right,
                    bottomPad);
            binding.defaultDialerBanner.setPadding(
                    systemBars.left,
                    systemBars.top,
                    systemBars.right,
                    systemBars.bottom);
            return insets;
        });
    }

    private void applyTopInsets() {
        if (binding == null) {
            return;
        }
        boolean bannerVisible = binding.ongoingCallBanner.getVisibility() == View.VISIBLE;
        if (binding.ongoingCallBanner.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) {
            ViewGroup.MarginLayoutParams lp =
                    (ViewGroup.MarginLayoutParams) binding.ongoingCallBanner.getLayoutParams();
            int topMargin = lastTopInset + Math.round(6f * getResources().getDisplayMetrics().density);
            if (lp.topMargin != topMargin) {
                lp.topMargin = topMargin;
                binding.ongoingCallBanner.setLayoutParams(lp);
            }
        }
        binding.fragmentContainer.setPadding(
                lastLeftInset,
                bannerVisible ? 0 : lastTopInset,
                lastRightInset,
                0);
    }

    private void setupOngoingCallBanner() {
        IosAnimHelper.applySpringTouch(binding.ongoingCallBanner);
        binding.ongoingCallBanner.setOnClickListener(v -> {
            Intent intent = new Intent(this, InCallActivity.class);
            intent.addFlags(
                    Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
            isInternalChildActivityInFlight = true;
            startActivity(intent);
        });
    }

    private void updateOngoingCallBanner() {
        ongoingCallHandler.removeCallbacks(ongoingCallTimerRunnable);
        if (binding == null) {
            return;
        }
        if (!isDefaultPhoneApp()) {
            if (binding.ongoingCallBanner.getVisibility() != View.GONE) {
                binding.ongoingCallBanner.setVisibility(View.GONE);
                applyTopInsets();
            }
            return;
        }
        CallManager.NotificationSnapshot snapshot =
                CallManager.getInstance().getNotificationSnapshot(this);
        if (snapshot.mode != OngoingCallNotificationState.Mode.ONGOING) {
            if (binding.ongoingCallBanner.getVisibility() != View.GONE) {
                binding.ongoingCallBanner.setVisibility(View.GONE);
                applyTopInsets();
            }
            return;
        }

        String displayName = TextUtils.isEmpty(snapshot.displayName)
                ? getString(R.string.unknown)
                : snapshot.displayName;
        binding.tvOngoingCallName.setText(displayName);
        binding.tvOngoingCallStatus.setText(formatOngoingBannerStatus(snapshot));

        if (binding.ongoingCallBanner.getVisibility() != View.VISIBLE) {
            binding.ongoingCallBanner.setVisibility(View.VISIBLE);
            applyTopInsets();
        }
        if (snapshot.state == Call.STATE_ACTIVE) {
            ongoingCallHandler.postDelayed(ongoingCallTimerRunnable, 1000L);
        }
    }

    @NonNull
    private String formatOngoingBannerStatus(@NonNull CallManager.NotificationSnapshot snapshot) {
        if (snapshot.state == Call.STATE_HOLDING) {
            return getString(R.string.in_call_on_hold);
        }
        if (snapshot.state == Call.STATE_CONNECTING) {
            return getString(R.string.in_call_connecting);
        }
        if (snapshot.state == Call.STATE_ACTIVE) {
            if (snapshot.connectTimeMs > 0L) {
                long elapsedSec = Math.max(
                        0L, (System.currentTimeMillis() - snapshot.connectTimeMs) / 1000L);
                long mins = elapsedSec / 60L;
                long secs = elapsedSec % 60L;
                return String.format(Locale.US, "%02d:%02d", mins, secs);
            }
            return "00:00";
        }
        return getString(R.string.in_call_calling);
    }

    private void setupBottomBar() {
        IosAnimHelper.applySpringTouch(binding.tabFavorites);
        IosAnimHelper.applySpringTouch(binding.tabCalls);
        IosAnimHelper.applySpringTouch(binding.tabContacts);
        IosAnimHelper.applySpringTouch(binding.tabKeypad);
        IosAnimHelper.applySpringTouch(binding.btnBottomSearch);
        IosAnimHelper.applySpringTouch(binding.btnGrantPermission);
        IosAnimHelper.applySpringTouch(binding.btnSetDefaultDialer);

        binding.tabFavorites.setOnClickListener(v -> selectTab(Tab.FAVORITES));
        binding.tabCalls.setOnClickListener(v -> selectTab(Tab.CALLS));
        binding.tabContacts.setOnClickListener(v -> selectTab(Tab.CONTACTS));
        binding.tabKeypad.setOnClickListener(v -> selectTab(Tab.KEYPAD));
        binding.btnBottomSearch.setOnClickListener(v -> openSearch());
        binding.btnGrantPermission.setOnClickListener(v -> requestMissingRequiredPermissions());
        binding.btnSetDefaultDialer.setOnClickListener(v -> requestDefaultPhoneAppPrompt());

        binding.tabsRow.addOnLayoutChangeListener((v, left, top, right, bottom,
                                                   oldLeft, oldTop, oldRight, oldBottom) -> {
            if ((right - left) != (oldRight - oldLeft)) {
                updateTabIndicator(currentTab, false);
            }
        });
        binding.tabsRow.post(() -> updateTabIndicator(currentTab, false));
    }

    private void observeLayoutMode() {
        viewModel.getCallLayoutMode().observe(this, mode -> {
            isClassicMode = mode == MainViewModel.CallLayoutMode.CLASSIC;
            binding.tabFavorites.setVisibility(isClassicMode ? View.VISIBLE : View.GONE);
            binding.tvTabCalls.setText(isClassicMode ? R.string.tab_recents : R.string.tab_calls);
            binding.btnBottomSearch.setVisibility(isClassicMode ? View.GONE : View.VISIBLE);

            ViewGroup.MarginLayoutParams lp =
                    (ViewGroup.MarginLayoutParams) binding.bottomPillBar.getLayoutParams();
            int endMargin = isClassicMode ? 0 : (int) (12 * getResources().getDisplayMetrics().density);
            if (lp.getMarginEnd() != endMargin) {
                lp.setMarginEnd(endMargin);
                binding.bottomPillBar.setLayoutParams(lp);
            }

            if (isClassicMode && isUnifiedFavoritesOpen) {
                isUnifiedFavoritesOpen = false;
                if (favoritesFragment != null) {
                    favoritesFragment.setOpenedFromShowAll(false);
                }
                selectTab(Tab.FAVORITES);
            } else if (!isClassicMode && currentTab == Tab.FAVORITES) {
                selectTab(Tab.CALLS);
            } else {
                binding.tabsRow.post(() -> updateTabIndicator(currentTab, false));
            }
        });
    }

    private void setupFragments(Bundle savedInstanceState) {
        if (savedInstanceState == null) {
            favoritesFragment = new FavoritesFragment();
            favoritePickerFragment = new FavoriteContactsPickerFragment();
            callsFragment = new CallsFragment();
            directoryFragment = new ContactsDirectoryFragment();
            keypadFragment = new KeypadFragment();
            searchFragment = new SearchFragment();

            getSupportFragmentManager().beginTransaction()
                    .add(R.id.fragment_container, favoritesFragment, "FAVORITES")
                    .hide(favoritesFragment)
                    .add(R.id.fragment_container, favoritePickerFragment, "FAV_PICKER")
                    .hide(favoritePickerFragment)
                    .add(R.id.fragment_container, directoryFragment, "DIR")
                    .hide(directoryFragment)
                    .add(R.id.fragment_container, keypadFragment, "KEYPAD")
                    .hide(keypadFragment)
                    .add(R.id.fragment_container, searchFragment, "SEARCH")
                    .hide(searchFragment)
                    .add(R.id.fragment_container, callsFragment, "CALLS")
                    .commitNow();
        } else {
            favoritesFragment = (FavoritesFragment) getSupportFragmentManager().findFragmentByTag("FAVORITES");
            favoritePickerFragment = (FavoriteContactsPickerFragment) getSupportFragmentManager().findFragmentByTag("FAV_PICKER");
            callsFragment = (CallsFragment) getSupportFragmentManager().findFragmentByTag("CALLS");
            directoryFragment = (ContactsDirectoryFragment) getSupportFragmentManager().findFragmentByTag("DIR");
            keypadFragment = (KeypadFragment) getSupportFragmentManager().findFragmentByTag("KEYPAD");
            searchFragment = (SearchFragment) getSupportFragmentManager().findFragmentByTag("SEARCH");
        }
    }

    private void setupBackHandler() {
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (!isDefaultPhoneApp()) {
                    setEnabled(false);
                    getOnBackPressedDispatcher().onBackPressed();
                    return;
                }
                if (isFavoritePickerOpen) {
                    closeFavoriteContactPicker();
                } else if (isSearchOpen) {
                    closeSearch();
                } else if (isUnifiedFavoritesOpen) {
                    closeUnifiedFavorites();
                } else if (currentTab != Tab.CALLS) {
                    selectTab(Tab.CALLS);
                } else {
                    setEnabled(false);
                    getOnBackPressedDispatcher().onBackPressed();
                }
            }
        });
    }

    private void updatePermissionUiAndLoad() {
        boolean granted = PermissionHelper.hasCorePermissions(this);
        viewModel.setPermissionsGranted(granted);
        binding.permissionBanner.setVisibility(
                (granted || !isDefaultPhoneApp()) ? View.GONE : View.VISIBLE);
        viewModel.refreshAllData();
    }

    private void updateDefaultDialerBanner() {
        boolean isDefault = isDefaultPhoneApp();
        binding.defaultDialerBanner.setVisibility(isDefault ? View.GONE : View.VISIBLE);
        binding.fragmentContainer.setVisibility(isDefault ? View.VISIBLE : View.GONE);
        binding.bottomNavContainer.setVisibility(
                isDefault && !isSearchOpen && !isFavoritePickerOpen ? View.VISIBLE : View.GONE);
        if (!isDefault) {
            binding.permissionBanner.setVisibility(View.GONE);
            if (binding.ongoingCallBanner.getVisibility() != View.GONE) {
                binding.ongoingCallBanner.setVisibility(View.GONE);
                applyTopInsets();
            }
        } else {
            binding.permissionBanner.setVisibility(
                    PermissionHelper.hasCorePermissions(this) ? View.GONE : View.VISIBLE);
            updateOngoingCallBanner();
        }
    }

    public void selectTab(Tab tab) {
        if (isSearchOpen || isFavoritePickerOpen) {
            closeSearchImmediate();
        }
        if (isUnifiedFavoritesOpen) {
            isUnifiedFavoritesOpen = false;
            if (favoritesFragment != null) {
                favoritesFragment.exitEditModeIfNeeded();
                favoritesFragment.setOpenedFromShowAll(false);
            }
        }
        if (tab == Tab.FAVORITES && !isClassicMode) {
            tab = Tab.CALLS;
        }
        currentTab = tab;
        Fragment target;
        if (tab == Tab.FAVORITES) {
            target = favoritesFragment;
        } else if (tab == Tab.CALLS) {
            target = callsFragment;
        } else if (tab == Tab.KEYPAD) {
            target = keypadFragment;
        } else {
            target = directoryFragment;
        }

        getSupportFragmentManager().executePendingTransactions();
        FragmentTransaction tx = getSupportFragmentManager().beginTransaction();
        for (Fragment f : new Fragment[]{favoritesFragment, favoritePickerFragment, callsFragment, directoryFragment, keypadFragment, searchFragment}) {
            if (f != null) {
                if (f == target) {
                    if (f.isHidden()) {
                        tx.show(f);
                    }
                } else if (!f.isHidden()) {
                    tx.hide(f);
                }
            }
        }
        tx.commitNowAllowingStateLoss();
        if (target != null && target.getView() != null) {
            target.getView().bringToFront();
        }
        if (!isSearchOpen && !isFavoritePickerOpen
                && binding.bottomNavContainer.getVisibility() != View.VISIBLE) {
            setBottomDockHidden(false);
        }
        updateTabIndicator(tab, true);
    }

    public void setBottomDockHidden(boolean hidden) {
        if (binding == null) {
            return;
        }
        binding.bottomNavContainer.animate().cancel();
        if (hidden) {
            if (binding.bottomNavContainer.getVisibility() == View.GONE) {
                return;
            }
            binding.bottomNavContainer.animate()
                    .alpha(0f)
                    .translationY(40f)
                    .setDuration(150)
                    .withEndAction(() -> {
                        if (binding != null) {
                            binding.bottomNavContainer.setVisibility(View.GONE);
                        }
                    })
                    .start();
        } else {
            if (!isDefaultPhoneApp()) {
                binding.bottomNavContainer.setVisibility(View.GONE);
                return;
            }
            binding.bottomNavContainer.setVisibility(View.VISIBLE);
            binding.bottomNavContainer.setAlpha(0f);
            binding.bottomNavContainer.setTranslationY(40f);
            binding.bottomNavContainer.animate()
                    .alpha(1f)
                    .translationY(0f)
                    .setDuration(200)
                    .start();
        }
    }

    public void openSearch() {
        openSearch(false);
    }

    public void openSearch(boolean startVoice) {
        isSearchOpen = true;
        isFavoritePickerOpen = false;
        isUnifiedFavoritesOpen = false;
        if (favoritesFragment != null) {
            favoritesFragment.setOpenedFromShowAll(false);
        }
        updateDefaultDialerBanner();
        binding.bottomNavContainer.animate()
                .alpha(0f)
                .translationY(40f)
                .setDuration(150)
                .withEndAction(() -> binding.bottomNavContainer.setVisibility(View.GONE))
                .start();

        getSupportFragmentManager().executePendingTransactions();
        if (searchFragment != null && searchFragment.getView() != null) {
            searchFragment.getView().bringToFront();
        }
        FragmentTransaction tx = getSupportFragmentManager().beginTransaction();
        tx.setCustomAnimations(android.R.anim.fade_in, android.R.anim.fade_out);
        for (Fragment f : new Fragment[]{favoritesFragment, favoritePickerFragment, callsFragment, directoryFragment, keypadFragment}) {
            if (f != null && !f.isHidden()) {
                tx.hide(f);
            }
        }
        tx.show(searchFragment);
        tx.commitAllowingStateLoss();
        searchFragment.onSearchActivated(startVoice);
    }

    public void closeSearch() {
        isSearchOpen = false;
        updateDefaultDialerBanner();
        if (isDefaultPhoneApp()) {
            binding.bottomNavContainer.setVisibility(View.VISIBLE);
            binding.bottomNavContainer.setAlpha(0f);
            binding.bottomNavContainer.setTranslationY(40f);
            binding.bottomNavContainer.animate()
                    .alpha(1f)
                    .translationY(0f)
                    .setDuration(200)
                    .start();
        }
        selectTab(currentTab);
    }

    public void openFavoriteContactPicker() {
        openContactPicker(FavoriteContactsPickerFragment.PickerMode.FAVORITES);
    }

    public void openBlockedContactPicker() {
        openContactPicker(FavoriteContactsPickerFragment.PickerMode.BLOCK);
    }

    private void openContactPicker(@NonNull FavoriteContactsPickerFragment.PickerMode mode) {
        isFavoritePickerOpen = true;
        isSearchOpen = false;
        updateDefaultDialerBanner();
        binding.bottomNavContainer.animate()
                .alpha(0f)
                .translationY(40f)
                .setDuration(150)
                .withEndAction(() -> binding.bottomNavContainer.setVisibility(View.GONE))
                .start();

        getSupportFragmentManager().executePendingTransactions();
        if (favoritePickerFragment != null && favoritePickerFragment.getView() != null) {
            favoritePickerFragment.getView().bringToFront();
        }
        FragmentTransaction tx = getSupportFragmentManager().beginTransaction();
        tx.setCustomAnimations(R.anim.slide_in_right, R.anim.slide_out_left);
        for (Fragment f : new Fragment[]{favoritesFragment, callsFragment, directoryFragment, keypadFragment, searchFragment}) {
            if (f != null && !f.isHidden()) {
                tx.hide(f);
            }
        }
        if (favoritePickerFragment != null) {
            favoritePickerFragment.setPickerMode(mode);
            tx.show(favoritePickerFragment);
        }
        tx.commitAllowingStateLoss();
        if (favoritePickerFragment != null) {
            favoritePickerFragment.onPickerActivated();
        }
    }

    public void closeFavoriteContactPicker() {
        isFavoritePickerOpen = false;
        updateDefaultDialerBanner();
        if (isDefaultPhoneApp()) {
            binding.bottomNavContainer.setVisibility(View.VISIBLE);
            binding.bottomNavContainer.setAlpha(0f);
            binding.bottomNavContainer.setTranslationY(40f);
            binding.bottomNavContainer.animate()
                    .alpha(1f)
                    .translationY(0f)
                    .setDuration(200)
                    .start();
        }

        getSupportFragmentManager().executePendingTransactions();
        if (isUnifiedFavoritesOpen && !isClassicMode) {
            if (favoritePickerFragment != null && favoritePickerFragment.getView() != null) {
                favoritePickerFragment.getView().bringToFront();
            }
            FragmentTransaction tx = getSupportFragmentManager().beginTransaction();
            tx.setCustomAnimations(R.anim.slide_in_left, R.anim.slide_out_right);
            if (favoritePickerFragment != null && !favoritePickerFragment.isHidden()) {
                tx.hide(favoritePickerFragment);
            }
            if (favoritesFragment != null) {
                tx.show(favoritesFragment);
            }
            tx.commitAllowingStateLoss();
            updateTabIndicator(Tab.CALLS, false);
        } else {
            selectTab(currentTab);
        }
    }

    public void openFavoritesFromShowAll() {
        if (isClassicMode) {
            selectTab(Tab.FAVORITES);
            return;
        }
        if (isSearchOpen || isFavoritePickerOpen) {
            closeSearchImmediate();
        }
        isUnifiedFavoritesOpen = true;
        currentTab = Tab.CALLS;
        if (favoritesFragment != null) {
            favoritesFragment.exitEditModeIfNeeded();
            favoritesFragment.setOpenedFromShowAll(true);
        }
        showUnifiedFavoritesScreen(true);
    }

    public void closeUnifiedFavorites() {
        if (!isUnifiedFavoritesOpen) {
            return;
        }
        isUnifiedFavoritesOpen = false;
        if (favoritesFragment != null) {
            favoritesFragment.exitEditModeIfNeeded();
            favoritesFragment.setOpenedFromShowAll(false);
        }
        getSupportFragmentManager().executePendingTransactions();
        if (favoritesFragment != null && favoritesFragment.getView() != null) {
            favoritesFragment.getView().bringToFront();
        }
        FragmentTransaction tx = getSupportFragmentManager().beginTransaction();
        tx.setCustomAnimations(R.anim.slide_in_left, R.anim.slide_out_right);
        for (Fragment f : new Fragment[]{favoritesFragment, favoritePickerFragment, directoryFragment, keypadFragment, searchFragment}) {
            if (f != null && !f.isHidden()) {
                tx.hide(f);
            }
        }
        if (callsFragment != null) {
            tx.show(callsFragment);
        }
        tx.commitAllowingStateLoss();
        updateTabIndicator(Tab.CALLS, false);
    }

    private void showUnifiedFavoritesScreen(boolean animateSlide) {
        getSupportFragmentManager().executePendingTransactions();
        if (favoritesFragment != null && favoritesFragment.getView() != null) {
            favoritesFragment.getView().bringToFront();
        }
        FragmentTransaction tx = getSupportFragmentManager().beginTransaction();
        if (animateSlide) {
            tx.setCustomAnimations(R.anim.slide_in_right, R.anim.slide_out_left);
        }
        for (Fragment f : new Fragment[]{favoritePickerFragment, callsFragment, directoryFragment, keypadFragment, searchFragment}) {
            if (f != null && !f.isHidden()) {
                tx.hide(f);
            }
        }
        if (favoritesFragment != null) {
            tx.show(favoritesFragment);
        }
        tx.commitAllowingStateLoss();
        updateTabIndicator(Tab.CALLS, false);
    }

    private void closeSearchImmediate() {
        isSearchOpen = false;
        isFavoritePickerOpen = false;
        updateDefaultDialerBanner();
        if (isDefaultPhoneApp()) {
            binding.bottomNavContainer.setVisibility(View.VISIBLE);
            binding.bottomNavContainer.setAlpha(1f);
            binding.bottomNavContainer.setTranslationY(0f);
        }
    }

    private void launchChildActivity(@NonNull Intent intent) {
        isInternalChildActivityInFlight = true;
        childActivityLauncher.launch(intent);
        IosAnimHelper.applyOpenTransition(this);
    }

    public void launchContactDetail(long contactId, String fallbackNumber) {
        Intent intent = new Intent(this, ContactDetailActivity.class);
        intent.putExtra(ContactDetailActivity.EXTRA_CONTACT_ID, contactId);
        intent.putExtra(ContactDetailActivity.EXTRA_PHONE_NUMBER, fallbackNumber);
        intent.putExtra(ContactDetailActivity.EXTRA_ACTIVE_TAB, currentTab.name());
        launchChildActivity(intent);
    }

    public void launchMyCard() {
        Intent intent = new Intent(this, MyCardActivity.class);
        intent.putExtra(MyCardActivity.EXTRA_ACTIVE_TAB, currentTab.name());
        launchChildActivity(intent);
    }

    public void launchCreateContact(String prefilledPhone) {
        Intent intent = new Intent(this, CreateEditContactActivity.class);
        if (prefilledPhone != null) {
            intent.putExtra(CreateEditContactActivity.EXTRA_PREFILLED_PHONE, prefilledPhone);
        }
        launchChildActivity(intent);
    }

    public void launchPickExistingContact(String prefilledPhone) {
        Intent intent = new Intent(this, PickExistingContactActivity.class);
        if (prefilledPhone != null) {
            intent.putExtra(PickExistingContactActivity.EXTRA_PHONE_NUMBER, prefilledPhone);
        }
        launchChildActivity(intent);
    }

    public void launchSettings() {
        launchChildActivity(new Intent(this, SettingsActivity.class));
    }

    public void launchButtonStyleSettings() {
        launchChildActivity(new Intent(this, ButtonStyleActivity.class));
    }

    public void launchWallpaperSettings() {
        launchChildActivity(new Intent(this, WallpaperActivity.class));
    }

    public void launchLedLightSettings() {
        launchChildActivity(new Intent(this, LedLightActivity.class));
    }

    private void updateTabIndicator(Tab tab, boolean animate) {
        int tabCount = isClassicMode ? 4 : 3;
        int visualIndex;
        if (isClassicMode) {
            if (tab == Tab.FAVORITES) {
                visualIndex = 0;
            } else if (tab == Tab.CALLS) {
                visualIndex = 1;
            } else if (tab == Tab.CONTACTS) {
                visualIndex = 2;
            } else {
                visualIndex = 3;
            }
        } else {
            if (tab == Tab.CALLS || tab == Tab.FAVORITES) {
                visualIndex = 0;
            } else if (tab == Tab.CONTACTS) {
                visualIndex = 1;
            } else {
                visualIndex = 2;
            }
        }

        int totalWidth = binding.tabsRow.getWidth();
        if (totalWidth > 0) {
            int tabWidth = totalWidth / tabCount;
            ViewGroup.LayoutParams lp = binding.tabActiveIndicator.getLayoutParams();
            if (lp.width != tabWidth) {
                lp.width = tabWidth;
                binding.tabActiveIndicator.setLayoutParams(lp);
            }
            float targetX = visualIndex * tabWidth;
            if (animate) {
                binding.tabActiveIndicator.animate()
                        .translationX(targetX)
                        .setDuration(250)
                        .setInterpolator(new OvershootInterpolator(0.95f))
                        .start();
            } else {
                binding.tabActiveIndicator.setTranslationX(targetX);
            }
        }

        int blue = ContextCompat.getColor(this, R.color.ios_blue);
        int unselected = ContextCompat.getColor(this, R.color.ios_nav_unselected);

        binding.ivTabFavorites.setColorFilter(tab == Tab.FAVORITES ? blue : unselected);
        binding.tvTabFavorites.setTextColor(tab == Tab.FAVORITES ? blue : unselected);

        binding.ivTabCalls.setColorFilter(tab == Tab.CALLS ? blue : unselected);
        binding.tvTabCalls.setTextColor(tab == Tab.CALLS ? blue : unselected);

        binding.ivTabContacts.setColorFilter(tab == Tab.CONTACTS ? blue : unselected);
        binding.tvTabContacts.setTextColor(tab == Tab.CONTACTS ? blue : unselected);

        binding.ivTabKeypad.setColorFilter(tab == Tab.KEYPAD ? blue : unselected);
        binding.tvTabKeypad.setTextColor(tab == Tab.KEYPAD ? blue : unselected);
    }
}
