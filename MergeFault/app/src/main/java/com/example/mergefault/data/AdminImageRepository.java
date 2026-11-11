package com.example.mergefault.data;

import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.firestore.CollectionReference;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.QueryDocumentSnapshot;
import com.google.firebase.storage.FirebaseStorage;
import com.google.firebase.storage.StorageException;
import com.google.firebase.storage.StorageReference;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Provides admin access to attendee profile images and event posters.
 */
public class AdminImageRepository {

    @FunctionalInterface
    public interface Subscription {
        void remove();
    }

    public interface ImagesListener {
        void onImagesChanged(List<String[]> images);

        void onError(Exception error);
    }

    private final CollectionReference attendeesRef;
    private final CollectionReference eventsRef;
    private final FirebaseStorage storage;

    public AdminImageRepository() {
        FirebaseFirestore db = FirebaseFirestore.getInstance();
        attendeesRef = db.collection("attendees");
        eventsRef = db.collection("events");
        storage = FirebaseStorage.getInstance();
    }

    /**
     * Listens for attendee profile images and event posters in realtime.
     */
    public Subscription listenToImages(ImagesListener listener) {
        Object stateLock = new Object();
        Map<String, String[]> attendeeImages = new LinkedHashMap<>();
        Map<String, String[]> eventImages = new LinkedHashMap<>();
        boolean[] attendeeLoaded = {false};
        boolean[] eventLoaded = {false};

        Runnable publishImages = () -> {
            List<String[]> images;

            synchronized (stateLock) {
                if (!attendeeLoaded[0] || !eventLoaded[0]) {
                    return;
                }

                images = new ArrayList<>(
                        attendeeImages.size() + eventImages.size()
                );
                images.addAll(attendeeImages.values());
                images.addAll(eventImages.values());
            }

            listener.onImagesChanged(images);
        };

        ListenerRegistration attendeeRegistration =
                attendeesRef.addSnapshotListener((snapshot, error) -> {
                    if (error != null) {
                        listener.onError(error);
                        return;
                    }

                    synchronized (stateLock) {
                        attendeeImages.clear();

                        if (snapshot != null) {
                            for (QueryDocumentSnapshot document : snapshot) {
                                String imageUrl =
                                        document.getString("AttendeeProfile");

                                if (imageUrl != null) {
                                    attendeeImages.put(
                                            document.getId(),
                                            new String[]{
                                                    imageUrl,
                                                    "AttendeeProfile",
                                                    document.getId()
                                            }
                                    );
                                }
                            }
                        }

                        attendeeLoaded[0] = true;
                    }

                    publishImages.run();
                });

        ListenerRegistration eventRegistration =
                eventsRef.addSnapshotListener((snapshot, error) -> {
                    if (error != null) {
                        listener.onError(error);
                        return;
                    }

                    synchronized (stateLock) {
                        eventImages.clear();

                        if (snapshot != null) {
                            for (QueryDocumentSnapshot document : snapshot) {
                                String imageUrl =
                                        document.getString("EventPoster");

                                if (imageUrl != null) {
                                    eventImages.put(
                                            document.getId(),
                                            new String[]{
                                                    imageUrl,
                                                    "EventPoster",
                                                    document.getId()
                                            }
                                    );
                                }
                            }
                        }

                        eventLoaded[0] = true;
                    }

                    publishImages.run();
                });

        return () -> {
            attendeeRegistration.remove();
            eventRegistration.remove();
        };
    }

    /**
     * Deletes an image from Storage when applicable and clears its Firestore URL.
     */
    public Task<Void> deleteImage(
            String imageUrl,
            String imageType,
            String documentId
    ) {
        boolean attendeeProfile =
                "AttendeeProfile".equals(imageType);

        DocumentReference documentReference = attendeeProfile
                ? attendeesRef.document(documentId)
                : eventsRef.document(documentId);

        String fieldName = attendeeProfile
                ? "AttendeeProfile"
                : "EventPoster";

        String fallbackPath = attendeeProfile
                ? "attendeeProfileImages/" + documentId + ".jpg"
                : "eventPosters/" + documentId + ".jpg";

        return deleteStorageImage(imageUrl, fallbackPath)
                .onSuccessTask(unused ->
                        documentReference.update(fieldName, null)
                );
    }

    /**
     * Deletes the exact Storage object referenced by a Firebase URL when possible.
     * External/generated URLs fall back to the application's normal storage path.
     */
    private Task<Void> deleteStorageImage(
            String imageUrl,
            String fallbackPath
    ) {
        StorageReference imageReference = null;

        if (imageUrl != null && !imageUrl.isEmpty()) {
            try {
                imageReference = storage.getReferenceFromUrl(imageUrl);
            } catch (IllegalArgumentException ignored) {
                // External/generated images are not Firebase Storage URLs.
            }
        }

        if (imageReference == null) {
            imageReference = storage
                    .getReference()
                    .child(fallbackPath);
        }

        return ignoreMissingStorageObject(imageReference);
    }

    private Task<Void> ignoreMissingStorageObject(
            StorageReference reference
    ) {
        return reference.delete()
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
                            "Failed to delete image from Storage"
                    );
                });
    }
}
