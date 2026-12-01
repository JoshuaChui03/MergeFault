package com.example.mergefault;

import android.content.Intent;
import android.widget.Adapter;
import android.widget.AdapterView;

import androidx.test.core.app.ActivityScenario;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.espresso.intent.Intents;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.google.android.gms.tasks.Tasks;
import com.google.firebase.firestore.CollectionReference;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.FirebaseFirestore;
import com.example.mergefault.data.AuthRepository;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static androidx.test.espresso.Espresso.onData;
import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.action.ViewActions.click;
import static androidx.test.espresso.intent.Intents.intended;
import static androidx.test.espresso.intent.matcher.IntentMatchers.hasComponent;
import static androidx.test.espresso.assertion.ViewAssertions.matches;
import static androidx.test.espresso.matcher.ViewMatchers.isDisplayed;
import static androidx.test.espresso.matcher.ViewMatchers.withId;
import static androidx.test.espresso.matcher.ViewMatchers.withText;
import static org.hamcrest.Matchers.is;

@RunWith(AndroidJUnit4.class)
public class NotificationListTest {

    private static final String TEST_NOTIFICATION_1_ID =
            "notification-list-test-1";

    private static final String TEST_NOTIFICATION_2_ID =
            "notification-list-test-2";

    private static final String TEST_NOTIFICATION_1 =
            "Notification 1: This is the first notification.";

    private static final String TEST_NOTIFICATION_2 =
            "Notification 2: This is the second notification.";

    private String ownerUid;
    private FirebaseFirestore db;
    private ActivityScenario<AttendeeNotifications> scenario;

    @Before
    public void setup() throws Exception {
        db = FirebaseFirestore.getInstance();

        /*
         * The activity uses Firebase Authentication to locate its history.
         * Resolve the same UID before preparing the test notifications.
         */
        ownerUid = Tasks.await(
                new AuthRepository().getOrCreateUserId(),
                10,
                TimeUnit.SECONDS
        );

        CollectionReference notificationsRef =
                db.collection("notifications")
                        .document(ownerUid)
                        .collection("allnotifications");

        /*
         * Clean up these specific test documents first in case a
         * previous test run crashed before @After could execute.
         */
        deleteQuietly(
                notificationsRef.document(TEST_NOTIFICATION_1_ID)
        );

        deleteQuietly(
                notificationsRef.document(TEST_NOTIFICATION_2_ID)
        );

        Map<String, Object> notification1 = new HashMap<>();
        notification1.put("OwnerUid", ownerUid);
        notification1.put("isRead", false);
        notification1.put("title", "Notification 1");
        notification1.put(
                "message",
                "This is the first notification."
        );

        Map<String, Object> notification2 = new HashMap<>();
        notification2.put("OwnerUid", ownerUid);
        notification2.put("isRead", false);
        notification2.put("title", "Notification 2");
        notification2.put(
                "message",
                "This is the second notification."
        );

        /*
         * Wait until Firestore confirms the documents have been
         * written before launching AttendeeNotifications.
         */
        Tasks.await(
                notificationsRef
                        .document(TEST_NOTIFICATION_1_ID)
                        .set(notification1),
                5,
                TimeUnit.SECONDS
        );

        Tasks.await(
                notificationsRef
                        .document(TEST_NOTIFICATION_2_ID)
                        .set(notification2),
                5,
                TimeUnit.SECONDS
        );

        /*
         * The activity is deliberately launched AFTER the test
         * notifications exist.
         */
        Intent intent = new Intent(
                ApplicationProvider.getApplicationContext(),
                AttendeeNotifications.class
        );
        intent.putExtra(AttendeeNotifications.EXTRA_HOME_ROLE,
                AttendeeNotifications.ROLE_ATTENDEE);
        scenario = ActivityScenario.launch(intent);
    }

    @After
    public void cleanup() {
        if (scenario != null) {
            scenario.close();
        }

        if (ownerUid == null) {
            return;
        }

        CollectionReference notificationsRef =
                FirebaseFirestore.getInstance()
                        .collection("notifications")
                        .document(ownerUid)
                        .collection("allnotifications");

        /*
         * Only delete documents created by this test.
         */
        deleteQuietly(
                notificationsRef.document(TEST_NOTIFICATION_1_ID)
        );

        deleteQuietly(
                notificationsRef.document(TEST_NOTIFICATION_2_ID)
        );
    }

    @Test
    public void testNotificationsDisplayed() {
        onView(withId(R.id.myEventListView))
                .check(matches(isDisplayed()));

        /*
         * AttendeeNotifications loads Firestore asynchronously.
         * Wait for each expected String to reach the adapter.
         */
        waitForAdapterItem(
                R.id.myEventListView,
                TEST_NOTIFICATION_1
        );

        waitForAdapterItem(
                R.id.myEventListView,
                TEST_NOTIFICATION_2
        );

        /*
         * The notifications live inside a ListView, so use onData()
         * rather than onView(withText(...)).
         */
        onData(is(TEST_NOTIFICATION_1))
                .inAdapterView(withId(R.id.myEventListView))
                .check(matches(isDisplayed()));

        onData(is(TEST_NOTIFICATION_2))
                .inAdapterView(withId(R.id.myEventListView))
                .check(matches(isDisplayed()));

        // Opening the inbox marks the records that were displayed as read.
        waitForNotificationRead(TEST_NOTIFICATION_1_ID);
        waitForNotificationRead(TEST_NOTIFICATION_2_ID);
    }

    @Test
    public void notificationLogoOpensAttendeeHome() {
        onView(withId(R.id.cancelButton)).check(matches(withText("Back")));

        Intents.init();
        try {
            onView(withId(R.id.imageView)).perform(click());
            intended(hasComponent(AttendeeHomeActivity.class.getName()));
        } finally {
            Intents.release();
        }
    }

    @Test
    public void notificationLogoOpensOrganizerHome() {
        scenario.close();
        Intent intent = new Intent(
                ApplicationProvider.getApplicationContext(),
                AttendeeNotifications.class
        );
        intent.putExtra(AttendeeNotifications.EXTRA_HOME_ROLE,
                AttendeeNotifications.ROLE_ORGANIZER);
        scenario = ActivityScenario.launch(intent);

        Intents.init();
        try {
            onView(withId(R.id.imageView)).perform(click());
            intended(hasComponent(OrganizerHomeActivity.class.getName()));
        } finally {
            Intents.release();
        }
    }

    private void waitForNotificationRead(String notificationId) {
        DocumentReference ref = db.collection("notifications")
                .document(ownerUid)
                .collection("allnotifications")
                .document(notificationId);
        long deadline = System.currentTimeMillis()
                + TimeUnit.SECONDS.toMillis(10);
        while (System.currentTimeMillis() < deadline) {
            try {
                if (Boolean.TRUE.equals(Tasks.await(ref.get(), 3, TimeUnit.SECONDS)
                        .getBoolean("isRead"))) {
                    return;
                }
                Thread.sleep(100);
            } catch (Exception error) {
                throw new AssertionError("Failed waiting for notification read", error);
            }
        }
        throw new AssertionError("Notification not marked read: " + notificationId);
    }

    private void waitForAdapterItem(
            int adapterViewId,
            String expectedItem
    ) {
        long deadline =
                System.currentTimeMillis()
                        + TimeUnit.SECONDS.toMillis(10);

        while (System.currentTimeMillis() < deadline) {
            final boolean[] found = {false};

            onView(withId(adapterViewId)).check(
                    (view, noViewFoundException) -> {
                        if (noViewFoundException != null) {
                            throw noViewFoundException;
                        }

                        Adapter adapter =
                                ((AdapterView<?>) view).getAdapter();

                        if (adapter == null) {
                            return;
                        }

                        for (int i = 0;
                             i < adapter.getCount();
                             i++) {

                            if (expectedItem.equals(
                                    adapter.getItem(i)
                            )) {
                                found[0] = true;
                                return;
                            }
                        }
                    }
            );

            if (found[0]) {
                return;
            }

            try {
                Thread.sleep(100);
            } catch (InterruptedException error) {
                Thread.currentThread().interrupt();

                throw new AssertionError(
                        "Test interrupted",
                        error
                );
            }
        }

        throw new AssertionError(
                "Timed out waiting for notification: "
                        + expectedItem
        );
    }

    private void deleteQuietly(
            DocumentReference document
    ) {
        try {
            Tasks.await(
                    document.delete(),
                    5,
                    TimeUnit.SECONDS
            );
        } catch (Exception ignored) {
            /*
             * Cleanup should not hide the actual test result.
             */
        }
    }
}