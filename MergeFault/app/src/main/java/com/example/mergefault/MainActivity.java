package com.example.mergefault;
import android.content.Intent;
import android.os.Bundle;
import android.text.TextUtils;
import android.text.InputType;
import android.util.Log;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.Toast;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AlertDialog;

import com.example.mergefault.data.AuthRepository;
import com.example.mergefault.data.DemoAdminRepository;
import com.example.mergefault.data.PushRegistrationRepository;
import com.google.android.libraries.places.api.Places;

/**
 * Start of the flow of the app
 */
public class MainActivity extends AppCompatActivity {

    private Button attendeeButton;
    private Button organizerButton;
    private Button adminButton;
    private AuthRepository authRepository;
    private boolean adminLoginPending;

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
                .addOnSuccessListener(userId -> {
                    Log.d("Auth", "Anonymous Firebase session established");
                    // Non-blocking: FCM can fail when the device is offline.
                    new PushRegistrationRepository().registerCurrentToken()
                            .addOnFailureListener(error ->
                                    Log.w("PushRegistration",
                                            "Will retry token registration on next launch",
                                            error));
                })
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
                    showAdminPasswordDialog();
                }
            });
        } else {
            adminButton.setVisibility(View.GONE);
        }
    }
    /** Unlocks an emulator-only admin claim without replacing the attendee UID. */
    private void showAdminPasswordDialog() {
        if (adminLoginPending) {
            return;
        }

        EditText password = new EditText(this);
        password.setSingleLine(true);
        password.setInputType(InputType.TYPE_CLASS_TEXT |
                InputType.TYPE_TEXT_VARIATION_PASSWORD);
        password.setHint("Demo admin password");
        int padding = (int) (20 * getResources().getDisplayMetrics().density);
        password.setPadding(padding, padding, padding, padding);

        new AlertDialog.Builder(this)
                .setTitle("Demo administrator")
                .setMessage("Enter the local emulator admin password.")
                .setView(password)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Unlock", (dialog, which) -> {
                    adminLoginPending = true;
                    new DemoAdminRepository()
                            .unlock(password.getText().toString())
                            .addOnSuccessListener(unused -> {
                                adminLoginPending = false;
                                startActivity(new Intent(
                                        MainActivity.this,
                                        AdminHomeActivity.class
                                ));
                            })
                            .addOnFailureListener(error -> {
                                adminLoginPending = false;
                                Toast.makeText(this,
                                        "Admin access denied. Check the " +
                                                "password and local emulators.",
                                        Toast.LENGTH_LONG).show();
                                Log.w("DemoAdmin", "Admin unlock failed", error);
                            });
                })
                .show();
    }
}
