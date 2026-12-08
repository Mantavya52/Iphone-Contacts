package com.example.iphonecontacts.ui.main;

import android.app.role.RoleManager;
import android.content.Intent;
import android.content.res.Configuration;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.telecom.TelecomManager;
import android.text.TextUtils;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.OvershootInterpolator;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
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
import com.example.iphonecontacts.databinding.ActivityMainBinding;
import com.example.iphonecontacts.ui.calls.CallsFragment;
import com.example.iphonecontacts.ui.contacts.ContactsDirectoryFragment;
import com.example.iphonecontacts.ui.create.CreateEditContactActivity;
import com.example.iphonecontacts.ui.create.PickExistingContactActivity;
import com.example.iphonecontacts.ui.detail.ContactDetailActivity;
import com.example.iphonecontacts.ui.favorites.FavoriteContactsPickerFragment;
import com.example.iphonecontacts.ui.favorites.FavoritesFragment;
import com.example.iphonecontacts.ui.keypad.KeypadFragment;
import com.example.iphonecontacts.ui.search.SearchFragment;
import com.example.iphonecontacts.ui.settings.ButtonStyleActivity;
import com.example.iphonecontacts.ui.settings.LedLightActivity;
import com.example.iphonecontacts.ui.settings.WallpaperActivity;
import com.example.iphonecontacts.util.ButtonStyleHelper;
import com.example.iphonecontacts.util.IosAnimHelper;
import com.example.iphonecontacts.util.PermissionHelper;

/**
 * Single host Activity managing Calls, Contacts Directory, Keypad, and Search fragments
 * with a persistent floating iOS pill navigation bar and detached circular Search button.
 */
public class MainActivity extends AppCompatActivity {

    public enum Tab {
        FAVORITES,
        CALLS,
        CONTACTS,
        KEYPAD
    }

    private ActivityMainBinding binding;
    private MainViewModel viewModel;

    private Tab currentTab = Tab.CALLS;
    private boolean isSearchOpen = false;
    private boolean isFavoritePickerOpen = false;
    private boolean isClassicMode = true;

    private FavoritesFragment favoritesFragment;
    private FavoriteContactsPickerFragment favoritePickerFragment;
    private CallsFragment callsFragment;
    private ContactsDirectoryFragment directoryFragment;
    private KeypadFragment keypadFragment;
    private SearchFragment searchFragment;

    private final ActivityResultLauncher<String[]> permissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestMultiplePermissions(), result -> {
                updatePermissionUiAndLoad();
            });

    private final ActivityResultLauncher<Intent> defaultDialerLauncher =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
                requestCorePermissionsIfNeeded();
            });

    private final ActivityResultLauncher<Intent> childActivityLauncher =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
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
        setupFragments(savedInstanceState);
        setupBackHandler();
        observeLayoutMode();
        updatePermissionUiAndLoad();
        handleDialIntent(getIntent());

        if (savedInstanceState == null) {
            if (!requestDefaultPhoneAppPrompt()) {
                requestCorePermissionsIfNeeded();
            }
        } else {
            requestCorePermissionsIfNeeded();
        }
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
        if (isDefaultPhoneApp()) {
            return false;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            RoleManager roleManager = getSystemService(RoleManager.class);
            if (roleManager != null && roleManager.isRoleAvailable(RoleManager.ROLE_DIALER)) {
                defaultDialerLauncher.launch(
                        roleManager.createRequestRoleIntent(RoleManager.ROLE_DIALER));
                return true;
            }
        }
        Intent intent = new Intent(TelecomManager.ACTION_CHANGE_DEFAULT_DIALER);
        intent.putExtra(TelecomManager.EXTRA_CHANGE_DEFAULT_DIALER_PACKAGE_NAME, getPackageName());
        try {
            defaultDialerLauncher.launch(intent);
            return true;
        } catch (Exception ignored) {
            return false;
        }
    }

    private void requestCorePermissionsIfNeeded() {
        if (!PermissionHelper.hasCorePermissions(this)) {
            permissionLauncher.launch(PermissionHelper.REQUIRED_PERMISSIONS);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (PermissionHelper.hasCorePermissions(this)) {
            binding.permissionBanner.setVisibility(View.GONE);
            viewModel.setPermissionsGranted(true);
            viewModel.refreshAllData();
        }
    }

    private void setupInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.getRoot(), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            binding.fragmentContainer.setPadding(systemBars.left, systemBars.top, systemBars.right, 0);
            int dockHorizPad = getResources().getDimensionPixelSize(R.dimen.ios_bottom_dock_horizontal_padding);
            int bottomPad = getResources().getDimensionPixelSize(R.dimen.ios_bottom_dock_bottom_padding)
                    + systemBars.bottom;
            binding.bottomNavContainer.setPadding(
                    dockHorizPad + systemBars.left,
                    0,
                    dockHorizPad + systemBars.right,
                    bottomPad);
            return insets;
        });
    }

    private void setupBottomBar() {
        IosAnimHelper.applySpringTouch(binding.tabFavorites);
        IosAnimHelper.applySpringTouch(binding.tabCalls);
        IosAnimHelper.applySpringTouch(binding.tabContacts);
        IosAnimHelper.applySpringTouch(binding.tabKeypad);
        IosAnimHelper.applySpringTouch(binding.btnBottomSearch);
        IosAnimHelper.applySpringTouch(binding.btnGrantPermission);

        binding.tabFavorites.setOnClickListener(v -> selectTab(Tab.FAVORITES));
        binding.tabCalls.setOnClickListener(v -> selectTab(Tab.CALLS));
        binding.tabContacts.setOnClickListener(v -> selectTab(Tab.CONTACTS));
        binding.tabKeypad.setOnClickListener(v -> selectTab(Tab.KEYPAD));
        binding.btnBottomSearch.setOnClickListener(v -> openSearch());
        binding.btnGrantPermission.setOnClickListener(v ->
                permissionLauncher.launch(PermissionHelper.REQUIRED_PERMISSIONS));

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

            if (!isClassicMode && currentTab == Tab.FAVORITES) {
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
                if (isFavoritePickerOpen) {
                    closeFavoriteContactPicker();
                } else if (isSearchOpen) {
                    closeSearch();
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
        binding.permissionBanner.setVisibility(granted ? View.GONE : View.VISIBLE);
        viewModel.refreshAllData();
    }

    public void selectTab(Tab tab) {
        if (isSearchOpen || isFavoritePickerOpen) {
            closeSearchImmediate();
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

        FragmentTransaction tx = getSupportFragmentManager().beginTransaction();
        for (Fragment f : new Fragment[]{favoritesFragment, favoritePickerFragment, callsFragment, directoryFragment, keypadFragment, searchFragment}) {
            if (f != null) {
                if (f == target) {
                    tx.show(f);
                } else {
                    tx.hide(f);
                }
            }
        }
        tx.commitNowAllowingStateLoss();
        updateTabIndicator(tab, true);
    }

    public void openSearch() {
        openSearch(false);
    }

    public void openSearch(boolean startVoice) {
        isSearchOpen = true;
        isFavoritePickerOpen = false;
        binding.bottomNavContainer.animate()
                .alpha(0f)
                .translationY(40f)
                .setDuration(150)
                .withEndAction(() -> binding.bottomNavContainer.setVisibility(View.GONE))
                .start();

        FragmentTransaction tx = getSupportFragmentManager().beginTransaction();
        tx.setCustomAnimations(android.R.anim.fade_in, android.R.anim.fade_out);
        for (Fragment f : new Fragment[]{favoritesFragment, favoritePickerFragment, callsFragment, directoryFragment, keypadFragment}) {
            if (f != null) {
                tx.hide(f);
            }
        }
        tx.show(searchFragment);
        tx.commitNowAllowingStateLoss();
        searchFragment.onSearchActivated(startVoice);
    }

    public void closeSearch() {
        isSearchOpen = false;
        binding.bottomNavContainer.setVisibility(View.VISIBLE);
        binding.bottomNavContainer.setAlpha(0f);
        binding.bottomNavContainer.setTranslationY(40f);
        binding.bottomNavContainer.animate()
                .alpha(1f)
                .translationY(0f)
                .setDuration(200)
                .start();
        selectTab(currentTab);
    }

    public void openFavoriteContactPicker() {
        isFavoritePickerOpen = true;
        isSearchOpen = false;
        binding.bottomNavContainer.animate()
                .alpha(0f)
                .translationY(40f)
                .setDuration(150)
                .withEndAction(() -> binding.bottomNavContainer.setVisibility(View.GONE))
                .start();

        FragmentTransaction tx = getSupportFragmentManager().beginTransaction();
        tx.setCustomAnimations(R.anim.slide_in_right, R.anim.slide_out_left);
        for (Fragment f : new Fragment[]{favoritesFragment, callsFragment, directoryFragment, keypadFragment, searchFragment}) {
            if (f != null) {
                tx.hide(f);
            }
        }
        tx.show(favoritePickerFragment);
        tx.commitNowAllowingStateLoss();
        favoritePickerFragment.onPickerActivated();
    }

    public void closeFavoriteContactPicker() {
        isFavoritePickerOpen = false;
        binding.bottomNavContainer.setVisibility(View.VISIBLE);
        binding.bottomNavContainer.setAlpha(0f);
        binding.bottomNavContainer.setTranslationY(40f);
        binding.bottomNavContainer.animate()
                .alpha(1f)
                .translationY(0f)
                .setDuration(200)
                .start();
        selectTab(currentTab);
    }

    private void closeSearchImmediate() {
        isSearchOpen = false;
        isFavoritePickerOpen = false;
        binding.bottomNavContainer.setVisibility(View.VISIBLE);
        binding.bottomNavContainer.setAlpha(1f);
        binding.bottomNavContainer.setTranslationY(0f);
    }

    public void launchContactDetail(long contactId, String fallbackNumber) {
        Intent intent = new Intent(this, ContactDetailActivity.class);
        intent.putExtra(ContactDetailActivity.EXTRA_CONTACT_ID, contactId);
        intent.putExtra(ContactDetailActivity.EXTRA_PHONE_NUMBER, fallbackNumber);
        intent.putExtra(ContactDetailActivity.EXTRA_ACTIVE_TAB, currentTab.name());
        childActivityLauncher.launch(intent);
        IosAnimHelper.applyOpenTransition(this);
    }

    public void launchCreateContact(String prefilledPhone) {
        Intent intent = new Intent(this, CreateEditContactActivity.class);
        if (prefilledPhone != null) {
            intent.putExtra(CreateEditContactActivity.EXTRA_PREFILLED_PHONE, prefilledPhone);
        }
        childActivityLauncher.launch(intent);
        IosAnimHelper.applyOpenTransition(this);
    }

    public void launchPickExistingContact(String prefilledPhone) {
        Intent intent = new Intent(this, PickExistingContactActivity.class);
        if (prefilledPhone != null) {
            intent.putExtra(PickExistingContactActivity.EXTRA_PHONE_NUMBER, prefilledPhone);
        }
        childActivityLauncher.launch(intent);
        IosAnimHelper.applyOpenTransition(this);
    }

    public void launchButtonStyleSettings() {
        Intent intent = new Intent(this, ButtonStyleActivity.class);
        childActivityLauncher.launch(intent);
        IosAnimHelper.applyOpenTransition(this);
    }

    public void launchWallpaperSettings() {
        Intent intent = new Intent(this, WallpaperActivity.class);
        childActivityLauncher.launch(intent);
        IosAnimHelper.applyOpenTransition(this);
    }

    public void launchLedLightSettings() {
        Intent intent = new Intent(this, LedLightActivity.class);
        childActivityLauncher.launch(intent);
        IosAnimHelper.applyOpenTransition(this);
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
