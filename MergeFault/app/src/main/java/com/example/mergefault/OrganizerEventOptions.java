package com.example.mergefault;

import android.content.Intent;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.example.mergefault.data.EventRepository;
import com.squareup.picasso.Picasso;


/**
 * This activity shows the selected event with more options to be done to this event
 * The organizer can choose to view the attendee list, see/edit the event details, send notifications, view check-in map or share the qr codes
 */
public class OrganizerEventOptions extends AppCompatActivity {
    private String eventId;
    private ImageView homeButton;
    private Button attendeeListButton;
    private Button eventDetailsButton;
    private Button sendNotificationsButton;
    private Button cancelButton;
    private Button mapButton;
    private Button removeButton;
    private Button shareButton;
    private Event event;
    private ImageView eventPosterImageView;
    private EventRepository eventRepository;
    @Override
    protected void onResume() {
        super.onResume();
        // Edit Event now returns to this same Activity, so refresh its contents.
        refreshEventDetails();
    }

    private void refreshEventDetails() {
        // The map needs event details, so keep it disabled until loading finishes.
        mapButton.setEnabled(false);

        eventRepository
                .getEvent(eventId)
                .addOnSuccessListener(loadedEvent -> {
                    if (loadedEvent == null) {
                        Toast.makeText(
                                OrganizerEventOptions.this,
                                R.string.event_not_found,
                                Toast.LENGTH_SHORT
                        ).show();
                        return;
                    }

                    event = loadedEvent;

                    if (event.getEventPoster() != null) {
                        Picasso.get()
                                .load(event.getEventPoster())
                                .into(eventPosterImageView);
                    }

                    mapButton.setEnabled(true);
                })
                .addOnFailureListener(error -> {
                    Log.e(
                            "Firestore",
                            "Failed to load event options",
                            error
                    );

                    Toast.makeText(
                            OrganizerEventOptions.this,
                            R.string.event_load_failed,
                            Toast.LENGTH_SHORT
                    ).show();
                });

    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.organizer_event_options);

        // Get the necessary objects from the UI
        eventPosterImageView = findViewById(R.id.eventPosterImageView);
        attendeeListButton = findViewById(R.id.attendeeListButton);
        eventDetailsButton = findViewById(R.id.eventDetailsButton);
        sendNotificationsButton = findViewById(R.id.sendNotifButton);
        cancelButton = findViewById(R.id.cancelButton);
        mapButton = findViewById(R.id.checkinMapButton);
        removeButton = findViewById(R.id.removeEventButton);
        shareButton = findViewById(R.id.shareQR);
        homeButton = findViewById(R.id.logoImageView);
        ImageView notificationButton = findViewById(R.id.notifBellImageView);
        NotificationBellHelper.bind(notificationButton);

        // Receive eventId from the previous activity
        Intent receiverIntent = getIntent();
        eventId = receiverIntent.getStringExtra("EventId");

        eventRepository = new EventRepository();

        // Set click listener for the notification icon
        notificationButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent intent = new Intent(OrganizerEventOptions.this, AttendeeNotifications.class);
                intent.putExtra(AttendeeNotifications.EXTRA_HOME_ROLE,
                        AttendeeNotifications.ROLE_ORGANIZER);
                startActivity(intent);

            }
        });

        // Set click listener for the "Attendee List" button
        attendeeListButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                // Start OrganizerAttendeeList to go see the event's attendee list
                Intent intent = new Intent(OrganizerEventOptions.this, OrganizerAttendeeList.class);
                // Pass the selected event to the next screen.
                intent.putExtra("EventId", eventId);
                // Leave Event Options underneath Attendee List in the back stack.
                startActivity(intent);
            }
        });

        // Set click listener for the "Event Details" button
        eventDetailsButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                // Start OrganizerEditEventActivity to go edit the event details
                Intent intent = new Intent(OrganizerEventOptions.this, OrganizerEditEventActivity.class);
                // Pass the selected event to the next screen.
                intent.putExtra("EventId", eventId);
                startActivity(intent);
            }
        });

        // Set click listener for the "Send Notification" button
        sendNotificationsButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                // Start OrganizerEventNotification to send a notification
                Intent intent = new Intent(OrganizerEventOptions.this, OrganizerEventNotification.class);
                // Pass the selected event to the next screen.
                intent.putExtra("EventId", eventId);
                startActivity(intent);
            }
        });

        // Set click listener for the "View Check-In Map" button
        mapButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                // Start MapActivity to go see check-in map of the event
                Intent intent = new Intent(OrganizerEventOptions.this, MapActivity.class);
                // Passing selected event id, unique identifier for the organizer's device and placeId through intent
                intent.putExtra("placeID", event.getPlaceId());
                intent.putExtra("EventId", event.getEventID());
                intent.putExtra("eventPosterUri", event.getEventPoster().toString());
                startActivity(intent);
            }
        });

        // Set click listener for the "Share QR" button
        shareButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                // Start OrganizerShareQR to go share the events check in qr and promotion qr
                Intent intent = new Intent(OrganizerEventOptions.this, OrganizerShareQR.class);
                // Pass the selected event and return destination.
                intent.putExtra("EventId", eventId);
                intent.putExtra("ParentActivity", "OrganizerEventOptions");
                startActivity(intent);
            }
        });

        // Set click listener for the "Remove Event" button
        removeButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                removeButton.setEnabled(false);

                eventRepository.deleteEvent(eventId)
                        .addOnSuccessListener(unused -> {
                            Toast.makeText(
                                    getApplicationContext(),
                                    R.string.event_deleted_success,
                                    Toast.LENGTH_SHORT
                            ).show();

                            // Reveal the existing My Events screen after deletion.
                            Intent intent = new Intent(
                                    OrganizerEventOptions.this,
                                    OrganizerViewEventsActivity.class
                            );
                            intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                            startActivity(intent);
                            finish();
                        })
                        .addOnFailureListener(error -> {
                            removeButton.setEnabled(true);

                            Log.e(
                                    "Firestore",
                                    "Failed to delete event",
                                    error
                            );

                            Toast.makeText(
                                    getApplicationContext(),
                                    R.string.event_delete_failed,
                                    Toast.LENGTH_SHORT
                            ).show();
                        });
            }
        });

        // Set click listener for the Back button
        cancelButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                // Close Event Options and reveal the same My Events screen.
                finish();
            }
        });

        // Set click listener for the Logo
        homeButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent intent = new Intent(OrganizerEventOptions.this, OrganizerHomeActivity.class);
                intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                startActivity(intent);
                finish();
            }
        });

        // Android Back uses the normal activity stack, just like the Back button.
    }

}
