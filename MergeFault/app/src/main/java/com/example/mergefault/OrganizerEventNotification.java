package com.example.mergefault;

import android.content.Intent;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.widget.EditText;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import com.google.android.gms.tasks.OnCompleteListener;
import com.google.android.gms.tasks.Task;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;

import java.util.HashMap;

/**
 * Activity class responsible for sending notifications to participants of an event.
 * It retrieves necessary event details and sends a notification to the specified event topic on FCM.
 */
public class OrganizerEventNotification extends AppCompatActivity {
    private FirebaseFirestore db;
    private String eventName;
    private TextView setText;
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.organizer_event_notification);
        Intent receiverIntent = getIntent();
        String eventID = receiverIntent.getStringExtra("EventId");
        String organizerID = receiverIntent.getStringExtra("OrganizerID");

        setText = findViewById(R.id.setText);
        setText.setVisibility(View.INVISIBLE);

        db = FirebaseFirestore.getInstance();
        DocumentReference eventRef = db.collection("events").document(eventID);

        eventRef.get().addOnCompleteListener(new OnCompleteListener<DocumentSnapshot>() {
            @Override
            public void onComplete(@NonNull Task<DocumentSnapshot> task) {
                if (!task.isSuccessful()) {
                    Log.d("EventName", "Error getting document: " + task.getException());
                    return;
                }
                DocumentSnapshot doc = task.getResult();
                if (doc.exists()) {
                    eventName = doc.getString("EventName");

                } else {
                    Log.d("EventName", "Document does not exist");
                }
            }
        });



        findViewById(R.id.sendButton).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                EditText msgInput = findViewById(R.id.eventEditText);
                String message = msgInput.getText().toString().trim();

                boolean valid = false;
                if (!message.isEmpty()) {
                    sendNotification(message, eventName, eventID);
                    msgInput.setText("");
                    valid = true;

                }
                if (!valid){
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            setText.setVisibility(View.VISIBLE);
                            setText.setText("Please enter all required fields.");
                        }
                    });
                }


            }
        });
        findViewById(R.id.cancelButton).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent intent = new Intent(OrganizerEventNotification.this, OrganizerEventOptions.class);
                intent.putExtra("EventId", eventID);
                intent.putExtra("OrganizerID", organizerID);
                startActivity(intent);
                finish();

            }
        });
    }

    /**
     * Sends a notification to the participants of the event using Firebase Cloud Messaging (FCM).
     *
     * @param message The message to be sent in the notification.
     * @param title The title of the notification.
     * @param eventID The ID of the event, used to specify the topic for FCM.
     */
    public void sendNotification(String message, String title, String eventID) {
        HashMap<String, Object> notificationRequest = new HashMap<>();
        notificationRequest.put("message", message);

        db.collection("events")
                .document(eventID)
                .collection("notificationRequests")
                .add(notificationRequest)
                .addOnSuccessListener(documentReference -> {
                    setText.setVisibility(View.VISIBLE);
                    setText.setText("Notification sent successfully.");

                    Log.d(
                            "Notification",
                            "Notification request created: "
                                    + documentReference.getId()
                    );
                })
                .addOnFailureListener(e -> {
                    setText.setVisibility(View.VISIBLE);
                    setText.setText("Failed to send notification.");

                    Log.e(
                            "Notification",
                            "Failed to create notification request",
                            e
                    );
                });
    }


}