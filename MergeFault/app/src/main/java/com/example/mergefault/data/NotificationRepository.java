package com.example.mergefault.data;

import com.google.android.gms.tasks.Task;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;

import java.util.ArrayList;
import java.util.List;

/**
 * Provides access to attendee notification history stored in Firestore.
 */
public class NotificationRepository {

    private final FirebaseFirestore db;

    public NotificationRepository() {
        db = FirebaseFirestore.getInstance();
    }

    /**
     * Loads notifications stored for a specific FCM device token.
     *
     * @param token FCM device token whose notification history should be loaded
     * @return task containing the stored notification records
     */
    public Task<List<StoredNotification>> getNotifications(String token) {
        return db
                .collection("notifications")
                .document(token)
                .collection("allnotifications")
                .get()
                .continueWith(task -> {
                    if (!task.isSuccessful()) {
                        Exception error = task.getException();

                        if (error != null) {
                            throw error;
                        }

                        throw new IllegalStateException(
                                "Failed to load notifications"
                        );
                    }

                    List<StoredNotification> notifications =
                            new ArrayList<>();

                    for (DocumentSnapshot document :
                            task.getResult().getDocuments()) {
                        notifications.add(
                                new StoredNotification(
                                        document.getString("title"),
                                        document.getString("message")
                                )
                        );
                    }

                    return notifications;
                });
    }

    /**
     * Immutable notification record returned to the UI layer.
     */
    public static class StoredNotification {
        private final String title;
        private final String message;

        public StoredNotification(String title, String message) {
            this.title = title;
            this.message = message;
        }

        public String getTitle() {
            return title;
        }

        public String getMessage() {
            return message;
        }
    }
}
