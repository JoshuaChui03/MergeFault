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
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import com.google.android.gms.tasks.OnCompleteListener;
import com.google.android.gms.tasks.Task;
import com.google.firebase.messaging.FirebaseMessaging;
import com.example.mergefault.data.AttendeeRepository;
import com.example.mergefault.data.EventRepository;
import com.squareup.picasso.Picasso;

import java.util.Date;
import java.util.Objects;


/**
 * Activity for attendee sign-up for an event.
 */
public class AttendeeSignUpActivity extends AppCompatActivity {
    private String eventId;
    private String parentActivity;
    private AttendeeRepository attendeeRepository;
    private EventRepository eventRepository;
    private TextView location;
    private TextView description;
    private TextView time;
    private Button signUpButton;
    private Button cancelButton;
    private ImageView homeButton;
    private ImageView profileImageView;
    private ImageView eventPoster;
    private SharedPreferences sharedPreferences;
    private ImageView notificationButton;
    /**
     * @see AttendeeBrowsePostedEventsActivity
     * this Activity displays event details and a button that signs up attendees to the event
     */
    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.attendee_signup_for_event);

        // Get the necessary objects from the UI
        location = findViewById(R.id.LocationText);
        description = findViewById(R.id.DescriptionText);
        time = findViewById(R.id.TimeText);
        signUpButton = findViewById(R.id.withdrawButton);
        cancelButton = findViewById(R.id.cancelButton);
        homeButton = findViewById(R.id.imageView);
        profileImageView = findViewById(R.id.ProfilePicture);
        eventPoster = findViewById(R.id.eventPoster);
        notificationButton = findViewById(R.id.notifBellImageView);

        // Receive eventId and parentActivity from the previous activity
        Intent intent = getIntent();
        eventId = intent.getStringExtra("eventId");
        parentActivity = intent.getStringExtra("parentActivity");

        // Get shared preferences from device
        sharedPreferences = getSharedPreferences("UserProfile", Context.MODE_PRIVATE);

        attendeeRepository = new AttendeeRepository();
        eventRepository = new EventRepository();

        // Loads profile image
        loadProfileImage();

        // Load the selected event through the shared event repository.
        eventRepository.getEvent(eventId)
                .addOnSuccessListener(event -> {
                    if (event == null) {
                        Toast.makeText(
                                getApplicationContext(),
                                "No event detected",
                                Toast.LENGTH_SHORT
                        ).show();

                        Intent homeIntent = new Intent(
                                AttendeeSignUpActivity.this,
                                AttendeeHomeActivity.class
                        );
                        startActivity(homeIntent);
                        finish();
                        return;
                    }

                    if (event.getDateTime() == null) {
                        Log.w(
                                "Firestore",
                                "Event has no DateTime: " + eventId
                        );
                        return;
                    }

                    Date currentTime = new Date();

                    if (currentTime.before(event.getDateTime().getTime())) {
                        location.setText(event.getLocation());
                        description.setText(event.getDescription());
                        time.setText(event.getDateTime().getTime().toString());

                        if (event.getEventPoster() != null) {
                            Picasso.get()
                                    .load(event.getEventPoster())
                                    .into(eventPoster);
                        }
                    } else {
                        eventRepository.deleteEvent(eventId)
                                .addOnFailureListener(error ->
                                        Log.e(
                                                "Firestore",
                                                "Failed to delete expired event",
                                                error
                                        )
                                );
                    }
                })
                .addOnFailureListener(error ->
                        Log.e(
                                "Firestore",
                                "Failed to load event",
                                error
                        )
                );

        // Set click listener for the "Cancel" button
        cancelButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (Objects.equals(parentActivity, "AttendeeHome")) {
                    Intent intent = new Intent(AttendeeSignUpActivity.this, AttendeeHomeActivity.class);
                    startActivity(intent);
                    finish();
                } else {
                    switchActivities();
                }
            }
        });

        // Set what happens when the back button is pressed
        OnBackPressedCallback onBackPressedCallback = new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (Objects.equals(parentActivity, "AttendeeHome")) {
                    Intent intent = new Intent(AttendeeSignUpActivity.this, AttendeeHomeActivity.class);
                    startActivity(intent);
                    finish();
                } else {
                    switchActivities();
                }
            }
        };
        AttendeeSignUpActivity.this.getOnBackPressedDispatcher().addCallback(this, onBackPressedCallback);

        // Set click listener for the Logo
        homeButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent intent = new Intent(AttendeeSignUpActivity.this, AttendeeHomeActivity.class);
                startActivity(intent);
                finish();
            }
        });

        // Set click listener for the notification icon
        notificationButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent intent = new Intent(AttendeeSignUpActivity.this, AttendeeNotifications.class);
                startActivity(intent);

            }
        });

        // Set click listener for the "Sign Up" button
        signUpButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                AddAttendee();
            }
        });

        // Set click listener for the profile icon
        profileImageView.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent intent = new Intent(AttendeeSignUpActivity.this, AttendeeEditProfileActivity.class);
                editProfileLauncher.launch(intent);
            }
        });
    }

    private final ActivityResultLauncher<Intent> editProfileLauncher =
            registerForActivityResult(
                    new ActivityResultContracts.StartActivityForResult(),
                    result -> {
                        if (result.getResultCode() == RESULT_OK) {
                            loadProfileImage();
                        }
                    }
            );

    /**
     * Adds attendee and their information to the event upon signup button click with a unique ID
     */
    public void AddAttendee() {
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

        signUpButton.setEnabled(false);

        eventRepository
                .signUpAttendee(eventId, attendeeId)
                .addOnSuccessListener(result -> {
                    signUpButton.setEnabled(true);

                    if (result == EventRepository.SignUpResult.SIGNED_UP) {
                        SubscribeAttendee();
                        SendNotificationToOrganizer();

                        Toast.makeText(
                                getApplicationContext(),
                                "Signed up successfully!",
                                Toast.LENGTH_SHORT
                        ).show();
                    } else {
                        Toast.makeText(
                                getApplicationContext(),
                                "Already signed up.",
                                Toast.LENGTH_SHORT
                        ).show();
                    }

                    switchActivities();
                })
                .addOnFailureListener(error -> {
                    signUpButton.setEnabled(true);

                    Log.e(
                            "Firestore",
                            "Failed to sign attendee up for event",
                            error
                    );

                    Toast.makeText(
                            getApplicationContext(),
                            "Unable to sign up for event",
                            Toast.LENGTH_SHORT
                    ).show();
                });
    }

    /**
     * Subscribes the attendee to the event's topic for receiving notifications related to the event.
     * This method subscribes the attendee to a specific topic on Firebase Cloud Messaging (FCM)
     * to receive notifications about the event.
     */
    public void SubscribeAttendee(){
        FirebaseMessaging.getInstance().subscribeToTopic(eventId)
                .addOnCompleteListener(new OnCompleteListener<Void>() {
                    @Override
                    public void onComplete(@NonNull Task<Void> task) {
                        if (task.isSuccessful()) {
                            // Subscription successful
                            Log.d("Subscribe","Successfully subscribed to topic: " + eventId);
                            sharedPreferences.edit()
                                    .putBoolean("notifications_" + eventId, true)
                                    .apply();
                        } else {
                            // Subscription failed
                            Log.d("Subscribe","Failed to subscribe to topic: " + eventId);
                            Exception e = task.getException();
                            if (e != null) {
                                Log.e("Subscribe", "Topic subscription failed", e);
                            }
                        }
                    }
                });
    }

    /**
     * Sends a notification to the organizer of the event upon attendee sign-up.
     * This method constructs a notification message and sends it to the organizer's device
     * using Firebase Cloud Messaging (FCM).
     */
    public void SendNotificationToOrganizer() {
        Log.w("FCM", "Client-side notification sending disabled. Use trusted backend.");
    }

    /**
     * loads the profile image from the saved user profile
     */
    private void loadProfileImage() {
        String attendeeId = sharedPreferences.getString("attendeeId", null);

        if (attendeeId == null) {
            return;
        }

        attendeeRepository
                .getProfileImageUrl(attendeeId)
                .addOnSuccessListener(imageUrl -> {
                    if (imageUrl != null && !imageUrl.isEmpty()) {
                        Picasso.get()
                                .load(imageUrl)
                                .into(profileImageView);
                    } else {
                        sharedPreferences.edit()
                                .putString("imageUri", null)
                                .apply();
                    }
                })
                .addOnFailureListener(error ->
                        Log.e(
                                "Firestore",
                                "Failed to load attendee profile image",
                                error
                        )
                );
    }

    /**
     * This switches the activity from this to AttendeeBrowsePostedEventsActivity
     */
    public void switchActivities() {
        Intent intent = new Intent(AttendeeSignUpActivity.this, AttendeeBrowsePostedEventsActivity.class);
        startActivity(intent);
        finish();
    }

}

