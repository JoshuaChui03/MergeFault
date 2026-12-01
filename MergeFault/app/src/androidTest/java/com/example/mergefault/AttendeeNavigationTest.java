package com.example.mergefault;

import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.Espresso.pressBack;
import static androidx.test.espresso.action.ViewActions.click;
import static androidx.test.espresso.assertion.ViewAssertions.matches;
import static androidx.test.espresso.matcher.ViewMatchers.isDisplayed;
import static androidx.test.espresso.matcher.ViewMatchers.withId;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.fail;

import android.app.Activity;
import android.content.Intent;
import android.os.SystemClock;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry;
import androidx.test.runner.lifecycle.Stage;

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

            // startActivity() posts an Activity transition asynchronously. The
            // next Espresso lookup can otherwise run against My Events before
            // Event Details has actually become the foreground activity.
            waitForActivityToResume(AttendeeViewEventDetailsActivity.class);
            onView(withId(R.id.EventDetailsLocationText)).check(matches(isDisplayed()));
            if (useSystemBack) {
                pressBack();
            } else {
                onView(withId(R.id.cancelButton)).perform(click());
            }

            waitForActivityToResume(AttendeeSignedUpEventsActivity.class);
            onView(withId(R.id.myEventListView)).check(matches(isDisplayed()));
            scenario.onActivity(activity -> assertSame(originalList[0], activity));
        }
    }

    /** Wait for the expected Activity to resume before checking its UI. */
    private void waitForActivityToResume(Class<? extends Activity> expectedActivity) {
        long deadline = SystemClock.uptimeMillis() + 10_000L;
        while (SystemClock.uptimeMillis() < deadline) {
            final boolean[] activityResumed = {false};
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
                for (Activity activity : ActivityLifecycleMonitorRegistry
                        .getInstance().getActivitiesInStage(Stage.RESUMED)) {
                    if (expectedActivity.isInstance(activity)) {
                        activityResumed[0] = true;
                        break;
                    }
                }
            });
            if (activityResumed[0]) {
                return;
            }
            SystemClock.sleep(50);
        }
        fail(expectedActivity.getSimpleName() + " did not resume within 10 seconds");
    }

    private void verifyBackToHome(Class<? extends Activity> destination,
                                  boolean useSystemBack) {
        try (ActivityScenario<AttendeeHomeActivity> scenario =
                     ActivityScenario.launch(AttendeeHomeActivity.class)) {
            final AttendeeHomeActivity[] originalHome = new AttendeeHomeActivity[1];
            // Navigate directly because these tests focus on activity stack behavior;
            // attendee profile prerequisites are covered by AttendeeTest.
            scenario.onActivity(activity -> {
                originalHome[0] = activity;
                activity.startActivity(new Intent(activity, destination));
            });

            waitForActivityToResume(destination);
            onView(withId(R.id.myEventListView)).check(matches(isDisplayed()));
            if (useSystemBack) {
                pressBack();
            } else {
                onView(withId(R.id.cancelButton)).perform(click());
            }

            waitForActivityToResume(AttendeeHomeActivity.class);
            onView(withId(R.id.attendeeHome)).check(matches(isDisplayed()));
            scenario.onActivity(activity -> assertSame(originalHome[0], activity));
        }
    }
}
