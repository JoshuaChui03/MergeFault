package com.example.mergefault;
import android.content.Intent;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.Log;
import android.view.View;
import android.widget.Button;
import androidx.appcompat.app.AppCompatActivity;

import com.example.mergefault.data.AuthRepository;
import com.google.android.libraries.places.api.Places;

/**
 * Start of the flow of the app
 */
public class MainActivity extends AppCompatActivity {

    private Button attendeeButton;
    private Button organizerButton;
    private Button adminButton;
    private AuthRepository authRepository;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        // Initialize buttons
        attendeeButton = findViewById(R.id.attendeeButton);
        organizerButton = findViewById(R.id.organizerButton);
        adminButton = findViewById(R.id.adminButton);

        // Establish an authenticated Firebase identity for this installation.
        // Existing organizer/attendee identifiers are migrated in a later step
        // after authentication has been validated independently.
        authRepository = new AuthRepository();
        authRepository
                .getOrCreateUserId()
                .addOnSuccessListener(userId ->
                        Log.d(
                                "Auth",
                                "Anonymous Firebase session established"
                        )
                )
                .addOnFailureListener(error ->
                        Log.e(
                                "Auth",
                                "Failed to establish anonymous Firebase session",
                                error
                        )
                );

        // Define a variable to hold the Places API key.
        String apiKey = BuildConfig.PLACES_API_KEY;

        // Log an error if apiKey is not set.
        if (TextUtils.isEmpty(apiKey) || apiKey.equals("DEFAULT_API_KEY")) {
            Log.e("Places test", "No api key");
            finish();
            return;
        }

        if (!Places.isInitialized()) {
            Places.initializeWithNewPlacesApiEnabled(
                    getApplicationContext(),
                    apiKey
            );
        }

        // Set OnClickListener for attendeeButton
        attendeeButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                // Start AttendeeHomeActivity when attendeeButton is clicked
                startActivity(new Intent(MainActivity.this, AttendeeHomeActivity.class));
            }
        });

        // Set OnClickListener for organizerButton
        organizerButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                // Start OrganizerHomeActivity when organizerButton is clicked
                startActivity(new Intent(MainActivity.this, OrganizerHomeActivity.class));
            }
        });

        // Admin tooling is available only in debug builds. The production
        // release has no trusted admin role, so exposing these destructive
        // screens would imply security that the client cannot provide.
        if (BuildConfig.DEBUG) {
            adminButton.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    Intent intent = new Intent(
                            MainActivity.this,
                            AdminHomeActivity.class
                    );
                    startActivity(intent);
                }
            });
        } else {
            adminButton.setVisibility(View.GONE);
        }
    }
}
