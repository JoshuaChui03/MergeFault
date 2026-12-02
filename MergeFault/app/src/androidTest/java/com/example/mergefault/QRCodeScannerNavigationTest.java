package com.example.mergefault;

import static androidx.test.espresso.Espresso.onView;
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

/** The scanner's logo and Back button return to the existing attendee menu. */
@RunWith(AndroidJUnit4.class)
public class QRCodeScannerNavigationTest {

    @Test
    public void backButtonReturnsToExistingAttendeeHome() {
        verifyReturnToExistingHome(R.id.qrScanCancelButton);
    }

    @Test
    public void logoReturnsToExistingAttendeeHome() {
        verifyReturnToExistingHome(R.id.qrScanLogo);
    }

    private void verifyReturnToExistingHome(int navigationViewId) {
        try (ActivityScenario<AttendeeHomeActivity> scenario =
                     ActivityScenario.launch(AttendeeHomeActivity.class)) {
            final AttendeeHomeActivity[] originalHome = new AttendeeHomeActivity[1];
            scenario.onActivity(home -> {
                originalHome[0] = home;
                Intent intent = new Intent(home, QRCodeScannerActivity.class);
                intent.putExtra("parentActivity", "AttendeeHome");
                // Bypass attendee profile prerequisites to test navigation only.
                home.startActivity(intent);
            });

            waitForResumed(QRCodeScannerActivity.class);
            onView(withId(navigationViewId)).perform(click());

            waitForResumed(AttendeeHomeActivity.class);
            onView(withId(R.id.attendeeHome)).check(matches(isDisplayed()));
            scenario.onActivity(home -> assertSame(originalHome[0], home));
        }
    }

    /** Wait for an actual activity transition rather than a fixed delay. */
    private void waitForResumed(Class<? extends Activity> expected) {
        long deadline = SystemClock.uptimeMillis() + 10_000L;
        while (SystemClock.uptimeMillis() < deadline) {
            final boolean[] resumed = {false};
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
                for (Activity activity : ActivityLifecycleMonitorRegistry.getInstance()
                        .getActivitiesInStage(Stage.RESUMED)) {
                    if (expected.isInstance(activity)) {
                        resumed[0] = true;
                        break;
                    }
                }
            });
            if (resumed[0]) {
                return;
            }
            SystemClock.sleep(50);
        }
        fail(expected.getSimpleName() + " did not resume");
    }
}
