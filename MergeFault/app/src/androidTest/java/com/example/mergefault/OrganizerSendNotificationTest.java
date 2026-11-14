package com.example.mergefault;


import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.assertion.ViewAssertions.matches;
import static androidx.test.espresso.matcher.RootMatchers.withDecorView;
import static androidx.test.espresso.matcher.ViewMatchers.isDisplayed;
import static androidx.test.espresso.matcher.ViewMatchers.withId;
import static androidx.test.espresso.matcher.ViewMatchers.withText;


import static org.hamcrest.Matchers.not;

import android.content.Intent;
import android.os.SystemClock;
import android.util.Log;
import android.view.View;

import androidx.test.espresso.Espresso;
import androidx.test.espresso.action.ViewActions;
import androidx.test.espresso.intent.rule.IntentsTestRule;

import androidx.test.ext.junit.rules.ActivityScenarioRule;

import com.google.android.gms.tasks.Tasks;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.FirebaseFirestore;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;

import java.util.HashMap;
import java.util.Map;




public class OrganizerSendNotificationTest {

    @Rule
    public IntentsTestRule<OrganizerEventNotification> activityRule =
            new IntentsTestRule<>(OrganizerEventNotification.class, true, false);


    private FirebaseFirestore db;

    @Before
    public void setUp() throws Exception {
        addTestEvent();
    }

    @After
    public void tearDown() throws Exception {
        deleteTestEvent();
    }

    @Test
    public void testAddMessage() {
        // Simulate data from the previous activity
        String eventId = "1234567890";
        Intent intent = new Intent();
        intent.putExtra("EventId", eventId);
        activityRule.launchActivity(intent);

        onView(withId(R.id.eventEditText)).perform(ViewActions.click());
        onView(withId(R.id.eventEditText)).perform(ViewActions.typeText("Test message"));
    }

    @Test
    public void testSendButton() {
        String eventId = "1234567890";
        Intent intent = new Intent();
        intent.putExtra("EventId", eventId);
        activityRule.launchActivity(intent);

        onView(withId(R.id.eventEditText)).perform(ViewActions.click());
        onView(withId(R.id.eventEditText)).perform(ViewActions.typeText("Test message"));
        Espresso.closeSoftKeyboard();
        onView(withId(R.id.sendButton)).perform(ViewActions.click());
        waitForText(
                R.id.setText,
                "Notification sent successfully."
        );

    }

    @Test
    public void testSendEmpty() {
        String eventId = "1234567890";
        Intent intent = new Intent();
        intent.putExtra("EventId", eventId);
        activityRule.launchActivity(intent);
        onView(withId(R.id.sendButton)).perform(ViewActions.click());
        onView(withId(R.id.setText))
                .check(matches(withText("Please enter all required fields.")));
    }

    // Method to add a test event to Firestore
    private void addTestEvent() throws Exception {
        FirebaseAuth auth = FirebaseAuth.getInstance();
        FirebaseUser user = auth.getCurrentUser();

        if (user == null) {
            Tasks.await(auth.signInAnonymously());
            user = auth.getCurrentUser();
        }

        if (user == null) {
            throw new IllegalStateException(
                    "Failed to establish test Firebase Auth user"
            );
        }

        db = FirebaseFirestore.getInstance();
        Map<String, Object> event = new HashMap<>();
        event.put("EventName", "Test Name");
        event.put("DateTime", "Some Time");
        event.put("Description", "Test Description");
        event.put("EventID", "1234567890");
        event.put("EventPoster", "http://image.com/image");
        event.put("GeoLocOn", true);
        event.put("Location", "Test Location");
        event.put("OrganizerID", "ID");
        event.put("OwnerUid", user.getUid());
        event.put("Status", "published");
        event.put("AttendeeLimit", 20);

        Tasks.await(
                db.collection("events")
                        .document("1234567890")
                        .set(event)
        );
    }

    // Method to delete the test event from Firestore
    private void deleteTestEvent() throws Exception {
        Tasks.await(
                db.collection("events")
                        .document("1234567890")
                        .delete()
        );
    }

    private void waitForText(int viewId, String expectedText) {
        long deadline = SystemClock.uptimeMillis() + 10000;
        AssertionError lastError = null;

        while (SystemClock.uptimeMillis() < deadline) {
            try {
                onView(withId(viewId))
                        .check(matches(withText(expectedText)));
                return;
            } catch (AssertionError error) {
                lastError = error;
                SystemClock.sleep(100);
            }
        }

        if (lastError != null) {
            throw lastError;
        }

        throw new AssertionError(
                "Timed out waiting for text: " + expectedText
        );
    }
}
