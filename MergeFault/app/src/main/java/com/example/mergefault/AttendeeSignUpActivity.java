package com.example.mergefault;

import android.content.Intent;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import com.example.mergefault.data.AttendeeRepository;
import com.example.mergefault.data.AuthRepository;
import com.example.mergefault.data.EventRepository;
import com.google.firebase.functions.FirebaseFunctionsException;
import com.squareup.picasso.Picasso;

import java.util.Date;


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
        NotificationBellHelper.bind(notificationButton);

        // Receive eventId and parentActivity from the previous activity
        Intent intent = getIntent();
        eventId = intent.getStringExtra("eventId");
        parentActivity = intent.getStringExtra("parentActivity");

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
                                R.string.event_not_detected,
                                Toast.LENGTH_SHORT
                        ).show();

                        Intent homeIntent = new Intent(
                                AttendeeSignUpActivity.this,
                                AttendeeHomeActivity.class
                        );
                        homeIntent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP
                                | Intent.FLAG_ACTIVITY_SINGLE_TOP);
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
                        signUpButton.setEnabled(false);
                        Toast.makeText(
                                getApplicationContext(),
                                R.string.event_expired,
                                Toast.LENGTH_SHORT
                        ).show();
                    }
                })
                .addOnFailureListener(error ->
                        Log.e(
                                "Firestore",
                                "Failed to load event",
                                error
                        )
                );

        // The caller (Browse Events or QR Scanner's Home) is still underneath.
        // Cancelling signup should return there without creating a duplicate.
        cancelButton.setOnClickListener(v -> finish());

        // Set click listener for the Logo
        homeButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent intent = new Intent(AttendeeSignUpActivity.this, AttendeeHomeActivity.class);
                intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                startActivity(intent);
                finish();
            }
        });

        // Set click listener for the notification icon
        notificationButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent intent = new Intent(AttendeeSignUpActivity.this, AttendeeNotifications.class);
                intent.putExtra(AttendeeNotifications.EXTRA_HOME_ROLE,
                        AttendeeNotifications.ROLE_ATTENDEE);
                startActivity(intent);

            }
        });

        // Set click listener for the "Sign Up" button
        signUpButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                // Signing up only creates a membership; notification permission
                // is managed through the global profile preference.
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
        signUpButton.setEnabled(false);

        eventRepository
                .signUpAttendee(eventId)
                .addOnSuccessListener(result -> {
                    signUpButton.setEnabled(true);

                    if (result == EventRepository.SignUpResult.SIGNED_UP) {

                        Toast.makeText(
                                getApplicationContext(),
                                R.string.signup_success,
                                Toast.LENGTH_SHORT
                        ).show();
                    } else {
                        Toast.makeText(
                                getApplicationContext(),
                                R.string.ui_already_signed_up,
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
                            isEventFullError(error)
                                    ? R.string.signup_event_full
                                    : R.string.signup_failed,
                            Toast.LENGTH_SHORT
                    ).show();
                });
    }

    /**
     * Finds the callable error even when Tasks wraps its original cause.
     */
    private static boolean isEventFullError(Exception error) {
        Throwable cause = error;
        while (cause != null) {
            if (cause instanceof FirebaseFunctionsException) {
                FirebaseFunctionsException functionsError =
                        (FirebaseFunctionsException) cause;
                return functionsError.getCode()
                        == FirebaseFunctionsException.Code.RESOURCE_EXHAUSTED;
            }
            cause = cause.getCause();
        }
        return false;
    }

    /**
     * loads the profile image from the saved user profile
     */
    private void loadProfileImage() {
        String attendeeId = new AuthRepository().getCurrentUserId();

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
                        profileImageView.setImageResource(R.drawable.pfp);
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

    /** Return to Browse when launched from Home's QR scanner, or reveal the
     * existing Browse screen when signup began by selecting an event there. */
    public void switchActivities() {
        if ("AttendeeHome".equals(parentActivity)) {
            // Preserve the previous success destination for QR promotions.
            Intent intent = new Intent(this, AttendeeBrowsePostedEventsActivity.class);
            startActivity(intent);
        }
        finish();
    }

}

