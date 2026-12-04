package com.example.iphonecontacts.ui.lists;

import android.app.AlertDialog;
import android.os.Bundle;
import android.text.InputType;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.example.iphonecontacts.R;
import com.example.iphonecontacts.data.model.ContactAccountGroup;
import com.example.iphonecontacts.databinding.FragmentListsBinding;
import com.example.iphonecontacts.ui.main.MainActivity;
import com.example.iphonecontacts.ui.main.MainViewModel;
import com.example.iphonecontacts.util.IosAnimHelper;

/**
 * Lists Hub screen (Image 1) showing All Contacts and collapsible account groups.
 */
public class ListsFragment extends Fragment {

    private FragmentListsBinding binding;
    private MainViewModel viewModel;
    private ListsAdapter adapter;
    private boolean isEditMode = false;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentListsBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        viewModel = new ViewModelProvider(requireActivity()).get(MainViewModel.class);

        IosAnimHelper.applySpringTouch(binding.btnEditLists);
        IosAnimHelper.applySpringTouch(binding.btnAddList);

        adapter = new ListsAdapter(new ListsAdapter.OnListClickListener() {
            @Override
            public void onAccountClicked(ContactAccountGroup group) {
                if (getActivity() instanceof MainActivity) {
                    ((MainActivity) getActivity()).openContactsDirectory(group);
                }
            }

            @Override
            public void onRemoveCustomList(ContactAccountGroup group) {
                viewModel.removeCustomList(group.rowTitle);
            }
        });

        binding.rvLists.setLayoutManager(new LinearLayoutManager(requireContext()));
        binding.rvLists.setAdapter(adapter);

        binding.btnEditLists.setOnClickListener(v -> {
            isEditMode = !isEditMode;
            binding.btnEditLists.setText(isEditMode ? R.string.done : R.string.edit);
            adapter.setEditMode(isEditMode);
        });

        binding.btnAddList.setOnClickListener(v -> showAddListDialog());

        IosAnimHelper.applySpringTouch(binding.inlineSearchLists);
        binding.inlineSearchLists.setOnClickListener(v -> {
            if (getActivity() instanceof MainActivity) {
                ((MainActivity) getActivity()).openSearch();
            }
        });

        viewModel.getCallLayoutMode().observe(getViewLifecycleOwner(), mode -> {
            boolean isClassic = mode == MainViewModel.CallLayoutMode.CLASSIC;
            binding.inlineSearchLists.setVisibility(isClassic ? View.VISIBLE : View.GONE);
        });

        viewModel.getAccountGroups().observe(getViewLifecycleOwner(), groups -> adapter.submitList(groups));
    }

    private void showAddListDialog() {
        EditText input = new EditText(requireContext());
        input.setHint("List Name");
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        FrameLayout container = new FrameLayout(requireContext());
        int pad = (int) (20 * getResources().getDisplayMetrics().density);
        container.setPadding(pad, pad / 2, pad, 0);
        container.addView(input);

        new AlertDialog.Builder(requireContext())
                .setTitle("New Contact List")
                .setView(container)
                .setPositiveButton("Add", (dialog, which) -> {
                    String title = input.getText().toString().trim();
                    if (!TextUtils.isEmpty(title)) {
                        viewModel.addCustomList(title);
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
