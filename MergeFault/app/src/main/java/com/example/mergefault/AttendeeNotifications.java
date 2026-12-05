package com.example.mergefault;

import android.app.AlertDialog;
import android.content.Intent;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.ListView;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import com.example.mergefault.data.NotificationRepository;

import java.util.ArrayList;
import java.util.List;

/**
 * Activity for displaying notifications to the attendee.
 */
public class AttendeeNotifications extends AppCompatActivity {

    public static final String EXTRA_HOME_ROLE = "notificationHomeRole";
    public static final String ROLE_ATTENDEE = "attendee";
    public static final String ROLE_ORGANIZER = "organizer";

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
        ImageView logo = findViewById(R.id.imageView);
        notificationsSetText.setText(R.string.notifications_title);

        adapter = new ArrayAdapter<>(
                this,
                R.layout.notification_list_item,
                android.R.id.text1,
                new ArrayList<>()
        );
        notificationsListView.setAdapter(adapter);

        // Keep the list compact, while allowing the complete message to be read.
        notificationsListView.setOnItemClickListener((parent, view, position, id) -> {
            String message = adapter.getItem(position);
            if (message != null) {
                new AlertDialog.Builder(this)
                        .setTitle(R.string.notifications_title)
                        .setMessage(message)
                        .setPositiveButton(R.string.action_done, null)
                        .show();
            }
        });

        notificationRepository = new NotificationRepository();
        loadNotifications();

        // Back returns to the screen that opened notification history.
        cancelButton.setOnClickListener(v -> finish());
        // The logo is a shortcut to the home screen of the originating role.
        logo.setOnClickListener(v -> returnToRoleHome());
    }

    private void returnToRoleHome() {
        String role = getIntent().getStringExtra(EXTRA_HOME_ROLE);
        Class<?> home = ROLE_ORGANIZER.equals(role)
                ? OrganizerHomeActivity.class
                : AttendeeHomeActivity.class;
        Intent intent = new Intent(this, home);
        // Reuse an existing home activity where possible and discard intermediate screens.
        intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        startActivity(intent);
        finish();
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
