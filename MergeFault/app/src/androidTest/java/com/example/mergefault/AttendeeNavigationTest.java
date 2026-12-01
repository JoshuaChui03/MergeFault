package com.example.mergefault;

import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.Espresso.pressBack;
import static androidx.test.espresso.action.ViewActions.click;
import static androidx.test.espresso.assertion.ViewAssertions.matches;
import static androidx.test.espresso.matcher.ViewMatchers.isDisplayed;
import static androidx.test.espresso.matcher.ViewMatchers.withId;
import static org.junit.Assert.assertSame;

import android.content.Intent;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

/** Verifies that attendee Back uses the existing Home activity. */
@RunWith(AndroidJUnit4.class)
public class AttendeeNavigationTest {
    @Test
    public void browseBackReturnsToExistingHome() {
        verifyBackToHome(AttendeeBrowsePostedEventsActivity.class, false);
    }

    @Test
    public void browseSystemBackReturnsToExistingHome() {
        verifyBackToHome(AttendeeBrowsePostedEventsActivity.class, true);
    }

    @Test
    public void myEventsBackReturnsToExistingHome() {
        verifyBackToHome(AttendeeSignedUpEventsActivity.class, false);
    }

    @Test
    public void myEventsSystemBackReturnsToExistingHome() {
        verifyBackToHome(AttendeeSignedUpEventsActivity.class, true);
    }

    @Test
    public void eventDetailsBackReturnsToExistingMyEvents() {
        verifyDetailsBack(false);
    }

    @Test
    public void eventDetailsSystemBackReturnsToExistingMyEvents() {
        verifyDetailsBack(true);
    }

    private void verifyDetailsBack(boolean useSystemBack) {
        try (ActivityScenario<AttendeeSignedUpEventsActivity> scenario =
                     ActivityScenario.launch(AttendeeSignedUpEventsActivity.class)) {
            final AttendeeSignedUpEventsActivity[] originalList =
                    new AttendeeSignedUpEventsActivity[1];
            scenario.onActivity(activity -> {
                originalList[0] = activity;
                Intent intent = new Intent(activity, AttendeeViewEventDetailsActivity.class);
                // The details screen stays navigable even if this fixture ID is absent.
                intent.putExtra("eventId", "navigation-test-event");
                activity.startActivity(intent);
            });

            onView(withId(R.id.EventDetailsLocationText)).check(matches(isDisplayed()));
            if (useSystemBack) {
                pressBack();
            } else {
                onView(withId(R.id.cancelButton)).perform(click());
            }

            onView(withId(R.id.myEventListView)).check(matches(isDisplayed()));
            scenario.onActivity(activity -> assertSame(originalList[0], activity));
        }
    }

    private void verifyBackToHome(Class<?> destination, boolean useSystemBack) {
        try (ActivityScenario<AttendeeHomeActivity> scenario =
                     ActivityScenario.launch(AttendeeHomeActivity.class)) {
            final AttendeeHomeActivity[] originalHome = new AttendeeHomeActivity[1];
            // Navigate directly because these tests focus on activity stack behavior;
            // attendee profile prerequisites are covered by AttendeeTest.
            scenario.onActivity(activity -> {
                originalHome[0] = activity;
                activity.startActivity(new Intent(activity, destination));
            });

            onView(withId(R.id.myEventListView)).check(matches(isDisplayed()));
            if (useSystemBack) {
                pressBack();
            } else {
                onView(withId(R.id.cancelButton)).perform(click());
            }

            onView(withId(R.id.attendeeHome)).check(matches(isDisplayed()));
            scenario.onActivity(activity -> assertSame(originalHome[0], activity));
        }
    }
}
