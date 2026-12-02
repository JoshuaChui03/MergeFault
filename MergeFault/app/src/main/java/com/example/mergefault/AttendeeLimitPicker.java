package com.example.mergefault;

import android.view.View;
import android.widget.CheckBox;
import android.widget.NumberPicker;

import androidx.annotation.Nullable;

/** Shared attendee-capacity selector for event creation and editing dialogs. */
final class AttendeeLimitPicker {
    private static final int MIN_LIMIT = 1;
    private static final int DEFAULT_MAX_LIMIT = 1000;

    private AttendeeLimitPicker() { }

    static void configure(View dialogView, @Nullable Integer existingLimit) {
        NumberPicker picker = dialogView.findViewById(R.id.attendeeLimitNumberPicker);
        CheckBox unlimited = dialogView.findViewById(R.id.attendeeLimitUnlimitedCheckBox);

        picker.setMinValue(MIN_LIMIT);
        // Preserve legacy event values above the picker's usual demo range.
        picker.setMaxValue(Math.max(DEFAULT_MAX_LIMIT,
                existingLimit == null ? MIN_LIMIT : existingLimit));
        picker.setWrapSelectorWheel(false);
        picker.setValue(existingLimit == null ? MIN_LIMIT : existingLimit);

        unlimited.setChecked(existingLimit == null);
        picker.setEnabled(!unlimited.isChecked());
        unlimited.setOnCheckedChangeListener((button, checked) ->
                picker.setEnabled(!checked));
    }

    @Nullable
    static Integer selectedLimit(View dialogView) {
        CheckBox unlimited = dialogView.findViewById(R.id.attendeeLimitUnlimitedCheckBox);
        NumberPicker picker = dialogView.findViewById(R.id.attendeeLimitNumberPicker);
        return unlimited.isChecked() ? null : picker.getValue();
    }
}
