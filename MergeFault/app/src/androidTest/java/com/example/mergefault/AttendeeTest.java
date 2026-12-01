package com.example.mergefault;

import android.widget.Adapter;
import android.widget.AdapterView;

import androidx.test.espresso.action.ViewActions;
import androidx.test.espresso.matcher.ViewMatchers;
import androidx.test.ext.junit.rules.ActivityScenarioRule;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.LargeTest;

import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import static androidx.test.espresso.Espresso.closeSoftKeyboard;
import static androidx.test.espresso.Espresso.onData;
import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.action.ViewActions.click;
import static androidx.test.espresso.assertion.ViewAssertions.matches;
import static androidx.test.espresso.matcher.ViewMatchers.withId;
import static androidx.test.espresso.matcher.ViewMatchers.withText;

import android.util.Log;

import com.example.mergefault.data.AuthRepository;
import com.example.mergefault.data.EventRepository;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.firestore.CollectionReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;

import org.hamcrest.Description;
import org.junit.After;
import org.junit.Before;
import org.hamcrest.Matcher;
import org.hamcrest.TypeSafeMatcher;

import java.util.Calendar;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.TimeUnit;

@LargeTest
@RunWith(AndroidJUnit4.class)
public class AttendeeTest {
    FirebaseFirestore db;

    private String testAttendeeId;

    @Rule
    public ActivityScenarioRule<AttendeeHomeActivity> activityScenarioRule = new ActivityScenarioRule<>(AttendeeHomeActivity.class);

    @Test
    public void testProfileImageClick() {
        onView(withId(R.id.profileImageView)).perform(click());
        onView(withId(R.id.editProfilePictureButton)).check(matches(ViewMatchers.isDisplayed()));
    }
    @Test
    public void ProfileFunctionalityTest() {
        String name = "User";
        String email = "user@example.com";
        String imageUri = "https://api.dicebear.com/5.x/pixel-art/png?seed=User";
        String phoneNumber = "1234567890";

        onView(withId(R.id.profileImageView)).perform(click());
        waitForProfileEditable();

        // Perform UI actions to fill profile data
        onView(withId(R.id.editEmailText)).perform(click()).perform(ViewActions.typeText(email));
        closeSoftKeyboard();
        onView(withId(R.id.editAttendeeName)).perform(click()).perform(ViewActions.typeText(name));
        closeSoftKeyboard();
        onView(withId(R.id.editPhoneNumber)).perform(click()).perform(ViewActions.typeText(phoneNumber));
        closeSoftKeyboard();

        onView(withId(R.id.saveButton)).perform(click());

        db = FirebaseFirestore.getInstance();
        CollectionReference attendeesRef = db.collection("attendees");
        String savedAttendeeId = waitForProfile(
                name,
                email,
                imageUri,
                phoneNumber
        );
        //myEventsTest
        onView(withId(R.id.viewMyEventsButton)).perform(click());
        onView(withId(R.id.myEventListView)).perform(click());
        onView(withId(R.id.myEventListView)).check(matches(ViewMatchers.isDisplayed()));
        onView(withId(R.id.imageView)).perform(click());
        //browseEventsTest
        onView(withId(R.id.browseEventsButton)).perform(click());
        onView(withId(R.id.myEventListView)).perform(click());
        onView(withId(R.id.myEventListView)).check(matches(ViewMatchers.isDisplayed()));
        //clear Firebase
        awaitDelete(attendeesRef.document(savedAttendeeId).delete());
    }

    @Before
    public void setUp() {
        try {
            testAttendeeId = Tasks.await(
                    new AuthRepository().getOrCreateUserId(),
                    10, TimeUnit.SECONDS
            );
        } catch (Exception error) {
            throw new AssertionError("Unable to authenticate test attendee", error);
        }

        FirebaseFirestore firestore =
                FirebaseFirestore.getInstance();

        // Remove test data left behind if a previous run failed.
        deleteQuietly(
                firestore.collection("events")
                        .document(TEST_EVENT_ID)
                        .collection("attendees")
                        .document(testAttendeeId)
        );

        deleteQuietly(
                firestore.collection("events")
                        .document(TEST_EVENT_ID)
        );

        deleteQuietly(
                firestore.collection("attendees")
                        .document(testAttendeeId)
        );
    }

    @After
    public void tearDown() {
        FirebaseFirestore firestore =
                FirebaseFirestore.getInstance();

        deleteQuietly(
                firestore.collection("events")
                        .document(TEST_EVENT_ID)
                        .collection("attendees")
                        .document(testAttendeeId)
        );

        deleteQuietly(
                firestore.collection("events")
                        .document(TEST_EVENT_ID)
        );

        deleteQuietly(
                firestore.collection("attendees")
                        .document(testAttendeeId)
        );

    }

    @Test
    public void signUpAndWithdrawTest() throws Exception {
        String name = "User";
        String email = "user@example.com";
        String imageUri = "https://api.dicebear.com/5.x/pixel-art/png?seed=User";
        String phoneNumber = "1234567890";

        onView(withId(R.id.profileImageView)).perform(click());
        waitForProfileEditable();

        onView(withId(R.id.editEmailText)).perform(
                ViewActions.replaceText(email)
        );
        closeSoftKeyboard();

        onView(withId(R.id.editAttendeeName)).perform(
                ViewActions.replaceText(name)
        );
        closeSoftKeyboard();

        onView(withId(R.id.editPhoneNumber)).perform(
                ViewActions.replaceText(phoneNumber)
        );
        closeSoftKeyboard();

        onView(withId(R.id.saveButton)).perform(click());

        db = FirebaseFirestore.getInstance();
        CollectionReference attendeesRef = db.collection("attendees");
        String savedAttendeeId = waitForProfile(
                name,
                email,
                imageUri,
                phoneNumber
        );

        addSignupTestEvent();

        Matcher<Object> eventMatcher = eventWithId(TEST_EVENT_ID);

        onView(withId(R.id.browseEventsButton)).perform(click());
        waitForAdapterItem(R.id.myEventListView, eventMatcher);

        onData(eventMatcher)
                .inAdapterView(withId(R.id.myEventListView))
                .onChildView(withId(R.id.eventNameTextView))
                .perform(click());

        // This button is the sign-up button on AttendeeSignUpActivity.
        onView(withId(R.id.withdrawButton)).perform(click());
        waitForEventSignup(TEST_EVENT_ID, savedAttendeeId, true);

        onView(withId(R.id.imageView)).perform(click());
        onView(withId(R.id.viewMyEventsButton)).perform(click());

        waitForAdapterItem(R.id.myEventListView, eventMatcher);

        onData(eventMatcher)
                .inAdapterView(withId(R.id.myEventListView))
                .onChildView(withId(R.id.eventNameTextView))
                .perform(click());

        onView(withId(R.id.withdrawButton)).perform(click());

        waitForEventSignup(TEST_EVENT_ID, savedAttendeeId, false);

        awaitDelete(attendeesRef.document(savedAttendeeId).delete());
        awaitDelete(
                db.collection("events")
                        .document(TEST_EVENT_ID)
                        .delete()
        );
    }



    public void addTestUser(){
        db = FirebaseFirestore.getInstance();
        Map<String, Object> user = new HashMap<>();
        user.put("AttendeeName", "Test Name");
        user.put("AttendeeEmail", "test@ualberta.ca");
        user.put("AttendeePhoneNumber", "1234567890");
        user.put("AttendeeProfile", "http://image.com/image");
        db.collection("events").document("testdoc").collection("attendees").document("1234567890").set(user).addOnSuccessListener(documentReference -> {
            Log.d("Success", "Test User Added");

        }).addOnFailureListener(e -> {
            Log.d("Failure", "Test User not Added");
            Log.d("Error", e.toString());
        });
    }
    public void deleteTestUser(){
        db = FirebaseFirestore.getInstance();
        db.collection("events").document("testdoc").collection("attendees").document("1234567890").delete().addOnSuccessListener(unused -> {
            Log.d("Success", "Test User Deleted");

        }).addOnFailureListener(e -> {
            Log.d("Failure", "Test User not Deleted");
            Log.d("Error", e.toString());
        });
    }

    private String waitForProfile(
            String expectedName,
            String expectedEmail,
            String expectedImageUri,
            String expectedPhoneNumber
    ) {
        long deadline =
                System.currentTimeMillis() + TimeUnit.SECONDS.toMillis(10);

        while (System.currentTimeMillis() < deadline) {
            String attendeeId = testAttendeeId;
            if (attendeeId != null) {
                try {
                    DocumentSnapshot doc = Tasks.await(
                            FirebaseFirestore.getInstance()
                                    .collection("attendees")
                                    .document(attendeeId)
                                    .get(),
                            2,
                            TimeUnit.SECONDS
                    );

                    if (doc.exists()
                            && Objects.equals(
                                    expectedName,
                                    doc.getString("AttendeeName")
                            )
                            && Objects.equals(
                                    expectedEmail,
                                    doc.getString("AttendeeEmail")
                            )
                            && Objects.equals(
                                    expectedImageUri,
                                    doc.getString("AttendeeProfile")
                            )
                            && Objects.equals(
                                    expectedPhoneNumber,
                                    doc.getString("AttendeePhoneNumber")
                            )) {
                        return attendeeId;
                    }
                } catch (Exception ignored) {
                    // Firestore may still be finishing the profile write.
                }
            }

            sleepBriefly();
        }

        throw new AssertionError(
                "Timed out waiting for attendee profile"
        );
    }

    private void addSignupTestEvent() throws Exception {
        Calendar future = Calendar.getInstance();
        future.add(Calendar.DAY_OF_MONTH, 1);

        Map<String, Object> event = new HashMap<>();
        event.put("EventName", "Attendee Signup Test Event");
        event.put("DateTime", future.getTime());
        event.put("Description", "Instrumentation test event");
        event.put("EventID", TEST_EVENT_ID);
        event.put("EventPoster", null);
        event.put("GeoLocOn", false);
        event.put("Location", "Test Location");
        event.put("Status", EventRepository.STATUS_PUBLISHED);
        event.put("AttendeeLimit", 20);

        Tasks.await(
                FirebaseFirestore.getInstance()
                        .collection("events")
                        .document(TEST_EVENT_ID)
                        .set(event),
                5,
                TimeUnit.SECONDS
        );
    }

    private Matcher<Object> eventWithId(String eventId) {
        return new TypeSafeMatcher<Object>() {
            @Override
            protected boolean matchesSafely(Object item) {
                return item instanceof Event
                        && eventId.equals(
                                ((Event) item).getEventID()
                        );
            }

            @Override
            public void describeTo(Description description) {
                description.appendText(
                        "event with ID " + eventId
                );
            }
        };
    }

    private void waitForAdapterItem(
            int adapterViewId,
            Matcher<Object> dataMatcher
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
                                ((AdapterView<?>) view)
                                        .getAdapter();

                        if (adapter == null) {
                            return;
                        }

                        for (int i = 0;
                             i < adapter.getCount();
                             i++) {
                            if (dataMatcher.matches(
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

            sleepBriefly();
        }

        throw new AssertionError(
                "Timed out waiting for matching event in adapter view "
                        + adapterViewId
        );
    }

    private void waitForEventSignup(
            String eventId,
            String attendeeId,
            boolean shouldExist
    ) {
        long deadline =
                System.currentTimeMillis()
                        + TimeUnit.SECONDS.toMillis(10);

        while (System.currentTimeMillis() < deadline) {
            try {
                DocumentSnapshot doc = Tasks.await(
                        FirebaseFirestore.getInstance()
                                .collection("events")
                                .document(eventId)
                                .collection("attendees")
                                .document(attendeeId)
                                .get(),
                        2,
                        TimeUnit.SECONDS
                );

                if (doc.exists() == shouldExist) {
                    return;
                }
            } catch (Exception ignored) {
                // Firestore may still be applying the
                // sign-up/withdrawal.
            }

            sleepBriefly();
        }

        throw new AssertionError(
                "Timed out waiting for event signup state to become "
                        + shouldExist
        );
    }

    private void awaitDelete(
            com.google.android.gms.tasks.Task<Void> deleteTask
    ) {
        try {
            Tasks.await(
                    deleteTask,
                    5,
                    TimeUnit.SECONDS
            );
        } catch (Exception error) {
            throw new AssertionError(
                    "Failed to clean up Firestore test data",
                    error
            );
        }
    }

    private void sleepBriefly() {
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

    private void deleteQuietly(
            com.google.firebase.firestore.DocumentReference document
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
             * A missing Firestore document is fine here.
             */
        }
    }

    private static final String TEST_EVENT_ID =
            "attendee-signup-test-event";


    @Test
    public void backButtonDiscardsProfileEdits() throws Exception {
        Map<String, Object> original = new HashMap<>();
        original.put("AttendeeName", "Original Name");
        original.put("AttendeeEmail", "original@example.com");
        original.put("AttendeePhoneNumber", "5551110000");
        original.put("AttendeeProfile", "https://example.com/original.png");
        original.put("geoLocChecked", false);
        original.put("notifChecked", false);
        FirebaseFirestore firestore = FirebaseFirestore.getInstance();
        Tasks.await(firestore.collection("attendees")
                        .document(testAttendeeId).set(original),
                5, TimeUnit.SECONDS);

        onView(withId(R.id.profileImageView)).perform(click());
        waitForProfileEditable();
        onView(withId(R.id.editAttendeeName))
                .perform(ViewActions.replaceText("Changed Name"));
        closeSoftKeyboard();
        onView(withId(R.id.editPhoneNumber))
                .perform(ViewActions.replaceText("5552220000"));
        closeSoftKeyboard();
        // Image removal must not be committed until Save is pressed.
        onView(withId(R.id.deleteImageButton)).perform(click());
        onView(withId(R.id.backButton)).perform(click());

        DocumentSnapshot stored = Tasks.await(firestore.collection("attendees")
                        .document(testAttendeeId).get(), 5, TimeUnit.SECONDS);
        org.junit.Assert.assertEquals("Original Name", stored.getString("AttendeeName"));
        org.junit.Assert.assertEquals("5551110000", stored.getString("AttendeePhoneNumber"));
        org.junit.Assert.assertEquals("https://example.com/original.png",
                stored.getString("AttendeeProfile"));

        onView(withId(R.id.profileImageView)).perform(click());
        waitForProfileEditable();
        onView(withId(R.id.editAttendeeName))
                .check(matches(withText("Original Name")));
    }

    @Test
    public void androidBackDiscardsProfileEdits() throws Exception {
        Map<String, Object> original = new HashMap<>();
        original.put("AttendeeName", "Original Name");
        original.put("AttendeeEmail", "original@example.com");
        original.put("AttendeeProfile", "https://example.com/original.png");
        original.put("geoLocChecked", false);
        original.put("notifChecked", false);
        FirebaseFirestore firestore = FirebaseFirestore.getInstance();
        Tasks.await(firestore.collection("attendees")
                        .document(testAttendeeId).set(original),
                5, TimeUnit.SECONDS);

        onView(withId(R.id.profileImageView)).perform(click());
        waitForProfileEditable();
        onView(withId(R.id.editAttendeeName))
                .perform(ViewActions.replaceText("Unsaved Name"));
        closeSoftKeyboard();
        androidx.test.espresso.Espresso.pressBack();

        DocumentSnapshot stored = Tasks.await(firestore.collection("attendees")
                        .document(testAttendeeId).get(), 5, TimeUnit.SECONDS);
        org.junit.Assert.assertEquals("Original Name", stored.getString("AttendeeName"));
    }

    @Test
    public void profileLoadsFieldsFromFirestore() throws Exception {
        Map<String, Object> existing = new HashMap<>();
        existing.put("AttendeeName", "Server Profile");
        existing.put("AttendeeEmail", "server@example.com");
        existing.put("AttendeePhoneNumber", "5551230000");
        existing.put("AttendeeProfile", "https://example.com/profile.png");
        existing.put("geoLocChecked", false);
        existing.put("notifChecked", false);
        Tasks.await(FirebaseFirestore.getInstance()
                        .collection("attendees").document(testAttendeeId).set(existing),
                5, TimeUnit.SECONDS);

        onView(withId(R.id.profileImageView)).perform(click());
        waitForProfileEditable();
        onView(withId(R.id.editAttendeeName))
                .check(matches(withText("Server Profile")));
        onView(withId(R.id.editEmailText))
                .check(matches(withText("server@example.com")));
        onView(withId(R.id.editPhoneNumber))
                .check(matches(withText("5551230000")));
        onView(withId(R.id.notifSwitch))
                .check(matches(ViewMatchers.isNotChecked()));

        // Editing other fields must not overwrite the Firestore image URL.
        onView(withId(R.id.editPhoneNumber)).perform(
                ViewActions.replaceText("5559990000"));
        closeSoftKeyboard();
        onView(withId(R.id.saveButton)).perform(click());
        waitForProfile("Server Profile", "server@example.com",
                "https://example.com/profile.png", "5559990000");
    }

    @Test
    public void disablingNotificationPreferenceKeepsLocationPreference() throws Exception {
        Map<String, Object> profile = new HashMap<>();
        profile.put("AttendeeName", "Notifications Test");
        profile.put("AttendeeEmail", "notificationstest@example.com");
        profile.put("AttendeeProfile", "https://example.com/profile.png");
        profile.put("geoLocChecked", false);
        profile.put("notifChecked", true);
        Tasks.await(FirebaseFirestore.getInstance()
                        .collection("attendees").document(testAttendeeId).set(profile),
                5, TimeUnit.SECONDS);

        onView(withId(R.id.profileImageView)).perform(click());
        waitForProfileEditable();
        boolean systemNotificationsAllowed =
                NotificationPermissionHelper.canDisplayNotifications(
                        androidx.test.platform.app.InstrumentationRegistry
                                .getInstrumentation().getTargetContext());
        if (systemNotificationsAllowed) {
            onView(withId(R.id.notifSwitch))
                    .check(matches(ViewMatchers.isChecked()));
            onView(withId(R.id.notifSwitch)).perform(click());
        }
        // If Android permission was denied, loading the profile should
        // automatically switch off the global push preference instead.
        onView(withId(R.id.notifSwitch))
                .check(matches(ViewMatchers.isNotChecked()));
        onView(withId(R.id.geolocationTrackSwitch))
                .check(matches(ViewMatchers.isNotChecked()));
        onView(withId(R.id.saveButton)).perform(click());

        // Saving a disabled app preference must not require Android permission.
        waitForProfile("Notifications Test", "notificationstest@example.com",
                "https://example.com/profile.png", null);
        DocumentSnapshot saved = Tasks.await(FirebaseFirestore.getInstance()
                        .collection("attendees").document(testAttendeeId).get(),
                5, TimeUnit.SECONDS);
        org.junit.Assert.assertEquals(Boolean.FALSE,
                saved.getBoolean("notifChecked"));
        org.junit.Assert.assertEquals(Boolean.FALSE,
                saved.getBoolean("geoLocChecked"));
    }

    @Test
    public void enablingGlobalNotificationsPersistsOnFirstSave() throws Exception {
        // The runtime permission is exercised manually; this test verifies the
        // Firestore update when system alerts are already allowed.
        org.junit.Assume.assumeTrue(
                "Requires Android notifications to be enabled",
                NotificationPermissionHelper.canDisplayNotifications(
                        androidx.test.platform.app.InstrumentationRegistry
                                .getInstrumentation().getTargetContext()));

        Map<String, Object> profile = new HashMap<>();
        profile.put("AttendeeName", "Enable Notifications Test");
        profile.put("AttendeeEmail", "enable@example.com");
        profile.put("AttendeeProfile", "https://example.com/profile.png");
        profile.put("geoLocChecked", false);
        profile.put("notifChecked", false);
        FirebaseFirestore firestore = FirebaseFirestore.getInstance();
        Tasks.await(firestore.collection("attendees")
                        .document(testAttendeeId).set(profile),
                5, TimeUnit.SECONDS);

        onView(withId(R.id.profileImageView)).perform(click());
        waitForProfileEditable();
        onView(withId(R.id.notifSwitch))
                .check(matches(ViewMatchers.isNotChecked()))
                .perform(click());
        onView(withId(R.id.saveButton)).perform(click());

        long deadline = System.currentTimeMillis() + TimeUnit.SECONDS.toMillis(10);
        while (System.currentTimeMillis() < deadline) {
            DocumentSnapshot saved = Tasks.await(firestore.collection("attendees")
                            .document(testAttendeeId).get(),
                    3, TimeUnit.SECONDS);
            if (Boolean.TRUE.equals(saved.getBoolean("notifChecked"))) {
                org.junit.Assert.assertEquals(Boolean.FALSE,
                        saved.getBoolean("geoLocChecked"));
                // The displayed state should also survive leaving and reopening.
                onView(withId(R.id.profileImageView)).perform(click());
                waitForProfileEditable();
                onView(withId(R.id.notifSwitch))
                        .check(matches(ViewMatchers.isChecked()));
                return;
            }
            sleepBriefly();
        }
        throw new AssertionError("Global notifications did not save on the first attempt");
    }

    @Test
    public void deniedAndroidNotificationPermissionTurnsOffGlobalPreference()
            throws Exception {
        org.junit.Assume.assumeFalse(
                "Only runs when Android notifications are denied",
                NotificationPermissionHelper.canDisplayNotifications(
                        androidx.test.platform.app.InstrumentationRegistry
                                .getInstrumentation().getTargetContext()));

        Map<String, Object> profile = new HashMap<>();
        profile.put("AttendeeName", "Denied Permission Test");
        profile.put("AttendeeEmail", "denied@example.com");
        profile.put("AttendeeProfile", "https://example.com/profile.png");
        profile.put("geoLocChecked", false);
        profile.put("notifChecked", true);
        Tasks.await(FirebaseFirestore.getInstance()
                        .collection("attendees").document(testAttendeeId).set(profile),
                5, TimeUnit.SECONDS);

        onView(withId(R.id.profileImageView)).perform(click());
        waitForProfileEditable();
        onView(withId(R.id.notifSwitch))
                .check(matches(ViewMatchers.isNotChecked()));
        onView(withId(R.id.geolocationTrackSwitch))
                .check(matches(ViewMatchers.isNotChecked()));

        long deadline = System.currentTimeMillis() + TimeUnit.SECONDS.toMillis(10);
        while (System.currentTimeMillis() < deadline) {
            DocumentSnapshot saved = Tasks.await(FirebaseFirestore.getInstance()
                            .collection("attendees").document(testAttendeeId).get(),
                    3, TimeUnit.SECONDS);
            if (Boolean.FALSE.equals(saved.getBoolean("notifChecked"))) return;
            sleepBriefly();
        }
        throw new AssertionError("Denied Android permission was not synced to Firestore");
    }

    private void waitForProfileEditable() {
        long deadline = System.currentTimeMillis() + TimeUnit.SECONDS.toMillis(10);
        while (System.currentTimeMillis() < deadline) {
            try {
                onView(withId(R.id.editAttendeeName))
                        .check(matches(ViewMatchers.isEnabled()));
                return;
            } catch (AssertionError notLoadedYet) {
                sleepBriefly();
            }
        }
        throw new AssertionError("Timed out waiting for Firestore profile load");
    }

}
