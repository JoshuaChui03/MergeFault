package com.example.mergefault;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.google.android.gms.tasks.Tasks;
import com.google.firebase.firestore.CollectionReference;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.QuerySnapshot;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;

public class PushNotificationServiceTest {

    private static final String EXISTING_TOKEN = "testTokenExisting";
    private static final String NEW_TOKEN = "testTokenNew";
    private static final long TIMEOUT_SECONDS = 5;

    private PushNotificationService pushNotificationService;
    private CollectionReference notificationsRef;

    @Before
    public void setup() throws Exception {
        FirebaseFirestore firestore = FirebaseFirestore.getInstance();
        notificationsRef = firestore.collection("notifications");
        pushNotificationService = new PushNotificationService();

        clearTokenData(EXISTING_TOKEN);
        clearTokenData(NEW_TOKEN);
    }

    @Test
    public void testAddNotificationUpdate_documentExists() throws Exception {
        String title = "Test Title";
        String message = "Test Message";
        DocumentReference tokenRef = notificationsRef.document(EXISTING_TOKEN);

        Map<String, Object> existingData = new HashMap<>();
        existingData.put("title", "Existing Title");
        existingData.put("message", "Existing Message");
        Tasks.await(tokenRef.set(existingData), TIMEOUT_SECONDS, TimeUnit.SECONDS);

        DocumentReference notificationRef = Tasks.await(
                pushNotificationService.addNotificationUpdate(
                        EXISTING_TOKEN,
                        title,
                        message
                ),
                TIMEOUT_SECONDS,
                TimeUnit.SECONDS
        );

        DocumentSnapshot tokenDocument = Tasks.await(
                tokenRef.get(),
                TIMEOUT_SECONDS,
                TimeUnit.SECONDS
        );
        DocumentSnapshot notificationDocument = Tasks.await(
                notificationRef.get(),
                TIMEOUT_SECONDS,
                TimeUnit.SECONDS
        );

        assertTrue(tokenDocument.exists());
        assertEquals(EXISTING_TOKEN, tokenDocument.getString("devicetoken"));
        assertEquals("Existing Title", tokenDocument.getString("title"));
        assertEquals("Existing Message", tokenDocument.getString("message"));
        assertEquals(title, notificationDocument.getString("title"));
        assertEquals(message, notificationDocument.getString("message"));
    }

    @Test
    public void testAddNotificationUpdate_documentNotExists() throws Exception {
        String title = "Test Title";
        String message = "Test Message";
        DocumentReference tokenRef = notificationsRef.document(NEW_TOKEN);

        DocumentReference notificationRef = Tasks.await(
                pushNotificationService.addNotificationUpdate(NEW_TOKEN, title, message),
                TIMEOUT_SECONDS,
                TimeUnit.SECONDS
        );

        DocumentSnapshot tokenDocument = Tasks.await(
                tokenRef.get(),
                TIMEOUT_SECONDS,
                TimeUnit.SECONDS
        );
        DocumentSnapshot notificationDocument = Tasks.await(
                notificationRef.get(),
                TIMEOUT_SECONDS,
                TimeUnit.SECONDS
        );

        assertTrue(tokenDocument.exists());
        assertEquals(NEW_TOKEN, tokenDocument.getString("devicetoken"));
        assertEquals(title, notificationDocument.getString("title"));
        assertEquals(message, notificationDocument.getString("message"));
    }

    @After
    public void cleanup() throws Exception {
        clearTokenData(EXISTING_TOKEN);
        clearTokenData(NEW_TOKEN);
    }

    private void clearTokenData(String token) throws Exception {
        DocumentReference tokenRef = notificationsRef.document(token);
        QuerySnapshot notificationDocuments = Tasks.await(
                tokenRef.collection("allnotifications").get(),
                TIMEOUT_SECONDS,
                TimeUnit.SECONDS
        );

        for (DocumentSnapshot document : notificationDocuments.getDocuments()) {
            Tasks.await(
                    document.getReference().delete(),
                    TIMEOUT_SECONDS,
                    TimeUnit.SECONDS
            );
        }

        Tasks.await(tokenRef.delete(), TIMEOUT_SECONDS, TimeUnit.SECONDS);
    }
}
