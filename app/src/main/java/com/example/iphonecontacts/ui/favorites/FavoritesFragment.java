package com.example.iphonecontacts.ui.favorites;

import android.os.Bundle;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.iphonecontacts.R;
import com.example.iphonecontacts.data.model.Contact;
import com.example.iphonecontacts.databinding.FragmentFavoritesBinding;
import com.example.iphonecontacts.ui.main.MainActivity;
import com.example.iphonecontacts.ui.main.MainViewModel;
import com.example.iphonecontacts.util.ContactActionHelper;
import com.example.iphonecontacts.util.IosAnimHelper;
import com.example.iphonecontacts.util.LiquidGlassHelper;
import com.example.iphonecontacts.util.PhoneFormatUtils;

/**
 * Classic mode Favourites screen matching iOS Classic Favourites & Edit Mode UI.
 */
public class FavoritesFragment extends Fragment {

    private FragmentFavoritesBinding binding;
    private MainViewModel viewModel;
    private FavoritesListAdapter adapter;
    private ItemTouchHelper itemTouchHelper;
    private boolean isEditMode = false;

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

        IosAnimHelper.applySpringTouch(binding.btnEditFavorites);
        IosAnimHelper.applySpringTouch(binding.btnDoneFavorites);
        IosAnimHelper.applySpringTouch(binding.btnAddFavorite);

        adapter = new FavoritesListAdapter(new FavoritesListAdapter.OnFavoriteRowListener() {
            @Override
            public void onFavoriteCall(Contact contact) {
                ContactActionHelper.callContact(
                        requireContext(),
                        contact,
                        null,
                        false,
                        () -> viewModel.refreshAllData());
            }

            @Override
            public void onFavoriteInfo(Contact contact) {
                if (getActivity() instanceof MainActivity) {
                    ((MainActivity) getActivity()).launchContactDetail(
                            contact.id, contact.getPrimaryPhone());
                }
            }

            @Override
            public void onFavoriteRemove(Contact contact) {
                viewModel.removeFavorite(contact);
            }

            @Override
            public void onStartDrag(RecyclerView.ViewHolder viewHolder) {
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
                adapter.moveItem(viewHolder.getBindingAdapterPosition(),
                        target.getBindingAdapterPosition());
                return true;
            }

            @Override
            public void onSwiped(@NonNull RecyclerView.ViewHolder viewHolder, int direction) {
            }
        });
        itemTouchHelper.attachToRecyclerView(binding.rvFavorites);

        binding.btnEditFavorites.setOnClickListener(v -> setEditMode(true));
        binding.btnDoneFavorites.setOnClickListener(v -> setEditMode(false));
        binding.btnAddFavorite.setOnClickListener(v -> {
            if (getActivity() instanceof MainActivity) {
                ((MainActivity) getActivity()).openFavoriteContactPicker();
            }
        });

        viewModel.getAllFavorites().observe(getViewLifecycleOwner(), favs -> {
            adapter.submitList(favs);
            boolean isEmpty = favs == null || favs.isEmpty();
            binding.tvFavoritesEmpty.setVisibility(isEmpty ? View.VISIBLE : View.GONE);
        });
    }

    private void setEditMode(boolean editing) {
        isEditMode = editing;
        binding.btnEditFavorites.setVisibility(editing ? View.GONE : View.VISIBLE);
        binding.btnDoneFavorites.setVisibility(editing ? View.VISIBLE : View.GONE);
        binding.btnAddFavorite.setVisibility(editing ? View.GONE : View.VISIBLE);
        adapter.setEditMode(editing);
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
