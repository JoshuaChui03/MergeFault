package com.example.mergefault;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.example.mergefault.data.AuthRepository;
import com.example.mergefault.data.NotificationRepository;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.firestore.CollectionReference;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/** Exercises the authenticated, UID-scoped notification repository. */
public class NotificationRepositoryTest {

    private static final long TIMEOUT_SECONDS = 10;
    private NotificationRepository repository;
    private CollectionReference notificationsRef;
    private final List<DocumentReference> createdDocuments = new ArrayList<>();

    @Before
    public void setup() throws Exception {
        String ownerUid = Tasks.await(
                new AuthRepository().getOrCreateUserId(),
                TIMEOUT_SECONDS, TimeUnit.SECONDS
        );
        notificationsRef = FirebaseFirestore.getInstance()
                .collection("notifications")
                .document(ownerUid)
                .collection("allnotifications");
        repository = new NotificationRepository();
    }

    @Test
    public void testLoadsFromSignedInUsersCollection()
            throws Exception {
        DocumentReference notificationRef = notificationsRef.document();
        java.util.Map<String, Object> data = new java.util.HashMap<>();
        data.put("title", "Test Title");
        data.put("message", "Test Message");
        data.put("isRead", false);
        Tasks.await(notificationRef.set(data), TIMEOUT_SECONDS,
                TimeUnit.SECONDS);
        createdDocuments.add(notificationRef);

        assertEquals(notificationsRef.getPath(),
                notificationRef.getParent().getPath());
        DocumentSnapshot notification = Tasks.await(
                notificationRef.get(), TIMEOUT_SECONDS, TimeUnit.SECONDS
        );
        assertEquals("Test Title", notification.getString("title"));
        assertEquals("Test Message", notification.getString("message"));
        assertEquals(false, notification.getBoolean("isRead"));
    }

    @Test
    public void testGetNotifications_includesNewNotification() throws Exception {
        DocumentReference notificationRef = notificationsRef.document();
        java.util.Map<String, Object> data = new java.util.HashMap<>();
        data.put("title", "Recent Title");
        data.put("message", "Recent Message");
        Tasks.await(notificationRef.set(data), TIMEOUT_SECONDS,
                TimeUnit.SECONDS);
        createdDocuments.add(notificationRef);

        List<NotificationRepository.StoredNotification> results = Tasks.await(
                repository.getNotifications(), TIMEOUT_SECONDS, TimeUnit.SECONDS
        );
        assertTrue(results.stream().anyMatch(notification ->
                "Recent Title".equals(notification.getTitle()) &&
                        "Recent Message".equals(notification.getMessage())));
    }

    @Test
    public void testMarkNotificationsReadUpdatesFirestore() throws Exception {
        DocumentReference notificationRef = notificationsRef.document();
        java.util.Map<String, Object> data = new java.util.HashMap<>();
        data.put("title", "Unread Item");
        data.put("message", "Mark this as read");
        data.put("isRead", false);
        Tasks.await(notificationRef.set(data), TIMEOUT_SECONDS, TimeUnit.SECONDS);
        createdDocuments.add(notificationRef);

        List<NotificationRepository.StoredNotification> records = Tasks.await(
                repository.getNotifications(), TIMEOUT_SECONDS, TimeUnit.SECONDS);
        NotificationRepository.StoredNotification unread = records.stream()
                .filter(record -> notificationRef.getId().equals(record.getId()))
                .findFirst().orElseThrow(AssertionError::new);
        assertEquals(false, unread.isRead());

        Tasks.await(repository.markNotificationsRead(
                java.util.Collections.singletonList(unread.getId())),
                TIMEOUT_SECONDS, TimeUnit.SECONDS);
        DocumentSnapshot saved = Tasks.await(notificationRef.get(),
                TIMEOUT_SECONDS, TimeUnit.SECONDS);
        assertEquals(true, saved.getBoolean("isRead"));
    }

    @After
    public void cleanup() throws Exception {
        // Instrumented tests use firebase.instrumentation.json's permissive rules.
        for (DocumentReference document : createdDocuments) {
            Tasks.await(document.delete(), TIMEOUT_SECONDS, TimeUnit.SECONDS);
        }
    }
}
