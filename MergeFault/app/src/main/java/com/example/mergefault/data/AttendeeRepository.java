package com.example.mergefault.data;

import com.google.android.gms.tasks.Task;
import com.google.firebase.firestore.CollectionReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;

/**
 * Provides shared access to attendee data stored in Firestore.
 */
public class AttendeeRepository {

    private final CollectionReference attendeesRef;

    public AttendeeRepository() {
        attendeesRef = FirebaseFirestore.getInstance()
                .collection("attendees");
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
}
