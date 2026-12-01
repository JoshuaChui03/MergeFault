package com.example.mergefault;

import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.ListView;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import com.example.mergefault.data.NotificationRepository;

import java.util.ArrayList;
import java.util.List;

/**
 * Activity for displaying notifications to the attendee.
 */
public class AttendeeNotifications extends AppCompatActivity {

    private ListView notificationsListView;
    private TextView notificationsSetText;
    private Button cancelButton;
    private ArrayAdapter<String> adapter;
    private NotificationRepository notificationRepository;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.organizer_my_events);

        notificationsListView = findViewById(R.id.myEventListView);
        notificationsSetText = findViewById(R.id.reuseText);
        cancelButton = findViewById(R.id.cancelButton);
        notificationsSetText.setText("Notifications");

        adapter = new ArrayAdapter<>(
                this,
                android.R.layout.simple_list_item_1,
                new ArrayList<>()
        );
        notificationsListView.setAdapter(adapter);

        notificationRepository = new NotificationRepository();
        loadNotifications();

        cancelButton.setOnClickListener(v -> finish());
    }

    /** Loads the authenticated user's saved notifications through the repository. */
    private void loadNotifications() {
        notificationRepository.getNotifications()
                .addOnSuccessListener(this::showNotifications)
                .addOnFailureListener(error ->
                        Log.e("Notifications", "Failed to load notifications", error)
                );
    }

    /**
     * Converts repository notification records into the strings displayed by the list.
     */
    private void showNotifications(
            List<NotificationRepository.StoredNotification> notifications
    ) {
        List<String> displayNotifications = new ArrayList<>();
        List<String> unreadIds = new ArrayList<>();

        for (NotificationRepository.StoredNotification notification : notifications) {
            displayNotifications.add(
                    notification.getTitle()
                            + ": "
                            + notification.getMessage()
            );
            if (!notification.isRead()) {
                unreadIds.add(notification.getId());
            }
        }

        adapter.clear();
        adapter.addAll(displayNotifications);
        adapter.notifyDataSetChanged();

        // Mark only the notifications actually loaded into the inbox as read.
        // A message arriving afterward stays unread until the inbox is opened again.
        if (!unreadIds.isEmpty()) {
            notificationRepository.markNotificationsRead(unreadIds)
                    .addOnFailureListener(error ->
                            Log.e("Notifications", "Failed to mark inbox read", error));
        }
    }
}
