package com.example.mergefault;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import org.junit.Test;
import org.junit.runner.RunWith;

import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.Espresso.pressBack;
import static androidx.test.espresso.action.ViewActions.click;
import static androidx.test.espresso.assertion.ViewAssertions.matches;
import static androidx.test.espresso.matcher.ViewMatchers.isDisplayed;
import static androidx.test.espresso.matcher.ViewMatchers.withId;
import static org.junit.Assert.assertSame;

/** Covers returning from an unsubmitted event form to the original Home. */
@RunWith(AndroidJUnit4.class)
public class OrganizerCreationNavigationTest {
    @Test
    public void createEventCancelReturnsToExistingHome() {
        verifyFormExit(ExitAction.CANCEL);
    }

    @Test
    public void createEventSystemBackReturnsToExistingHome() {
        verifyFormExit(ExitAction.SYSTEM_BACK);
    }

    @Test
    public void createEventLogoReturnsToExistingHome() {
        verifyFormExit(ExitAction.LOGO);
    }

    private enum ExitAction { CANCEL, SYSTEM_BACK, LOGO }

    private void verifyFormExit(ExitAction action) {
        try (ActivityScenario<OrganizerHomeActivity> scenario =
                     ActivityScenario.launch(OrganizerHomeActivity.class)) {
            final OrganizerHomeActivity[] original = new OrganizerHomeActivity[1];
            scenario.onActivity(activity -> original[0] = activity);

            onView(withId(R.id.createNewEventButton)).perform(click());
            onView(withId(R.id.eventNameEditText)).check(matches(isDisplayed()));

            switch (action) {
                case SYSTEM_BACK:
                    pressBack();
                    break;
                case LOGO:
                    onView(withId(R.id.logoImageView)).perform(click());
                    break;
                default:
                    onView(withId(R.id.cancelButton)).perform(click());
                    break;
            }

            onView(withId(R.id.organizerHome)).check(matches(isDisplayed()));
            scenario.onActivity(activity -> assertSame(original[0], activity));
        }
    }
}
