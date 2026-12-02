package com.example.mergefault;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.action.ViewActions.click;
import static androidx.test.espresso.assertion.ViewAssertions.matches;
import static androidx.test.espresso.matcher.ViewMatchers.isChecked;
import static androidx.test.espresso.matcher.ViewMatchers.isDisplayed;
import static androidx.test.espresso.matcher.ViewMatchers.withId;
import static androidx.test.espresso.matcher.ViewMatchers.withText;

/** Exercises the attendee limit picker on the event creation screen. */
@RunWith(AndroidJUnit4.class)
public class AttendeeLimitPickerTest {
    @Test
    public void pickerCanSetOneAttendee() {
        try (ActivityScenario<OrganizerAddEventActivity> scenario =
                     ActivityScenario.launch(OrganizerAddEventActivity.class)) {
            onView(withId(R.id.attendeeLimitSetButton)).perform(click());
            onView(withId(R.id.attendeeLimitNumberPicker))
                    .check(matches(isDisplayed()));
            onView(withId(R.id.attendeeLimitUnlimitedCheckBox))
                    .check(matches(isChecked())).perform(click());
            onView(withText(R.string.action_add)).perform(click());
            onView(withId(R.id.attendeeLimitText))
                    .check(matches(withText("Limit: 1")));
        }
    }

    @Test
    public void pickerCanKeepUnlimitedCapacity() {
        try (ActivityScenario<OrganizerAddEventActivity> scenario =
                     ActivityScenario.launch(OrganizerAddEventActivity.class)) {
            onView(withId(R.id.attendeeLimitSetButton)).perform(click());
            onView(withId(R.id.attendeeLimitUnlimitedCheckBox))
                    .check(matches(isChecked()));
            onView(withText(R.string.action_add)).perform(click());
            onView(withId(R.id.attendeeLimitText))
                    .check(matches(withText(R.string.ui_attendee_limit_none)));
        }
    }
}
