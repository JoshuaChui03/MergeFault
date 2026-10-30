package com.example.mergefault.data;

import android.net.Uri;

import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.firestore.CollectionReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.SetOptions;
import com.google.firebase.storage.FirebaseStorage;
import com.google.firebase.storage.StorageException;
import com.google.firebase.storage.StorageReference;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

/**
 * Provides shared access to attendee data stored in Firestore.
 */
public class AttendeeRepository {

    private final FirebaseFirestore db;
    private final CollectionReference attendeesRef;
    private final FirebaseStorage storage;

    public AttendeeRepository() {
        db = FirebaseFirestore.getInstance();
        attendeesRef = db.collection("attendees");
        storage = FirebaseStorage.getInstance();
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
