package com.example.iphonecontacts.ui.favorites;

import android.os.Bundle;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import android.widget.RelativeLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.iphonecontacts.R;
import com.example.iphonecontacts.data.model.FavoriteContact;
import com.example.iphonecontacts.databinding.FragmentFavoritesBinding;
import com.example.iphonecontacts.ui.main.MainActivity;
import com.example.iphonecontacts.ui.main.MainViewModel;
import com.example.iphonecontacts.util.IosAnimHelper;
import com.example.iphonecontacts.util.LiquidGlassHelper;
import com.example.iphonecontacts.util.PhoneFormatUtils;

/**
 * Classic mode Favourites screen matching iOS Classic Favourites & Edit Mode UI.
 */
public class FavoritesFragment extends Fragment {

    private static final String STATE_OPENED_FROM_SHOW_ALL = "state_opened_from_show_all";

    private FragmentFavoritesBinding binding;
    private MainViewModel viewModel;
    private FavoritesListAdapter adapter;
    private ItemTouchHelper itemTouchHelper;
    private boolean isEditMode = false;
    private boolean openedFromShowAll = false;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentFavoritesBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        viewModel = new ViewModelProvider(requireActivity()).get(MainViewModel.class);

        if (savedInstanceState != null) {
            openedFromShowAll = savedInstanceState.getBoolean(STATE_OPENED_FROM_SHOW_ALL, false);
        }

        IosAnimHelper.applySpringTouch(binding.btnFavoritesBack);
        IosAnimHelper.applySpringTouch(binding.btnEditFavorites);
        IosAnimHelper.applySpringTouch(binding.btnDoneFavorites);
        IosAnimHelper.applySpringTouch(binding.btnAddFavorite);

        ViewCompat.setOnApplyWindowInsetsListener(binding.getRoot(), (v, insets) -> {
            Insets sys = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            if (binding != null) {
                int listBottomPad = getResources().getDimensionPixelSize(
                        R.dimen.ios_list_bottom_clearance) + sys.bottom;
                if (binding.rvFavorites.getPaddingBottom() != listBottomPad) {
                    binding.rvFavorites.setPadding(
                            binding.rvFavorites.getPaddingLeft(),
                            binding.rvFavorites.getPaddingTop(),
                            binding.rvFavorites.getPaddingRight(),
                            listBottomPad);
                }
            }
            return insets;
        });
        ViewCompat.requestApplyInsets(binding.getRoot());

        adapter = new FavoritesListAdapter(new FavoritesListAdapter.OnFavoriteRowListener() {
            @Override
            public void onFavoriteCall(@NonNull FavoriteContact favorite) {
                if (!TextUtils.isEmpty(favorite.phoneNumber)) {
                    PhoneFormatUtils.placeCall(requireContext(), favorite.phoneNumber);
                }
            }

            @Override
            public void onFavoriteInfo(@NonNull FavoriteContact favorite) {
                if (favorite.contact != null && getActivity() instanceof MainActivity) {
                    ((MainActivity) getActivity()).launchContactDetail(
                            favorite.contact.id, favorite.phoneNumber);
                }
            }

            @Override
            public void onFavoriteRemove(@NonNull FavoriteContact favorite) {
                viewModel.removeFavorite(favorite);
            }

            @Override
            public void onStartDrag(@NonNull RecyclerView.ViewHolder viewHolder) {
                if (itemTouchHelper != null) {
                    itemTouchHelper.startDrag(viewHolder);
                }
            }
        });

        LinearLayoutManager favLm = new LinearLayoutManager(requireContext());
        binding.rvFavorites.setLayoutManager(favLm);
        binding.rvFavorites.setAdapter(adapter);

        binding.favoritesHeaderBlur.attachToRecyclerView(binding.rvFavorites);
        LiquidGlassHelper.attachScrollGlassScrim(binding.rvFavorites, binding.favoritesHeaderScrim);
        binding.favoritesTopContainer.addOnLayoutChangeListener((v, left, top, right, bottom,
                                                                 oldLeft, oldTop, oldRight, oldBottom) -> {
            int headerHeight = bottom - top;
            if (binding != null && headerHeight > 0 && binding.rvFavorites.getPaddingTop() != headerHeight) {
                boolean atTop = !binding.rvFavorites.canScrollVertically(-1);
                binding.rvFavorites.setPadding(
                        binding.rvFavorites.getPaddingLeft(),
                        headerHeight,
                        binding.rvFavorites.getPaddingRight(),
                        binding.rvFavorites.getPaddingBottom());
                ViewGroup.LayoutParams scrimLp = binding.favoritesHeaderScrim.getLayoutParams();
                if (scrimLp != null && scrimLp.height != headerHeight + 24) {
                    scrimLp.height = headerHeight + (int) (18 * getResources().getDisplayMetrics().density);
                    binding.favoritesHeaderScrim.setLayoutParams(scrimLp);
                }
                ViewGroup.LayoutParams blurLp = binding.favoritesHeaderBlur.getLayoutParams();
                if (blurLp != null && blurLp.height != headerHeight) {
                    blurLp.height = headerHeight;
                    binding.favoritesHeaderBlur.setLayoutParams(blurLp);
                }
                if (atTop) {
                    favLm.scrollToPositionWithOffset(0, headerHeight);
                }
            }
        });

        itemTouchHelper = new ItemTouchHelper(new ItemTouchHelper.SimpleCallback(
                ItemTouchHelper.UP | ItemTouchHelper.DOWN, 0) {
            @Override
            public boolean isLongPressDragEnabled() {
                return false;
            }

            @Override
            public boolean onMove(@NonNull RecyclerView recyclerView,
                                  @NonNull RecyclerView.ViewHolder viewHolder,
                                  @NonNull RecyclerView.ViewHolder target) {
                int from = viewHolder.getBindingAdapterPosition();
                int to = target.getBindingAdapterPosition();
                adapter.moveItem(from, to);
                viewModel.moveFavorite(from, to);
                return true;
            }

            @Override
            public void onSwiped(@NonNull RecyclerView.ViewHolder viewHolder, int direction) {
            }
        });
        itemTouchHelper.attachToRecyclerView(binding.rvFavorites);

        binding.btnFavoritesBack.setOnClickListener(v -> {
            if (getActivity() instanceof MainActivity) {
                ((MainActivity) getActivity()).closeUnifiedFavorites();
            }
        });
        binding.btnEditFavorites.setOnClickListener(v -> setEditMode(true));
        binding.btnDoneFavorites.setOnClickListener(v -> setEditMode(false));
        binding.btnAddFavorite.setOnClickListener(v -> {
            if (getActivity() instanceof MainActivity) {
                ((MainActivity) getActivity()).openFavoriteContactPicker();
            }
        });

        applyHeaderModeUi();

        viewModel.getAllFavorites().observe(getViewLifecycleOwner(), favs -> {
            adapter.submitList(favs);
            boolean isEmpty = favs == null || favs.isEmpty();
            binding.tvFavoritesEmpty.setVisibility(isEmpty ? View.VISIBLE : View.GONE);
        });
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putBoolean(STATE_OPENED_FROM_SHOW_ALL, openedFromShowAll);
    }

    public void setOpenedFromShowAll(boolean fromShowAll) {
        this.openedFromShowAll = fromShowAll;
        if (binding != null) {
            applyHeaderModeUi();
        }
    }

    public void exitEditModeIfNeeded() {
        if (isEditMode) {
            if (binding != null) {
                setEditMode(false);
            } else {
                isEditMode = false;
            }
        }
    }

    private void setEditMode(boolean editing) {
        isEditMode = editing;
        applyHeaderModeUi();
        adapter.setEditMode(editing);
    }

    private void applyHeaderModeUi() {
        if (binding == null) {
            return;
        }
        binding.btnFavoritesBack.setVisibility((openedFromShowAll && !isEditMode) ? View.VISIBLE : View.GONE);
        binding.btnEditFavorites.setVisibility(isEditMode ? View.GONE : View.VISIBLE);
        binding.btnDoneFavorites.setVisibility(isEditMode ? View.VISIBLE : View.GONE);
        binding.btnAddFavorite.setVisibility(isEditMode ? View.GONE : View.VISIBLE);

        RelativeLayout.LayoutParams editLp =
                (RelativeLayout.LayoutParams) binding.btnEditFavorites.getLayoutParams();
        if (openedFromShowAll) {
            editLp.removeRule(RelativeLayout.ALIGN_PARENT_START);
            editLp.addRule(RelativeLayout.START_OF, R.id.btn_add_favorite);
            editLp.setMarginEnd((int) (10 * getResources().getDisplayMetrics().density));
        } else {
            editLp.removeRule(RelativeLayout.START_OF);
            editLp.addRule(RelativeLayout.ALIGN_PARENT_START);
            editLp.setMarginEnd(0);
        }
        binding.btnEditFavorites.setLayoutParams(editLp);
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
