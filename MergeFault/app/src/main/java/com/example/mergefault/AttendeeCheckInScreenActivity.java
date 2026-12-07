package com.example.mergefault;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.location.Location;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import com.google.android.gms.location.FusedLocationProviderClient;
import com.google.android.gms.location.LocationServices;
import com.example.mergefault.data.EventRepository;
import com.squareup.picasso.Picasso;

import java.util.Date;

import com.google.android.gms.location.Priority;
import com.google.android.gms.tasks.CancellationTokenSource;

/**
 * Activity for attendee check-in at an event.
 */
public class AttendeeCheckInScreenActivity extends AppCompatActivity {
    // Request code for location permission
    private static final int LOCATION_PERMISSION_REQUEST_CODE = 1001;
    // Match geofence.js: at most two minutes old, at most 30 seconds ahead.
    private static final long MAX_LOCATION_AGE_MILLIS = 120_000L;
    private static final long FUTURE_LOCATION_TOLERANCE_MILLIS = 30_000L;
    private String eventId;
    private TextView locationText;
    // FusedLocationProviderClient for accessing device location
    private FusedLocationProviderClient fusedLocationClient;
    private TextView timeText;
    private ImageView eventPoster;
    private Button checkInButton;
    private Button cancelButton;
    private TextView descriptionText;
    private EventRepository eventRepository;
    private boolean locationRequired = true; // Fail closed until event is loaded.
    private Location pendingLocation;
    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.attendee_check_in_screen);

        // Get the necessary objects from the UI
        checkInButton = findViewById(R.id.checkInButton);
        cancelButton = findViewById(R.id.cancelButton);
        locationText = findViewById(R.id.CheckInLocationText);
        descriptionText = findViewById(R.id.CheckInDescriptionText);
        timeText = findViewById(R.id.CheckInTimeText);
        eventPoster = findViewById(R.id.eventPoster);

        // Receive eventId from the previous activity
        Intent intent = getIntent();
        eventId = intent.getStringExtra("eventId");

        eventRepository = new EventRepository();

        // Initialize FusedLocationProviderClient
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this);

        checkInButton.setEnabled(false);
        // Load the selected event through the shared event repository.
        eventRepository.getEvent(eventId)
                .addOnSuccessListener(event -> {
                    if (event == null) {
                        Toast.makeText(
                                getApplicationContext(),
                                R.string.event_not_detected,
                                Toast.LENGTH_SHORT
                        ).show();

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
                        locationRequired = Boolean.TRUE.equals(event.getGeoLocOn());
                        checkInButton.setEnabled(true);
                        locationText.setText(event.getLocation());
                        descriptionText.setText(event.getDescription());
                        timeText.setText(event.getDateTime().getTime().toString());

                        if (event.getEventPoster() != null) {
                            Picasso.get()
                                    .load(event.getEventPoster())
                                    .into(eventPoster);
                        }
                    } else {
                        checkInButton.setEnabled(false);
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

        // Restricted events request GPS; unrestricted events do not.
        checkInButton.setOnClickListener(v -> startCheckIn());

        // Home remains underneath this screen after the QR scanner completes.
        cancelButton.setOnClickListener(v -> finish());
    }

    /**
     * Method to handle the button click event for check-in.
     * @param view The View that was clicked.
     */
    public void onCheckInButtonClick(View view) {
        startCheckIn();
    }

    private void startCheckIn() {
        if (!locationRequired) {
            pendingLocation = null;
            CheckInAttendee();
            return;
        }
        // Check for location permission
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
                != PackageManager.PERMISSION_GRANTED) {
            // Permission not granted, request it
            ActivityCompat.requestPermissions(this, new String[]{Manifest.permission.ACCESS_FINE_LOCATION}, LOCATION_PERMISSION_REQUEST_CODE);
        } else {
            // Permission already granted, start location retrieval
            getLocation();

        }
    }

    /**
     * This method is used to handle permission request result
     * @param requestCode The request code passed in {@link #requestPermissions(
     * android.app.Activity, String[], int)}
     * @param permissions The requested permissions. Never null.
     * @param grantResults The grant results for the corresponding permissions
     *     which is either {@link android.content.pm.PackageManager#PERMISSION_GRANTED}
     *     or {@link android.content.pm.PackageManager#PERMISSION_DENIED}. Never null.
     *
     */
    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == LOCATION_PERMISSION_REQUEST_CODE) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                // Permission granted, start location retrieval
                getLocation();
            } else {
                Toast.makeText(this, R.string.location_access_denied_message, Toast.LENGTH_SHORT).show();
            }
        }
    }

    /**
     * This method retrieves the device's location and records it using recordLocation method
     */
    private void getLocation() {
        if (ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED) {

            CancellationTokenSource cancellationTokenSource =
                    new CancellationTokenSource();

            fusedLocationClient.getCurrentLocation(
                            Priority.PRIORITY_HIGH_ACCURACY,
                            cancellationTokenSource.getToken()
                    )
                    .addOnSuccessListener(this, location -> {
                        if (location != null) {
                            recordLocation(location);
                        } else {
                            Toast.makeText(
                                    this,
                                    R.string.ui_unable_to_determine_current_location,
                                    Toast.LENGTH_SHORT
                            ).show();
                        }
                    })
                    .addOnFailureListener(this, e -> {
                        Toast.makeText(
                                this,
                                getString(R.string.location_lookup_failed, e.getMessage()),
                                Toast.LENGTH_SHORT
                        ).show();
                    });

        } else {
            ActivityCompat.requestPermissions(
                    this,
                    new String[]{Manifest.permission.ACCESS_FINE_LOCATION},
                    LOCATION_PERMISSION_REQUEST_CODE
            );
        }
    }

    /**
     * This method take the current location of the device and turns it into a string of longitude and latitude then calls then CheckInAttendee method
     * @param location the current location of device
     */
    private void recordLocation(Location location) {
        if (!location.hasAccuracy() || location.getAccuracy() > 100f) {
            Toast.makeText(this, R.string.checkin_location_inaccurate,
                    Toast.LENGTH_LONG).show();
            return;
        }
        if (!isLocationTimestampValid(location.getTime(),
                System.currentTimeMillis())) {
            Toast.makeText(this, R.string.checkin_location_stale,
                    Toast.LENGTH_LONG).show();
            return;
        }
        pendingLocation = location;
        CheckInAttendee();

    }

    /**
     * Mirrors the server's inclusive freshness window. A small future tolerance
     * accounts for clock differences; Math.abs(age) would allow two minutes.
     */
    static boolean isLocationTimestampValid(long fixTimeMillis, long nowMillis) {
        long ageMillis = nowMillis - fixTimeMillis;
        return ageMillis <= MAX_LOCATION_AGE_MILLIS
                && ageMillis >= -FUTURE_LOCATION_TOLERANCE_MILLIS;
    }

    /**
     * This method checks in the attendee onto firebase and logs its check-in count and location
     */
    private void CheckInAttendee() {
        checkInButton.setEnabled(false);

        eventRepository
                .checkInAttendee(
                        eventId,
                        pendingLocation
                )
                .addOnSuccessListener(checkedIn -> {
                    if (checkedIn) {
                        Toast.makeText(
                                getApplicationContext(),
                                R.string.checkin_success,
                                Toast.LENGTH_SHORT
                        ).show();
                        SendNotificationToOrganizer();
                    } else {
                        Toast.makeText(
                                getApplicationContext(),
                                R.string.checkin_signup_required,
                                Toast.LENGTH_SHORT
                        ).show();
                    }

                    finish();
                })
                .addOnFailureListener(error -> {
                    checkInButton.setEnabled(true);

                    Log.e(
                            "Firestore",
                            "Failed to check attendee into event",
                            error
                    );

                    showCheckInError(error);
                });
    }
    /** Shows a clear location restriction error without losing the QR screen. */
    private void showCheckInError(Exception error) {
        Throwable cause = error;
        while (cause != null) {
            if (cause instanceof com.google.firebase.functions.FirebaseFunctionsException) {
                com.google.firebase.functions.FirebaseFunctionsException failure =
                        (com.google.firebase.functions.FirebaseFunctionsException) cause;
                if (failure.getDetails() instanceof java.util.Map<?, ?>) {
                    java.util.Map<?, ?> details = (java.util.Map<?, ?>) failure.getDetails();
                    Object reason = details.get("reason");
                    if ("outside-radius".equals(reason)) {
                        Number distance = (Number) details.get("distanceMeters");
                        Number radius = (Number) details.get("radiusMeters");
                        if (distance != null && radius != null) {
                            Toast.makeText(this, getString(R.string.checkin_outside_radius,
                                    distance.intValue(), radius.intValue()),
                                    Toast.LENGTH_LONG).show();
                            return;
                        }
                    } else if ("inaccurate-location".equals(reason)
                            || "stale-location".equals(reason)) {
                        Toast.makeText(this,
                                "inaccurate-location".equals(reason)
                                        ? R.string.checkin_location_inaccurate
                                        : R.string.checkin_location_stale,
                                Toast.LENGTH_LONG).show();
                        return;
                    } else if ("event-location-missing".equals(reason)) {
                        Toast.makeText(this, R.string.checkin_event_location_missing,
                                Toast.LENGTH_LONG).show();
                        return;
                    }
                }
            }
            cause = cause.getCause();
        }
        Toast.makeText(this, R.string.checkin_failed, Toast.LENGTH_LONG).show();
    }

    /**
     * Sends a notification to the organizer of an event using Firebase Cloud Messaging.
     * The notification includes the event name and a message indicating a new check-in for the event.
     */
    public void SendNotificationToOrganizer() {
        Log.w("FCM", "Client-side notification sending disabled. Use trusted backend.");
    }
}

