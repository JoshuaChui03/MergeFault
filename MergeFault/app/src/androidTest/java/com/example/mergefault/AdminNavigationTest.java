package com.example.mergefault;

import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.Espresso.pressBack;
import static androidx.test.espresso.action.ViewActions.click;
import static androidx.test.espresso.assertion.ViewAssertions.matches;
import static androidx.test.espresso.matcher.ViewMatchers.isDisplayed;
import static androidx.test.espresso.matcher.ViewMatchers.withId;
import static org.junit.Assert.assertSame;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

/** Verifies admin management screens return to the original admin menu. */
@RunWith(AndroidJUnit4.class)
public class AdminNavigationTest {
    @Test
    public void eventsBackReusesAdminHome() {
        verifyReturn(R.id.manageEventsButton, R.id.myEventListView, ReturnAction.BUTTON);
    }

    @Test
    public void eventsSystemBackReusesAdminHome() {
        verifyReturn(R.id.manageEventsButton, R.id.myEventListView, ReturnAction.SYSTEM);
    }

    @Test
    public void eventsLogoReusesAdminHome() {
        verifyReturn(R.id.manageEventsButton, R.id.myEventListView, ReturnAction.LOGO);
    }

    @Test
    public void profilesBackReusesAdminHome() {
        verifyReturn(R.id.manageProfilesButton, R.id.profileLinearLayout, ReturnAction.BUTTON);
    }

    @Test
    public void profilesSystemBackReusesAdminHome() {
        verifyReturn(R.id.manageProfilesButton, R.id.profileLinearLayout, ReturnAction.SYSTEM);
    }

    @Test
    public void profilesLogoReusesAdminHome() {
        verifyReturn(R.id.manageProfilesButton, R.id.profileLinearLayout, ReturnAction.LOGO);
    }

    @Test
    public void imagesBackReusesAdminHome() {
        verifyReturn(R.id.manageImages, R.id.imageListView, ReturnAction.BUTTON);
    }

    @Test
    public void imagesSystemBackReusesAdminHome() {
        verifyReturn(R.id.manageImages, R.id.imageListView, ReturnAction.SYSTEM);
    }

    @Test
    public void imagesLogoReusesAdminHome() {
        verifyReturn(R.id.manageImages, R.id.imageListView, ReturnAction.LOGO);
    }

    private enum ReturnAction { BUTTON, SYSTEM, LOGO }

    private void verifyReturn(int openButton, int childList, ReturnAction action) {
        try (ActivityScenario<AdminHomeActivity> scenario =
                     ActivityScenario.launch(AdminHomeActivity.class)) {
            final AdminHomeActivity[] originalHome = new AdminHomeActivity[1];
            scenario.onActivity(activity -> originalHome[0] = activity);

            onView(withId(openButton)).perform(click());
            onView(withId(childList)).check(matches(isDisplayed()));

            switch (action) {
                case BUTTON:
                    onView(withId(R.id.cancelButton)).perform(click());
                    break;
                case SYSTEM:
                    pressBack();
                    break;
                case LOGO:
                    onView(withId(R.id.imageView)).perform(click());
                    break;
            }

            onView(withId(R.id.adminHome)).check(matches(isDisplayed()));
            scenario.onActivity(activity -> assertSame(originalHome[0], activity));
        }
    }
}
