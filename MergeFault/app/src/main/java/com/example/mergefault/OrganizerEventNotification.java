package com.example.mergefault;

import android.content.Intent;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.widget.EditText;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import com.example.mergefault.data.EventRepository;

/**
 * Activity responsible for sending notifications to participants of an event.
 *
 * The activity creates a notification request through EventRepository.
 * A backend Cloud Function then loads the event name and sends the actual
 * Firebase Cloud Messaging notification.
 */
public class OrganizerEventNotification extends AppCompatActivity {

    private EventRepository eventRepository;
    private TextView setText;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.organizer_event_notification);

        Intent receiverIntent = getIntent();

        String eventId =
                receiverIntent.getStringExtra("EventId");

        String organizerId =
                receiverIntent.getStringExtra("OrganizerID");

        eventRepository = new EventRepository();

        setText = findViewById(R.id.setText);
        setText.setVisibility(View.INVISIBLE);

        findViewById(R.id.sendButton)
                .setOnClickListener(v -> {
                    EditText msgInput =
                            findViewById(R.id.eventEditText);

                    String message =
                            msgInput
                                    .getText()
                                    .toString()
                                    .trim();

                    if (message.isEmpty()) {
                        setText.setVisibility(View.VISIBLE);
                        setText.setText(
                                "Please enter all required fields."
                        );

                        return;
                    }

                    sendNotification(
                            message,
                            eventId,
                            msgInput
                    );
                });

        findViewById(R.id.cancelButton)
                .setOnClickListener(v -> {
                    Intent intent =
                            new Intent(
                                    OrganizerEventNotification.this,
                                    OrganizerEventOptions.class
                            );

                    intent.putExtra(
                            "EventId",
                            eventId
                    );

                    intent.putExtra(
                            "OrganizerID",
                            organizerId
                    );

                    startActivity(intent);
                    finish();
                });
    }

    /**
     * Creates a notification request under the event.
     *
     * The backend Cloud Function loads the event name and sends the actual
     * FCM notification.
     *
     * @param message  notification body entered by the organizer
     * @param eventId  Firestore document ID of the event
     * @param msgInput message input to clear after the request is created
     */
    public void sendNotification(
            String message,
            String eventId,
            EditText msgInput
    ) {
        eventRepository
                .createNotificationRequest(
                        eventId,
                        message
                )
                .addOnSuccessListener(documentReference -> {
                    msgInput.setText("");

                    setText.setVisibility(View.VISIBLE);
                    setText.setText(
                            "Notification sent successfully."
                    );

                    Log.d(
                            "Notification",
                            "Notification request created: "
                                    + documentReference.getId()
                    );
                })
                .addOnFailureListener(error -> {
                    setText.setVisibility(View.VISIBLE);
                    setText.setText(
                            "Failed to send notification."
                    );

                    Log.e(
                            "Notification",
                            "Failed to create notification request",
                            error
                    );
                });
    }
}