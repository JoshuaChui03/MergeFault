package com.example.mergefault.data;

import android.net.Uri;

import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.storage.FirebaseStorage;
import com.google.firebase.storage.ListResult;
import com.google.firebase.storage.StorageReference;

import java.util.ArrayList;
import java.util.List;

/**
 * Repository for event-related files stored in Firebase Storage.
 *
 * Activities use this repository instead of constructing Firebase Storage
 * paths directly.
 */
public class EventMediaRepository {

    private static final long MAX_QR_CODE_SIZE_BYTES =
            5L * 1024L * 1024L;

    private final StorageReference storageRoot;

    public EventMediaRepository() {
        storageRoot = FirebaseStorage.getInstance().getReference();
    }

    /**
     * Uploads an event poster and returns its download URL.
     */
    public Task<Uri> uploadEventPoster(
            String eventId,
            Uri imageUri
    ) {
        StorageReference posterReference =
                eventPosterReference(eventId);

        return posterReference
                .putFile(imageUri)
                .continueWithTask(task -> {
                    if (!task.isSuccessful()) {
                        throw task.getException();
                    }

                    return posterReference.getDownloadUrl();
                });
    }

    /**
     * Deletes the poster belonging to an event.
     */
    public Task<Void> deleteEventPoster(String eventId) {
        return eventPosterReference(eventId).delete();
    }

    /**
     * Uploads both QR codes belonging to an event.
     */
    public Task<Void> uploadEventQrCodes(
            String eventId,
            Uri checkInQrUri,
            Uri promotionQrUri
    ) {
        Task<?> checkInUpload =
                checkInQrReference(eventId).putFile(checkInQrUri);

        Task<?> promotionUpload =
                promotionQrReference(eventId).putFile(promotionQrUri);

        return Tasks.whenAll(
                checkInUpload,
                promotionUpload
        );
    }

    /**
     * Downloads the check-in QR image.
     */
    public Task<byte[]> getCheckInQrBytes(String eventId) {
        return checkInQrReference(eventId)
                .getBytes(MAX_QR_CODE_SIZE_BYTES);
    }

    /**
     * Downloads the promotional QR image.
     */
    public Task<byte[]> getPromotionQrBytes(String eventId) {
        return promotionQrReference(eventId)
                .getBytes(MAX_QR_CODE_SIZE_BYTES);
    }

    /**
     * Lists event IDs that still have reusable check-in QR images.
     */
    public Task<List<String>> listCheckInQrEventIds() {
        return checkInQrDirectory()
                .listAll()
                .continueWith(task -> {
                    if (!task.isSuccessful()) {
                        throw task.getException();
                    }

                    ListResult result = task.getResult();
                    List<String> eventIds = new ArrayList<>();

                    for (StorageReference item : result.getItems()) {
                        String fileName = item.getName();
                        int extensionIndex = fileName.lastIndexOf('.');

                        if (extensionIndex > 0) {
                            eventIds.add(
                                    fileName.substring(
                                            0,
                                            extensionIndex
                                    )
                            );
                        }
                    }

                    return eventIds;
                });
    }

    /**
     * Reference to an event's poster.
     */
    private StorageReference eventPosterReference(String eventId) {
        return storageRoot.child(
                "eventPosters/" + eventId + ".jpg"
        );
    }

    /**
     * Reference to the folder containing check-in QR codes.
     */
    private StorageReference checkInQrDirectory() {
        return storageRoot
                .child("QRCodes")
                .child("CheckIn");
    }

    /**
     * Reference to an event's check-in QR code.
     */
    private StorageReference checkInQrReference(String eventId) {
        return checkInQrDirectory()
                .child(eventId + ".png");
    }

    /**
     * Reference to an event's promotional QR code.
     */
    private StorageReference promotionQrReference(String eventId) {
        return storageRoot
                .child("QRCodes")
                .child("Promotion")
                .child(eventId + ".png");
    }
}