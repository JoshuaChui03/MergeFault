package com.example.mergefault.data;

import android.util.Log;

import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Provides access to notification history scoped to the signed-in Firebase UID.
 * FCM device tokens are transport identifiers, not authorization identities.
 */
public class NotificationRepository {

    private final FirebaseFirestore db;
    private final AuthRepository authRepository;

    public NotificationRepository() {
        db = FirebaseFirestore.getInstance();
        authRepository = new AuthRepository();
    }

    /**
     * Loads notifications belonging to the currently authenticated user.
     *
     * @return task containing the stored notification records
     */
    public Task<List<StoredNotification>> getNotifications() {
        return authRepository.getOrCreateUserId().onSuccessTask(ownerUid ->
                db.collection("notifications")
                        .document(ownerUid)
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
                                notifications.add(new StoredNotification(
                                        document.getId(),
                                        document.getString("title"),
                                        document.getString("message"),
                                        Boolean.TRUE.equals(
                                                document.getBoolean("isRead"))
                                ));
                            }
                            return notifications;
                        })
        );
    }

    /**
     * Observes whether the signed-in user has any unread notifications.
     * The query is limited to one record; callers must remove the listener.
     */
    public Task<ListenerRegistration> listenForUnreadNotifications(
            Consumer<Boolean> onUnreadChanged
    ) {
        return authRepository.getOrCreateUserId().onSuccessTask(uid ->
                Tasks.forResult(db.collection("notifications")
                        .document(uid)
                        .collection("allnotifications")
                        .whereEqualTo("isRead", false)
                        .limit(1)
                        .addSnapshotListener((snapshot, error) -> {
                            if (error != null) {
                                Log.w("Notifications", "Unread listener failed", error);
                                return;
                            }
                            onUnreadChanged.accept(
                                    snapshot != null && !snapshot.isEmpty());
                        }))
        );
    }

    /** Marks only the displayed, unread notification IDs as read. */
    public Task<Void> markNotificationsRead(List<String> notificationIds) {
        if (notificationIds.isEmpty()) {
            return Tasks.forResult(null);
        }
        return authRepository.getOrCreateUserId().onSuccessTask(uid -> {
            List<Task<Void>> updates = new ArrayList<>();
            for (String id : notificationIds) {
                updates.add(db.collection("notifications")
                        .document(uid)
                        .collection("allnotifications")
                        .document(id)
                        .update("isRead", true));
            }
            return Tasks.whenAll(updates);
        });
    }

    /** Immutable notification record returned to the UI layer. */
    public static class StoredNotification {
        private final String id;
        private final String title;
        private final String message;
        private final boolean read;

        public StoredNotification(
                String id, String title, String message, boolean read
        ) {
            this.id = id;
            this.title = title;
            this.message = message;
            this.read = read;
        }

        public String getId() {
            return id;
        }

        public boolean isRead() {
            return read;
        }

        public String getTitle() {
            return title;
        }

        public String getMessage() {
            return message;
        }
    }
}
