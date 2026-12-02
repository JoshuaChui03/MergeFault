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

/** Selects a finite attendee limit or unlimited capacity for a new event. */
public class AddLimitFragment extends DialogFragment {
    interface AddLimitDialogListener {
        void addLimit(@Nullable Integer limit);
    }

    private AddLimitDialogListener listener;

    @Override
    public void onAttach(@NonNull Context context) {
        super.onAttach(context);
        if (!(context instanceof AddLimitDialogListener)) {
            throw new IllegalStateException(
                    context + " must implement AddLimitDialogListener");
        }
        listener = (AddLimitDialogListener) context;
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
                .setTitle(R.string.ui_add_a_limit)
                .setView(view)
                .setNegativeButton(R.string.action_cancel, (dialog, which) -> { })
                .setPositiveButton(R.string.action_add, (dialog, which) ->
                        listener.addLimit(AttendeeLimitPicker.selectedLimit(view)))
                .create();
    }
}
