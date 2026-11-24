package com.example.mergefault;

import android.annotation.SuppressLint;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.pm.PackageManager;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.core.app.ActivityCompat;
import androidx.core.app.NotificationManagerCompat;

import com.example.mergefault.data.NotificationRepository;
import com.example.mergefault.data.AuthRepository;
import com.example.mergefault.data.PushRegistrationRepository;
import com.google.firebase.messaging.FirebaseMessagingService;
import com.google.firebase.messaging.RemoteMessage;


/**
 * Service class responsible for handling push notifications received from Firebase Cloud Messaging (FCM).
 * This class extends FirebaseMessagingService to handle incoming messages and process them accordingly.
 */
public class PushNotificationService extends FirebaseMessagingService {
    /**
     * FCM may rotate the token at any time. If anonymous Auth is not ready,
     * MainActivity registers the latest token when the session starts.
     */
    @Override
    public void onNewToken(@NonNull String token) {
        super.onNewToken(token);
        if (new AuthRepository().getCurrentUserId() == null) {
            Log.d("PushRegistration", "Deferring token registration until Auth");
            return;
        }
        new PushRegistrationRepository().registerToken(token)
                .addOnFailureListener(error ->
                        Log.w("PushRegistration", "Token refresh upload failed", error));
    }

    /**
     * Called when a message is received from Firebase Cloud Messaging (FCM).
     * Processes the received message and displays a notification to the user.
     *
     * @param message The message received from FCM.
     */
    @SuppressLint("NewApi")
    @Override
    public void onMessageReceived(@NonNull RemoteMessage message) {
        super.onMessageReceived(message);

        RemoteMessage.Notification payload = message.getNotification();
        String title = payload != null ? payload.getTitle() : message.getData().get("title");
        String text = payload != null ? payload.getBody() : message.getData().get("body");
        if (title == null && text == null) {
            Log.w("Notifications", "Received FCM message without display content");
            return;
        }
        if (title == null) {
            title = "Notification";
        }
        if (text == null) {
            text = "";
        }

        // Persist using the Firebase UID even if notification permission is off.
        new NotificationRepository().addNotificationUpdate(title, text)
                .addOnFailureListener(error ->
                        Log.e("Notifications", "Failed to store notification", error)
                );

        String channelId = "MESSAGE";
        NotificationChannel channel = new NotificationChannel(
                channelId, "Message Notification",
                NotificationManager.IMPORTANCE_HIGH);
        getSystemService(NotificationManager.class).createNotificationChannel(channel);
        Notification.Builder notification = new Notification.Builder(this, channelId)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle(title)
                .setContentText(text)
                .setAutoCancel(true);

        if (ActivityCompat.checkSelfPermission(this,
                android.Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            Log.w("Notifications", "Notification display permission not granted");
            return;
        }
        NotificationManagerCompat.from(this).notify(1, notification.build());
    }
}
