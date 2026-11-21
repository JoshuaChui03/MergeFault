package com.example.mergefault;

import static androidx.test.espresso.Espresso.onData;
import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.action.ViewActions.click;
import static androidx.test.espresso.matcher.ViewMatchers.withId;
import static androidx.test.espresso.matcher.ViewMatchers.withText;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;

import android.widget.Adapter;
import android.widget.AdapterView;

import androidx.test.ext.junit.rules.ActivityScenarioRule;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.LargeTest;

import com.google.android.gms.tasks.Tasks;
import com.example.mergefault.data.DemoAdminRepository;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.storage.FirebaseStorage;
import com.google.firebase.storage.StorageReference;

import org.hamcrest.Description;
import org.hamcrest.Matcher;
import org.hamcrest.TypeSafeMatcher;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.Date;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;

@LargeTest
@RunWith(AndroidJUnit4.class)
public class AdminTest {

    private static final String TEST_EVENT_ID = "admin-test-event";
    private static final String TEST_ATTENDEE_ID = "admin-test-attendee";

    private static final String TEST_PROFILE_IMAGE_PATH =
            "attendeeProfileImages/" + TEST_ATTENDEE_ID + ".jpg";
    private static final String TEST_EVENT_POSTER_PATH =
            "eventPosters/" + TEST_EVENT_ID + ".jpg";
    private static final String TEST_CHECK_IN_QR_PATH =
            "QRCodes/CheckIn/" + TEST_EVENT_ID + ".png";
    private static final String TEST_PROMOTION_QR_PATH =
            "QRCodes/Promotion/" + TEST_EVENT_ID + ".png";

    private FirebaseFirestore db;
    private FirebaseStorage storage;

    @Rule
    public ActivityScenarioRule<AdminHomeActivity> activityScenarioRule =
            new ActivityScenarioRule<>(AdminHomeActivity.class);

    @Before
    public void setUp() throws Exception {
        // An administrator must carry a real Auth claim even in the local
        // emulator; the old unrestricted debug deletion override is gone.
        Tasks.await(new DemoAdminRepository().unlock("demo1234"),
                20, TimeUnit.SECONDS);
        db = FirebaseFirestore.getInstance();
        storage = FirebaseStorage.getInstance();
        clearTestData();
    }

    @After
    public void tearDown() throws Exception {
        try {
            clearTestData();
        } finally {
            Tasks.await(new DemoAdminRepository().lock(),
                    20, TimeUnit.SECONDS);
        }
    }

    @Test
    public void testDeleteEvents() throws Exception {
        Map<String, Object> event = new HashMap<>();

        event.put("EventName", "Admin Test Event");
        event.put(
                "DateTime",
                new Date(System.currentTimeMillis() + TimeUnit.DAYS.toMillis(1))
        );
        event.put("Description", "Test Description");
        event.put("EventID", TEST_EVENT_ID);
        event.put("EventPoster", null);
        event.put("GeoLocOn", true);
        event.put("Location", "Test Location");
        event.put("AttendeeLimit", 20);

        DocumentReference eventRef =
                db.collection("events").document(TEST_EVENT_ID);

        Tasks.await(
                eventRef.set(event),
                5,
                TimeUnit.SECONDS
        );

        createStorageFixture(TEST_EVENT_POSTER_PATH);
        createStorageFixture(TEST_CHECK_IN_QR_PATH);
        createStorageFixture(TEST_PROMOTION_QR_PATH);

        onView(withId(R.id.manageEventsButton)).perform(click());

        onData(eventWithId(TEST_EVENT_ID))
                .inAdapterView(withId(R.id.myEventListView))
                .perform(click());

        onView(withText("Delete")).perform(click());

        DocumentSnapshot deletedEvent =
                waitForDocumentDeletion(eventRef);

        assertFalse(deletedEvent.exists());
    }

    @Test
    public void testDeleteProfile() throws Exception {
        Map<String, Object> user = createTestAttendee();

        DocumentReference attendeeRef =
                db.collection("attendees").document(TEST_ATTENDEE_ID);

        Tasks.await(
                attendeeRef.set(user),
                5,
                TimeUnit.SECONDS
        );

        createStorageFixture(TEST_PROFILE_IMAGE_PATH);

        onView(withId(R.id.manageProfilesButton)).perform(click());

        onData(attendeeWithId(TEST_ATTENDEE_ID))
                .inAdapterView(withId(R.id.profileLinearLayout))
                .perform(click());

        onView(withText("Remove")).perform(click());

        DocumentSnapshot deletedAttendee =
                waitForDocumentDeletion(attendeeRef);

        assertFalse(deletedAttendee.exists());
    }

    @Test
    public void testDeleteImage() throws Exception {
        Map<String, Object> user = createTestAttendee();

        DocumentReference attendeeRef =
                db.collection("attendees").document(TEST_ATTENDEE_ID);

        Tasks.await(
                attendeeRef.set(user),
                5,
                TimeUnit.SECONDS
        );

        createStorageFixture(TEST_PROFILE_IMAGE_PATH);

        onView(withId(R.id.manageImages)).perform(click());

        Matcher<Object> imageMatcher = imageForDocument(TEST_ATTENDEE_ID);
        waitForAdapterItem(R.id.imageListView, imageMatcher);

        onData(imageMatcher)
                .inAdapterView(withId(R.id.imageListView))
                .perform(click());

        onView(withText("Remove")).perform(click());

        DocumentSnapshot attendee =
                waitForFieldToBeNull(
                        attendeeRef,
                        "AttendeeProfile"
                );

        assertNull(attendee.get("AttendeeProfile"));
    }

    private Map<String, Object> createTestAttendee() {
        Map<String, Object> user = new HashMap<>();

        user.put("AttendeeName", "Admin Test Attendee");
        user.put("AttendeeEmail", "admin-test@example.com");
        user.put("AttendeePhoneNumber", "1234567890");
        user.put("AttendeeID", TEST_ATTENDEE_ID);
        user.put(
                "AttendeeProfile",
                "https://example.com/" + TEST_ATTENDEE_ID + ".jpg"
        );

        return user;
    }

    private void createStorageFixture(String path) throws Exception {
        StorageReference reference =
                storage.getReference().child(path);

        Tasks.await(
                reference.putBytes(new byte[]{1, 2, 3, 4}),
                5,
                TimeUnit.SECONDS
        );
    }

    private void deleteStorageFixtureQuietly(String path) {
        try {
            Tasks.await(
                    storage.getReference()
                            .child(path)
                            .delete(),
                    5,
                    TimeUnit.SECONDS
            );
        } catch (Exception ignored) {
            /*
             * The application may already have deleted the object.
             * Test cleanup should not fail because of that.
             */
        }
    }

    private void clearTestData() throws Exception {
        Tasks.await(
                db.collection("events")
                        .document(TEST_EVENT_ID)
                        .delete(),
                5,
                TimeUnit.SECONDS
        );

        Tasks.await(
                db.collection("attendees")
                        .document(TEST_ATTENDEE_ID)
                        .delete(),
                5,
                TimeUnit.SECONDS
        );

        deleteStorageFixtureQuietly(TEST_PROFILE_IMAGE_PATH);
        deleteStorageFixtureQuietly(TEST_EVENT_POSTER_PATH);
        deleteStorageFixtureQuietly(TEST_CHECK_IN_QR_PATH);
        deleteStorageFixtureQuietly(TEST_PROMOTION_QR_PATH);
    }

    private DocumentSnapshot waitForDocumentDeletion(
            DocumentReference reference
    ) throws Exception {
        long deadline =
                System.currentTimeMillis() + TimeUnit.SECONDS.toMillis(5);

        DocumentSnapshot snapshot =
                Tasks.await(reference.get(), 5, TimeUnit.SECONDS);

        while (snapshot.exists()
                && System.currentTimeMillis() < deadline) {
            Thread.sleep(100);

            snapshot = Tasks.await(
                    reference.get(),
                    5,
                    TimeUnit.SECONDS
            );
        }

        return snapshot;
    }

    private DocumentSnapshot waitForFieldToBeNull(
            DocumentReference reference,
            String fieldName
    ) throws Exception {
        long deadline =
                System.currentTimeMillis() + TimeUnit.SECONDS.toMillis(5);

        DocumentSnapshot snapshot =
                Tasks.await(reference.get(), 5, TimeUnit.SECONDS);

        while (snapshot.get(fieldName) != null
                && System.currentTimeMillis() < deadline) {
            Thread.sleep(100);

            snapshot = Tasks.await(
                    reference.get(),
                    5,
                    TimeUnit.SECONDS
            );
        }

        return snapshot;
    }

    private void waitForAdapterItem(
            int adapterViewId,
            Matcher<Object> dataMatcher
    ) throws Exception {
        long deadline =
                System.currentTimeMillis() + TimeUnit.SECONDS.toMillis(5);

        while (System.currentTimeMillis() < deadline) {
            final boolean[] found = {false};

            onView(withId(adapterViewId)).check((view, noViewFoundException) -> {
                if (noViewFoundException != null) {
                    throw noViewFoundException;
                }

                Adapter adapter = ((AdapterView<?>) view).getAdapter();

                if (adapter == null) {
                    return;
                }

                for (int i = 0; i < adapter.getCount(); i++) {
                    if (dataMatcher.matches(adapter.getItem(i))) {
                        found[0] = true;
                        return;
                    }
                }
            });

            if (found[0]) {
                return;
            }

            Thread.sleep(100);
        }

        throw new AssertionError(
                "Timed out waiting for matching item in adapter view "
                        + adapterViewId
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
                        "Event with ID " + eventId
                );
            }
        };
    }

    private Matcher<Object> attendeeWithId(String attendeeId) {
        return new TypeSafeMatcher<Object>() {
            @Override
            protected boolean matchesSafely(Object item) {
                return item instanceof Attendee
                        && attendeeId.equals(
                        ((Attendee) item).getAttendeeId()
                );
            }

            @Override
            public void describeTo(Description description) {
                description.appendText(
                        "Attendee with ID " + attendeeId
                );
            }
        };
    }

    private Matcher<Object> imageForDocument(String documentId) {
        return new TypeSafeMatcher<Object>() {
            @Override
            protected boolean matchesSafely(Object item) {
                if (!(item instanceof String[])) {
                    return false;
                }

                String[] image = (String[]) item;

                return image.length >= 3
                        && documentId.equals(image[2]);
            }

            @Override
            public void describeTo(Description description) {
                description.appendText(
                        "Image belonging to document " + documentId
                );
            }
        };
    }
}
