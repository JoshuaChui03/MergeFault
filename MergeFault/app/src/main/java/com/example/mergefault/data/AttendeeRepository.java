package com.example.mergefault.data;

import android.net.Uri;

import com.example.mergefault.Attendee;
import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.firestore.CollectionReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.QueryDocumentSnapshot;
import com.google.firebase.firestore.SetOptions;
import com.google.firebase.storage.FirebaseStorage;
import com.google.firebase.storage.StorageException;
import com.google.firebase.storage.StorageReference;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Provides shared access to attendee data stored in Firestore.
 */
public class AttendeeRepository {

    /**
     * Handle for a realtime repository listener.
     */
    @FunctionalInterface
    public interface Subscription {
        void remove();
    }

    /**
     * Receives realtime changes to one attendee profile.
     */
    public interface AttendeeListener {
        void onAttendeeChanged(Attendee attendee);

        void onAttendeeDeleted();

        void onError(Exception error);
    }

    /**
     * Receives realtime changes to attendee profiles.
     */
    public interface AttendeeListListener {
        void onAttendeesChanged(List<Attendee> attendees);

        void onError(Exception error);
    }

    /**
     * Receives realtime attendee membership for one event.
     */
    public interface EventAttendeeListListener {
        void onAttendeesChanged(
                List<Attendee> attendees,
                int checkInCount,
                int signUpCount
        );

        void onError(Exception error);
    }

    private final FirebaseFirestore db;
    private final CollectionReference attendeesRef;
    private final FirebaseStorage storage;
    private final AuthRepository authRepository;

    public AttendeeRepository() {
        db = FirebaseFirestore.getInstance();
        attendeesRef = db.collection("attendees");
        storage = FirebaseStorage.getInstance();
        authRepository = new AuthRepository();
    }


    /**
     * Creates a Firestore document ID for a new attendee profile.
     *
     * @return a unique attendee document ID
     */
    public String createAttendeeId() {
        return attendeesRef.document().getId();
    }

    /**
     * Checks whether an attendee profile currently exists.
     *
     * @param attendeeId Firestore document ID of the attendee
     * @return a Task containing true when the attendee document exists
     */
    public Task<Boolean> attendeeExists(String attendeeId) {
        return attendeesRef
                .document(attendeeId)
                .get()
                .continueWith(task -> {
                    if (!task.isSuccessful()) {
                        Exception error = task.getException();

                        if (error != null) {
                            throw error;
                        }

                        throw new IllegalStateException(
                                "Failed to check attendee profile"
                        );
                    }

                    DocumentSnapshot document = task.getResult();
                    return document != null && document.exists();
                });
    }

    /**
     * Uploads a locally selected attendee profile image and returns its download URL.
     *
     * @param attendeeId Firestore document ID of the attendee
     * @param imageUri local content/file URI selected by the user
     * @return a Task containing the uploaded image download URL
     */
    public Task<String> uploadProfileImage(String attendeeId, Uri imageUri) {
        StorageReference profileImageRef = storage
                .getReference()
                .child("attendeeProfileImages/" + attendeeId + ".jpg");

        return profileImageRef
                .putFile(imageUri)
                .continueWithTask(task -> {
                    if (!task.isSuccessful()) {
                        Exception error = task.getException();

                        if (error != null) {
                            throw error;
                        }

                        throw new IllegalStateException(
                                "Failed to upload attendee profile image"
                        );
                    }

                    return profileImageRef.getDownloadUrl();
                })
                .continueWith(task -> {
                    if (!task.isSuccessful()) {
                        Exception error = task.getException();

                        if (error != null) {
                            throw error;
                        }

                        throw new IllegalStateException(
                                "Failed to get attendee profile image URL"
                        );
                    }

                    Uri downloadUri = task.getResult();
                    return downloadUri != null ? downloadUri.toString() : null;
                });
    }

    /**
     * Saves attendee profile fields without exposing Firestore references to the UI layer.
     */
    public Task<Void> saveProfile(
            String attendeeId,
            String name,
            String phoneNumber,
            String email,
            boolean geoLocChecked,
            boolean notifChecked,
            String profileImageUrl
    ) {
        return authRepository
                .getOrCreateUserId()
                .onSuccessTask(ownerUid -> {
                    HashMap<String, Object> data = new HashMap<>();
                    data.put("AttendeeProfile", profileImageUrl);
                    data.put("AttendeeName", name);
                    data.put("AttendeePhoneNumber", phoneNumber);
                    data.put("AttendeeEmail", email);
                    data.put("geoLocChecked", geoLocChecked);
                    data.put("notifChecked", notifChecked);
                    data.put("OwnerUid", ownerUid);

                    return attendeesRef
                            .document(attendeeId)
                            .set(data, SetOptions.merge());
                });
    }

    /**
     * Deletes the attendee's uploaded profile image when one exists.
     * Missing files are treated as an already-completed deletion.
     */
    public Task<Void> deleteProfileImage(String attendeeId) {
        StorageReference profileImageRef = storage
                .getReference()
                .child("attendeeProfileImages/" + attendeeId + ".jpg");

        return ignoreMissingStorageObject(profileImageRef);
    }

    /**
     * Listens for realtime changes to one attendee profile.
     *
     * @param attendeeId Firestore document ID of the attendee
     * @param listener callback receiving the mapped attendee profile
     * @return a subscription that should be removed when the caller is destroyed
     */
    public Subscription listenToAttendee(
            String attendeeId,
            AttendeeListener listener
    ) {
        AtomicBoolean active = new AtomicBoolean(true);
        ListenerRegistration registration = attendeesRef
                .document(attendeeId)
                .addSnapshotListener((document, error) -> {
                    if (!active.get()) {
                        return;
                    }

                    if (error != null) {
                        listener.onError(error);
                        return;
                    }

                    if (document == null || !document.exists()) {
                        listener.onAttendeeDeleted();
                        return;
                    }

                    listener.onAttendeeChanged(mapProfile(document));
                });

        return () -> {
            active.set(false);
            registration.remove();
        };
    }

    /**
     * Listens for realtime changes to all attendee profiles.
     *
     * @param listener callback receiving mapped attendee models
     * @return a subscription that should be removed when the caller is destroyed
     */
    public Subscription listenToAttendees(AttendeeListListener listener) {
        AtomicBoolean active = new AtomicBoolean(true);
        ListenerRegistration registration = attendeesRef.addSnapshotListener(
                (value, error) -> {
                    if (!active.get()) {
                        return;
                    }

                    if (error != null) {
                        listener.onError(error);
                        return;
                    }

                    List<Attendee> attendees = new ArrayList<>();

                    if (value != null) {
                        for (QueryDocumentSnapshot document : value) {
                            attendees.add(mapProfile(document));
                        }
                    }

                    listener.onAttendeesChanged(attendees);
                }
        );

        return () -> {
            active.set(false);
            registration.remove();
        };
    }

    /**
     * Listens for realtime attendee membership for a specific event.
     * Profile fields are loaded from the attendee collection and combined with
     * event-specific check-in fields before the callback is invoked.
     *
     * @param eventId Firestore document ID of the event
     * @param listener callback receiving attendees and aggregate counts
     * @return a subscription that should be removed when the caller is destroyed
     */
    public Subscription listenToEventAttendees(
            String eventId,
            EventAttendeeListListener listener
    ) {
        AtomicBoolean active = new AtomicBoolean(true);
        Object stateLock = new Object();

        Map<String, EventAttendeeState> eventAttendees =
                new LinkedHashMap<>();
        Map<String, Attendee> attendeeProfiles =
                new HashMap<>();
        Map<String, Subscription> profileSubscriptions =
                new HashMap<>();

        Runnable publishAttendees = () -> {
            List<Attendee> attendees = new ArrayList<>();
            int checkInCount = 0;
            int signUpCount;

            synchronized (stateLock) {
                if (!active.get()) {
                    return;
                }

                // Wait until every current event attendee has produced an
                // initial profile snapshot so the UI receives one coherent list.
                if (!attendeeProfiles.keySet().containsAll(
                        eventAttendees.keySet()
                )) {
                    return;
                }

                for (Map.Entry<String, EventAttendeeState> entry
                        : eventAttendees.entrySet()) {
                    String attendeeId = entry.getKey();
                    EventAttendeeState eventState = entry.getValue();
                    Attendee profile = attendeeProfiles.get(attendeeId);

                    attendees.add(
                            combineEventAttendee(
                                    profile,
                                    attendeeId,
                                    eventState.checkInCount,
                                    eventState.checkedIn
                            )
                    );
                    checkInCount += eventState.checkInCount;
                }

                signUpCount = eventAttendees.size();
            }

            listener.onAttendeesChanged(
                    attendees,
                    checkInCount,
                    signUpCount
            );
        };

        ListenerRegistration eventRegistration = db
                .collection("events")
                .document(eventId)
                .collection("attendees")
                .addSnapshotListener((value, error) -> {
                    if (!active.get()) {
                        return;
                    }

                    if (error != null) {
                        listener.onError(error);
                        return;
                    }

                    Map<String, EventAttendeeState> updatedEventAttendees =
                            new LinkedHashMap<>();

                    if (value != null) {
                        for (QueryDocumentSnapshot eventAttendee : value) {
                            Long checkInCountValue =
                                    eventAttendee.getLong("CheckedInCount");
                            int attendeeCheckInCount =
                                    checkInCountValue != null
                                            ? checkInCountValue.intValue()
                                            : 0;

                            updatedEventAttendees.put(
                                    eventAttendee.getId(),
                                    new EventAttendeeState(
                                            attendeeCheckInCount,
                                            eventAttendee.getBoolean("CheckedIn")
                                    )
                            );
                        }
                    }

                    synchronized (stateLock) {
                        List<String> removedAttendeeIds = new ArrayList<>();

                        for (String attendeeId
                                : profileSubscriptions.keySet()) {
                            if (!updatedEventAttendees.containsKey(attendeeId)) {
                                removedAttendeeIds.add(attendeeId);
                            }
                        }

                        for (String attendeeId : removedAttendeeIds) {
                            Subscription profileSubscription =
                                    profileSubscriptions.remove(attendeeId);

                            if (profileSubscription != null) {
                                profileSubscription.remove();
                            }

                            attendeeProfiles.remove(attendeeId);
                        }

                        eventAttendees.clear();
                        eventAttendees.putAll(updatedEventAttendees);

                        for (String attendeeId : eventAttendees.keySet()) {
                            if (profileSubscriptions.containsKey(attendeeId)) {
                                continue;
                            }

                            Subscription profileSubscription =
                                    listenToAttendee(
                                            attendeeId,
                                            new AttendeeListener() {
                                                @Override
                                                public void onAttendeeChanged(
                                                        Attendee attendee
                                                ) {
                                                    synchronized (stateLock) {
                                                        if (!active.get() ||
                                                                !eventAttendees
                                                                        .containsKey(
                                                                                attendeeId
                                                                        )) {
                                                            return;
                                                        }

                                                        attendeeProfiles.put(
                                                                attendeeId,
                                                                attendee
                                                        );
                                                    }

                                                    publishAttendees.run();
                                                }

                                                @Override
                                                public void onAttendeeDeleted() {
                                                    synchronized (stateLock) {
                                                        if (!active.get() ||
                                                                !eventAttendees
                                                                        .containsKey(
                                                                                attendeeId
                                                                        )) {
                                                            return;
                                                        }

                                                        // Keep the ID marked as loaded so
                                                        // the aggregate list can still be
                                                        // published while the membership
                                                        // document is being cleaned up.
                                                        attendeeProfiles.put(
                                                                attendeeId,
                                                                null
                                                        );
                                                    }

                                                    publishAttendees.run();
                                                }

                                                @Override
                                                public void onError(Exception error) {
                                                    if (active.get()) {
                                                        listener.onError(error);
                                                    }
                                                }
                                            }
                                    );

                            profileSubscriptions.put(
                                    attendeeId,
                                    profileSubscription
                            );
                        }
                    }

                    publishAttendees.run();
                });

        return () -> {
            active.set(false);
            eventRegistration.remove();

            synchronized (stateLock) {
                for (Subscription subscription
                        : profileSubscriptions.values()) {
                    subscription.remove();
                }

                profileSubscriptions.clear();
                attendeeProfiles.clear();
                eventAttendees.clear();
            }
        };
    }

    /**
     * Loads stored check-in locations for all attendees signed up to an event.
     *
     * @param eventId Firestore document ID of the event
     * @return a Task containing non-empty stored check-in location strings
     */
    public Task<List<String>> getEventCheckInLocations(String eventId) {
        return db
                .collection("events")
                .document(eventId)
                .collection("attendees")
                .get()
                .continueWith(task -> {
                    if (!task.isSuccessful()) {
                        Exception error = task.getException();

                        if (error != null) {
                            throw error;
                        }

                        throw new IllegalStateException(
                                "Failed to load attendee check-in locations"
                        );
                    }

                    List<String> locations = new ArrayList<>();

                    if (task.getResult() != null) {
                        for (DocumentSnapshot document
                                : task.getResult().getDocuments()) {
                            String location =
                                    document.getString("CheckInLocation");

                            if (location != null && !location.trim().isEmpty()) {
                                locations.add(location);
                            }
                        }
                    }

                    return locations;
                });
    }

    private static class EventAttendeeState {
        private final int checkInCount;
        private final Boolean checkedIn;

        private EventAttendeeState(int checkInCount, Boolean checkedIn) {
            this.checkInCount = checkInCount;
            this.checkedIn = checkedIn;
        }
    }

    private Attendee mapProfile(DocumentSnapshot document) {
        return new Attendee(
                document.getString("AttendeeName"),
                document.getString("AttendeePhoneNumber"),
                document.getString("AttendeeEmail"),
                document.getBoolean("notifChecked"),
                document.getBoolean("geoLocChecked"),
                document.getString("AttendeeProfile"),
                document.getId()
        );
    }

    private Attendee combineEventAttendee(
            Attendee profile,
            String attendeeId,
            int checkInCount,
            Boolean checkedIn
    ) {
        return new Attendee(
                profile != null ? profile.getName() : null,
                profile != null ? profile.getPhoneNum() : null,
                profile != null ? profile.getEmailId() : null,
                profile != null ? profile.getNotificationPref() : null,
                profile != null ? profile.getGeolocationPref() : null,
                profile != null ? profile.getProfImageURL() : null,
                checkInCount,
                checkedIn,
                attendeeId
        );
    }

    /**
     * Loads the profile image URL for an attendee.
     *
     * @param attendeeId Firestore document ID of the attendee
     * @return a Task containing the image URL, or null when no profile image is set
     */
    public Task<String> getProfileImageUrl(String attendeeId) {
        return attendeesRef
                .document(attendeeId)
                .get()
                .continueWith(task -> {
                    if (!task.isSuccessful()) {
                        Exception error = task.getException();

                        if (error != null) {
                            throw error;
                        }

                        throw new IllegalStateException(
                                "Failed to load attendee profile"
                        );
                    }

                    DocumentSnapshot document = task.getResult();

                    if (document == null || !document.exists()) {
                        return null;
                    }

                    return document.getString("AttendeeProfile");
                });
    }

    /**
     * Deletes an attendee and cleans up the attendee from joined events and Storage.
     *
     * @param attendeeId Firestore document ID of the attendee
     * @return a Task that completes after all attendee data has been removed
     */
    public Task<Void> deleteAttendee(String attendeeId) {
        return attendeesRef
                .document(attendeeId)
                .get()
                .continueWithTask(task -> {
                    if (!task.isSuccessful()) {
                        Exception error = task.getException();

                        if (error != null) {
                            throw error;
                        }

                        throw new IllegalStateException(
                                "Failed to load attendee before deletion"
                        );
                    }

                    DocumentSnapshot document = task.getResult();
                    List<Task<Void>> eventCleanupTasks = new ArrayList<>();

                    if (document != null && document.exists()) {
                        Object signedInEventsValue =
                                document.get("signedInEvents");

                        if (signedInEventsValue instanceof List<?>) {
                            for (Object eventValue : (List<?>) signedInEventsValue) {
                                if (eventValue instanceof String) {
                                    String eventId = (String) eventValue;
                                    eventCleanupTasks.add(
                                            db.collection("events")
                                                    .document(eventId)
                                                    .collection("attendees")
                                                    .document(attendeeId)
                                                    .delete()
                                    );
                                }
                            }
                        }
                    }

                    String profileImageUrl =
                            document != null ? document.getString("AttendeeProfile") : null;
                    eventCleanupTasks.add(
                            deleteProfileImage(attendeeId, profileImageUrl)
                    );

                    return Tasks.whenAll(eventCleanupTasks);
                })
                .onSuccessTask(unused ->
                        attendeesRef.document(attendeeId).delete()
                );
    }

    /**
     * Deletes a manually uploaded attendee profile image when one exists.
     */
    private Task<Void> deleteProfileImage(
            String attendeeId,
            String profileImageUrl
    ) {
        StorageReference profileImageRef = null;

        if (profileImageUrl != null && !profileImageUrl.isEmpty()) {
            try {
                // Prefer the exact Firebase Storage object referenced by Firestore.
                profileImageRef = storage.getReferenceFromUrl(profileImageUrl);
            } catch (IllegalArgumentException ignored) {
                // Generated/external avatars are not Firebase Storage URLs.
            }
        }

        if (profileImageRef == null) {
            // Fallback also cleans up any orphaned image at the normal profile path.
            profileImageRef = storage
                    .getReference()
                    .child("attendeeProfileImages/" + attendeeId + ".jpg");
        }

        return ignoreMissingStorageObject(profileImageRef);
    }

    private Task<Void> ignoreMissingStorageObject(StorageReference reference) {
        return reference
                .delete()
                .continueWithTask(task -> {
                    if (task.isSuccessful()) {
                        return Tasks.forResult(null);
                    }

                    Exception error = task.getException();

                    if (error instanceof StorageException &&
                            ((StorageException) error).getErrorCode() ==
                                    StorageException.ERROR_OBJECT_NOT_FOUND) {
                        return Tasks.forResult(null);
                    }

                    if (error != null) {
                        throw error;
                    }

                    throw new IllegalStateException(
                            "Failed to delete attendee profile image"
                    );
                });
    }
}
