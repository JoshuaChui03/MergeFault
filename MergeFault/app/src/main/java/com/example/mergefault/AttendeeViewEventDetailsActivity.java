package com.example.mergefault;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;
import androidx.activity.OnBackPressedCallback;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.SwitchCompat;

import com.example.mergefault.data.EventRepository;
import com.google.android.gms.tasks.Task;
import com.google.firebase.messaging.FirebaseMessaging;
import com.squareup.picasso.Picasso;



/**
 * Activity for attendee sign-up for an event.
 */
public class AttendeeViewEventDetailsActivity extends AppCompatActivity {
    private String eventId;
    private EventRepository eventRepository;
    private TextView location;
    private TextView description;
    private TextView time;
    private Button withdrawButton;
    private Button cancelButton;
    private SwitchCompat notifySwitch;
    private ImageView homeButton;
    private ImageView eventPosterImageView;
    private SharedPreferences sharedPreferences;
    private ImageView notificationButton;
    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.attendee_event_details);

        // Get the necessary objects from the UI
        location = findViewById(R.id.EventDetailsLocationText);
        description = findViewById(R.id.EventDetailsDescriptionText);
        time = findViewById(R.id.EventDetailsTimeText);
        withdrawButton = findViewById(R.id.withdrawButton);
        cancelButton = findViewById(R.id.cancelButton);
        homeButton = findViewById(R.id.imageView);
        eventPosterImageView = findViewById(R.id.eventPoster);
        notifySwitch = findViewById(R.id.notifSwitch);
        notificationButton = findViewById(R.id.notifBellImageView);

        // Get the intent that started this activity
        Intent intent = getIntent();
        eventId = intent.getStringExtra("eventId");

        // Get shared preferences from device
        sharedPreferences = getSharedPreferences("UserProfile", Context.MODE_PRIVATE);

        eventRepository = new EventRepository();

        // Load only the selected event through the repository.
        eventRepository
                .getEvent(eventId)
                .addOnSuccessListener(event -> {
                    if (event == null) {
                        Toast.makeText(
                                AttendeeViewEventDetailsActivity.this,
                                "Event could not be found",
                                Toast.LENGTH_SHORT
                        ).show();
                        return;
                    }

                    location.setText(event.getLocation());
                    description.setText(event.getDescription());

                    if (event.getDateTime() != null) {
                        time.setText(event.getDateTime().getTime().toString());
                    }

                    if (event.getEventPoster() != null) {
                        Picasso.get()
                                .load(event.getEventPoster())
                                .into(eventPosterImageView);
                    }
                })
                .addOnFailureListener(error -> {
                    Log.e(
                            "Firestore",
                            "Failed to load event details",
                            error
                    );

                    Toast.makeText(
                            AttendeeViewEventDetailsActivity.this,
                            "Failed to load event",
                            Toast.LENGTH_SHORT
                    ).show();
                });

        // Set click listener for the notification icon
        notificationButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent intent = new Intent(AttendeeViewEventDetailsActivity.this, AttendeeNotifications.class);
                startActivity(intent);
            }
        });

        String notificationPreferenceKey = "notifications_" + eventId;

        // Attendees are subscribed when they sign up, so default to ON.
        notifySwitch.setChecked(
                sharedPreferences.getBoolean(notificationPreferenceKey, true)
        );

        notifySwitch.setOnClickListener(v -> {
            boolean notificationsEnabled = notifySwitch.isChecked();

            Task<Void> topicTask;

            if (notificationsEnabled) {
                topicTask = FirebaseMessaging.getInstance()
                        .subscribeToTopic(eventId);
            } else {
                topicTask = FirebaseMessaging.getInstance()
                        .unsubscribeFromTopic(eventId);
            }

            // Prevent repeated taps while Firebase updates the topic subscription.
            notifySwitch.setEnabled(false);

            topicTask.addOnCompleteListener(task -> {
                notifySwitch.setEnabled(true);

                if (task.isSuccessful()) {
                    sharedPreferences.edit()
                            .putBoolean(notificationPreferenceKey, notificationsEnabled)
                            .apply();

                    Toast.makeText(
                            AttendeeViewEventDetailsActivity.this,
                            notificationsEnabled
                                    ? "Event notifications enabled"
                                    : "Event notifications disabled",
                            Toast.LENGTH_SHORT
                    ).show();
                } else {
                    // Firebase failed, so restore the previous visual state.
                    notifySwitch.setChecked(!notificationsEnabled);

                    Toast.makeText(
                            AttendeeViewEventDetailsActivity.this,
                            "Unable to update notification preference",
                            Toast.LENGTH_SHORT
                    ).show();

                    Log.e(
                            "FCM",
                            "Failed to update topic subscription",
                            task.getException()
                    );
                }
            });
        });

        // Set click listener for the "Cancel" button
        cancelButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent intent = new Intent(AttendeeViewEventDetailsActivity.this, AttendeeSignedUpEventsActivity.class);
                startActivity(intent);
                finish();
            }
        });

        // Set what happens when the back button is pressed
        OnBackPressedCallback onBackPressedCallback = new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                Intent intent = new Intent(AttendeeViewEventDetailsActivity.this, AttendeeSignedUpEventsActivity.class);
                startActivity(intent);
                finish();
            }
        };
        AttendeeViewEventDetailsActivity.this.getOnBackPressedDispatcher().addCallback(this, onBackPressedCallback);

        // Set click listener for the "Withdraw" button
        withdrawButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String attendeeId =
                        sharedPreferences.getString("attendeeId", null);

                if (attendeeId == null) {
                    Toast.makeText(
                            getApplicationContext(),
                            "You have no profile",
                            Toast.LENGTH_SHORT
                    ).show();
                    return;
                }

                withdrawButton.setEnabled(false);

                eventRepository
                        .withdrawAttendee(eventId, attendeeId)
                        .addOnSuccessListener(unused -> {
                            FirebaseMessaging.getInstance()
                                    .unsubscribeFromTopic(eventId);

                            sharedPreferences.edit()
                                    .remove("notifications_" + eventId)
                                    .apply();

                            Toast.makeText(
                                    getApplicationContext(),
                                    "Withdrew sign up",
                                    Toast.LENGTH_SHORT
                            ).show();

                            Intent detailsIntent = new Intent(
                                    AttendeeViewEventDetailsActivity.this,
                                    AttendeeSignedUpEventsActivity.class
                            );
                            startActivity(detailsIntent);
                            finish();
                        })
                        .addOnFailureListener(error -> {
                            withdrawButton.setEnabled(true);

                            Log.e(
                                    "Firestore",
                                    "Failed to withdraw attendee from event",
                                    error
                            );

                            Toast.makeText(
                                    getApplicationContext(),
                                    "Unable to withdraw from event",
                                    Toast.LENGTH_SHORT
                            ).show();
                        });
            }
        });

        // Set click listener for the Logo
        homeButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent intent = new Intent(AttendeeViewEventDetailsActivity.this, AttendeeHomeActivity.class);
                startActivity(intent);
                finish();
            }
        });
    }
}


