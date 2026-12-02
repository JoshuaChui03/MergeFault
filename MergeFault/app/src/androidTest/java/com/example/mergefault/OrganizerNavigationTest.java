package com.example.mergefault;

import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.Espresso.pressBack;
import static androidx.test.espresso.action.ViewActions.click;
import static androidx.test.espresso.assertion.ViewAssertions.matches;
import static androidx.test.espresso.matcher.ViewMatchers.isDisplayed;
import static androidx.test.espresso.matcher.ViewMatchers.withId;
import static androidx.test.espresso.matcher.ViewMatchers.withText;
import static org.junit.Assert.assertSame;

import android.content.Intent;

import androidx.test.core.app.ActivityScenario;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

/** Checks that organizer Back navigation reuses the original home screen. */
@RunWith(AndroidJUnit4.class)
public class OrganizerNavigationTest {
    @Test
    public void myEventsBackReturnsToExistingOrganizerHome() {
        try (ActivityScenario<OrganizerHomeActivity> scenario =
                     ActivityScenario.launch(OrganizerHomeActivity.class)) {
            final OrganizerHomeActivity[] originalHome = new OrganizerHomeActivity[1];
            scenario.onActivity(activity -> originalHome[0] = activity);

            onView(withId(R.id.viewMyEventsButton)).perform(click());
            onView(withId(R.id.myEventListView)).check(matches(isDisplayed()));

            onView(withId(R.id.cancelButton)).perform(click());
            onView(withId(R.id.organizerHome)).check(matches(isDisplayed()));

            // A recreated home would be a different Activity instance.
            scenario.onActivity(activity -> assertSame(originalHome[0], activity));
        }
    }

    @Test
    public void myEventsSystemBackReturnsToExistingOrganizerHome() {
        try (ActivityScenario<OrganizerHomeActivity> scenario =
                     ActivityScenario.launch(OrganizerHomeActivity.class)) {
            final OrganizerHomeActivity[] originalHome = new OrganizerHomeActivity[1];
            scenario.onActivity(activity -> originalHome[0] = activity);

            onView(withId(R.id.viewMyEventsButton)).perform(click());
            onView(withId(R.id.myEventListView)).check(matches(isDisplayed()));

            pressBack();
            onView(withId(R.id.organizerHome)).check(matches(isDisplayed()));
            scenario.onActivity(activity -> assertSame(originalHome[0], activity));
        }
    }
    @Test
    public void editCancelReturnsToExistingEventOptions() {
        verifyEventOptionsRestored(R.id.eventDetailsButton,
                R.id.eventNameEditText, false);
    }

    @Test
    public void editSystemBackReturnsToExistingEventOptions() {
        verifyEventOptionsRestored(R.id.eventDetailsButton,
                R.id.eventNameEditText, true);
    }

    @Test
    public void notificationCancelReturnsToExistingEventOptions() {
        verifyEventOptionsRestored(R.id.sendNotifButton,
                R.id.eventEditText, false);
    }

    @Test
    public void notificationSystemBackReturnsToExistingEventOptions() {
        verifyEventOptionsRestored(R.id.sendNotifButton,
                R.id.eventEditText, true);
    }

    @Test
    public void shareQrCancelReturnsToExistingEventOptions() {
        verifyEventOptionsRestored(R.id.shareQR,
                R.id.checkInQRImageView, false);
    }

    @Test
    public void shareQrSystemBackReturnsToExistingEventOptions() {
        verifyEventOptionsRestored(R.id.shareQR,
                R.id.checkInQRImageView, true);
    }

    @Test
    public void shareQrAfterReuseStillReturnsToOrganizerHome() {
        Intent intent = new Intent(
                ApplicationProvider.getApplicationContext(),
                OrganizerShareQR.class);
        intent.putExtra("EventId", "navigation-test-event");
        intent.putExtra("ParentActivity", "OrganizerReuseQR");

        try (ActivityScenario<OrganizerShareQR> ignored =
                     ActivityScenario.launch(intent)) {
            onView(withId(R.id.cancelButton))
                    .check(matches(withText("Done")))
                    .perform(click());
            onView(withId(R.id.organizerHome))
                    .check(matches(isDisplayed()));
        }
    }

    @Test
    public void shareQrAfterReuseSystemBackReturnsToOrganizerHome() {
        Intent intent = new Intent(
                ApplicationProvider.getApplicationContext(),
                OrganizerShareQR.class);
        intent.putExtra("EventId", "navigation-test-event");
        intent.putExtra("ParentActivity", "OrganizerReuseQR");

        try (ActivityScenario<OrganizerShareQR> ignored =
                     ActivityScenario.launch(intent)) {
            pressBack();
            onView(withId(R.id.organizerHome))
                    .check(matches(isDisplayed()));
        }
    }

    private void verifyEventOptionsRestored(int openButton,
                                            int childView,
                                            boolean useSystemBack) {
        Intent intent = new Intent(
                ApplicationProvider.getApplicationContext(),
                OrganizerEventOptions.class);
        // Navigation itself doesn't need an existing event document.
        intent.putExtra("EventId", "navigation-test-event");

        try (ActivityScenario<OrganizerEventOptions> scenario =
                     ActivityScenario.launch(intent)) {
            final OrganizerEventOptions[] originalOptions =
                    new OrganizerEventOptions[1];
            scenario.onActivity(activity -> originalOptions[0] = activity);

            onView(withId(openButton)).perform(click());
            onView(withId(childView)).check(matches(isDisplayed()));
            if (openButton == R.id.shareQR) {
                onView(withId(R.id.cancelButton))
                        .check(matches(withText("Back")));
            }

            if (useSystemBack) {
                pressBack();
            } else {
                onView(withId(R.id.cancelButton)).perform(click());
            }

            onView(withId(R.id.attendeeListButton))
                    .check(matches(isDisplayed()));
            scenario.onActivity(activity ->
                    assertSame(originalOptions[0], activity));
        }
    }
}
