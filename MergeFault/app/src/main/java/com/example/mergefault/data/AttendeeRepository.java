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
import com.google.firebase.functions.FirebaseFunctions;
import com.google.firebase.storage.FirebaseStorage;
import com.google.firebase.storage.StorageException;
import com.google.firebase.storage.StorageReference;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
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
    private final FirebaseFunctions functions;
    private final AuthRepository authRepository;

    public AttendeeRepository() {
        db = FirebaseFirestore.getInstance();
        attendeesRef = db.collection("attendees");
        storage = FirebaseStorage.getInstance();
        functions = FirebaseFunctions.getInstance();
        authRepository = new AuthRepository();
    }


    /** The attendee profile document ID is the authenticated Firebase UID. */
    public Task<String> getOrCreateAttendeeId() {
        return authRepository.getOrCreateUserId();
    }

    /** Returns the UID if this app installation is already authenticated. */
    public String getCurrentAttendeeId() {
        return authRepository.getCurrentUserId();
    }

    /**
     * Fetches the current authenticated attendee's complete Firestore profile.
     * Returns null when the attendee has not created a profile yet.
     */
    public Task<Attendee> getCurrentProfile() {
        return authRepository.getOrCreateUserId().onSuccessTask(uid ->
                attendeesRef.document(uid).get().continueWith(task -> {
                    if (!task.isSuccessful()) {
                        Exception error = task.getException();
                        if (error != null) {
                            throw error;
                        }
                        throw new IllegalStateException("Unable to load attendee profile");
                    }
                    DocumentSnapshot doc = task.getResult();
                    return doc == null || !doc.exists() ? null : mapProfile(doc);
                }));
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
                    if (!ownerUid.equals(attendeeId)) {
                        return Tasks.forException(new SecurityException(
                                "Attendee profile ID must match Firebase Auth UID"
                        ));
                    }
                    HashMap<String, Object> data = new HashMap<>();
                    data.put("AttendeeProfile", profileImageUrl);
                    data.put("AttendeeName", name);
                    data.put("AttendeePhoneNumber", phoneNumber);
                    data.put("AttendeeEmail", email);
                    data.put("geoLocChecked", geoLocChecked);
                    data.put("notifChecked", notifChecked);

                    return attendeesRef
                            .document(attendeeId)
                            .set(data, SetOptions.merge());
                });
    }

    /**
     * Disables an existing attendee's global push preference after the Android
     * notification permission has been revoked. Does not overwrite other
     * profile fields or create a profile that doesn't exist.
     */
    public Task<Void> disablePushForMissingSystemPermission() {
        return authRepository.getOrCreateUserId().onSuccessTask(uid ->
                attendeesRef.document(uid).update("notifChecked", false));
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

                    List<Attendee> attendees = new ArrayList<>();
                    int checkInCount = 0;

                    if (value != null) {
                        for (QueryDocumentSnapshot eventAttendee : value) {
                            Long checkInCountValue =
                                    eventAttendee.getLong("CheckedInCount");
                            int attendeeCheckInCount =
                                    checkInCountValue != null
                                            ? checkInCountValue.intValue()
                                            : 0;

                            attendees.add(
                                    new Attendee(
                                            eventAttendee.getString(
                                                    "AttendeeName"
                                            ),
                                            null,
                                            null,
                                            null,
                                            null,
                                            eventAttendee.getString(
                                                    "AttendeeProfile"
                                            ),
                                            attendeeCheckInCount,
                                            Boolean.TRUE.equals(
                                                    eventAttendee.getBoolean(
                                                            "CheckedIn"
                                                    )
                                            ),
                                            eventAttendee.getId()
                                    )
                            );

                            checkInCount += attendeeCheckInCount;
                        }
                    }

                    listener.onAttendeesChanged(
                            attendees,
                            checkInCount,
                            attendees.size()
                    );
                });

        return () -> {
            active.set(false);
            eventRegistration.remove();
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
     * Deletes an attendee profile through the trusted backend.
     *
     * The callable function verifies ownership, removes event memberships,
     * deletes the uploaded profile image, and finally deletes the profile.
     *
     * @return a Task that completes after backend cleanup finishes
     */
    public Task<Void> deleteAttendee() {
        return deleteAttendeeInternal(null, false);
    }

    /**
     * Debug-only admin deletion path used by the local portfolio demo.
     *
     * The backend accepts this override only while running against the local
     * Firestore emulator. Production Firebase rejects it.
     */
    public Task<Void> deleteAttendeeForAdminDebug(String attendeeId) {
        return deleteAttendeeInternal(attendeeId, true);
    }

    private Task<Void> deleteAttendeeInternal(
            String attendeeId,
            boolean debugAdminOverride
    ) {
        return authRepository
                .getOrCreateUserId()
                .onSuccessTask(unused -> {
                    HashMap<String, Object> data = new HashMap<>();
                    if (debugAdminOverride) {
                        data.put("attendeeId", attendeeId);
                        data.put("debugAdminOverride", true);
                    }

                    return functions
                            .getHttpsCallable("deleteAttendee")
                            .call(data);
                })
                .continueWith(task -> {
                    if (!task.isSuccessful()) {
                        Exception error = task.getException();

                        if (error != null) {
                            throw error;
                        }

                        throw new IllegalStateException(
                                "Failed to delete attendee profile"
                        );
                    }

                    return null;
                });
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
