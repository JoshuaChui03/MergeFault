package com.example.mergefault;

import android.content.Context;
import android.content.SharedPreferences;
import android.widget.Adapter;
import android.widget.AdapterView;

import androidx.test.core.app.ApplicationProvider;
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
import static org.junit.Assert.assertEquals;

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

    private SharedPreferences sharedPreferences;

    @Rule
    public ActivityScenarioRule<AttendeeHomeActivity> activityScenarioRule = new ActivityScenarioRule<>(AttendeeHomeActivity.class);

    /*
    @Before
    public void setUp() {
        Context context = ApplicationProvider.getApplicationContext();
        sharedPreferences = context.getSharedPreferences("UserProfile", Context.MODE_PRIVATE);
    }

    @After
    public void tearDown() {
        // Clean up shared preferences after each test
        sharedPreferences.edit().clear().apply();
    }

     */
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

        // Perform UI actions to fill profile data
        onView(withId(R.id.editEmailText)).perform(click()).perform(ViewActions.typeText(email));
        closeSoftKeyboard();
        onView(withId(R.id.editAttendeeName)).perform(click()).perform(ViewActions.typeText(name));
        closeSoftKeyboard();
        onView(withId(R.id.editPhoneNumber)).perform(click()).perform(ViewActions.typeText(phoneNumber));
        closeSoftKeyboard();

        onView(withId(R.id.cancelButton)).perform(click());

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
        Context context =
                ApplicationProvider.getApplicationContext();

        sharedPreferences = context.getSharedPreferences(
                "UserProfile",
                Context.MODE_PRIVATE
        );

        /*
         * Each test must start with a clean local profile.
         *
         * AttendeeEditProfileActivity loads these values when it opens,
         * so leaving preferences from a previous test causes typeText()
         * and profile assertions to use stale data.
         */
        sharedPreferences.edit().clear().commit();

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

        if (sharedPreferences != null) {
            sharedPreferences
                    .edit()
                    .clear()
                    .commit();
        }
    }

    @Test
    public void signUpAndWithdrawTest() throws Exception {
        String name = "User";
        String email = "user@example.com";
        String imageUri = "https://api.dicebear.com/5.x/pixel-art/png?seed=User";
        String phoneNumber = "1234567890";

        onView(withId(R.id.profileImageView)).perform(click());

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

        onView(withId(R.id.cancelButton)).perform(click());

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

        SharedPreferences preferences = ApplicationProvider
                .getApplicationContext()
                .getSharedPreferences("UserProfile", Context.MODE_PRIVATE);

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
        event.put("OrganizerID", "test-organizer");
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

    public void testSaveProfileData() {
        String name = "User";
        String email = "user@example.com";
        String imageUri = "https://api.dicebear.com/5.x/pixel-art/png?seed=User";
        String phoneNumber = "1234567890";

        onView(withId(R.id.profileImageView)).perform(click());

        // Perform UI actions to fill profile data
        onView(withId(R.id.editEmailText)).perform(click()).perform(ViewActions.typeText(email));
        onView(withId(R.id.editAttendeeName)).perform(click()).perform(ViewActions.typeText(name));
        onView(withId(R.id.editPhoneNumber)).perform(click()).perform(ViewActions.typeText(phoneNumber));
        closeSoftKeyboard();
        onView(withId(R.id.cancelButton)).perform(click());

        // Validate that profile data is saved correctly in SharedPreferences
        assertEquals(name, sharedPreferences.getString("name", null));
        assertEquals(email, sharedPreferences.getString("email", null));
        assertEquals(imageUri, sharedPreferences.getString("imageUri", null));
        assertEquals(phoneNumber, sharedPreferences.getString("phonenumber", null));
    }
}