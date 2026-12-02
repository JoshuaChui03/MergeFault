package com.example.mergefault;

import android.app.AlertDialog;
import android.app.Dialog;
import android.content.Context;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.DialogFragment;

/** Selects a finite attendee limit or unlimited capacity while editing. */
public class EditLimitFragment extends DialogFragment {
    interface EditLimitDialogListener {
        void editLimit(@Nullable Integer limit);
    }

    private EditLimitDialogListener listener;

    @Override
    public void onAttach(@NonNull Context context) {
        super.onAttach(context);
        if (!(context instanceof EditLimitDialogListener)) {
            throw new IllegalStateException(
                    context + " must implement EditLimitDialogListener");
        }
        listener = (EditLimitDialogListener) context;
    }

    @NonNull
    @Override
    public Dialog onCreateDialog(@Nullable Bundle savedInstanceState) {
        View view = LayoutInflater.from(requireContext())
                .inflate(R.layout.fragment_add_number, null);
        Bundle args = getArguments();
        Integer currentLimit = args != null && args.containsKey("attendeeLimit")
                ? args.getInt("attendeeLimit") : null;
        AttendeeLimitPicker.configure(view, currentLimit);

        return new AlertDialog.Builder(requireContext())
                .setTitle(R.string.edit_limit)
                .setView(view)
                .setNegativeButton(R.string.action_cancel, (dialog, which) -> { })
                .setPositiveButton(R.string.action_finish, (dialog, which) ->
                        listener.editLimit(AttendeeLimitPicker.selectedLimit(view)))
                .create();
    }
}
