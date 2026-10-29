package com.example.mergefault;

import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.gms.tasks.OnCompleteListener;
import com.google.android.gms.tasks.Task;
import com.google.firebase.firestore.CollectionReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.example.mergefault.data.AttendeeRepository;
import com.squareup.picasso.Picasso;

import java.util.Objects;

/**
 * This activity serves as the home screen for attendees.
 * Attendees can view their profile image, view their events, and browse all events from this screen.
 */
public class AttendeeHomeActivity extends AppCompatActivity {
    private ImageView profileImageView;
    private ImageView homeIcon;
    private Button viewMyEvents;
    private Button browseAllEvents;
    private Button openCamera;
    private SharedPreferences sharedPreferences;
    private FirebaseFirestore db;
    private CollectionReference attendeeRef;
    private AttendeeRepository attendeeRepository;
    private Boolean hasProfile = false;

    private final ActivityResultLauncher<Intent> editProfileLauncher =
            registerForActivityResult(
                    new ActivityResultContracts.StartActivityForResult(),
                    result -> {
                        int resultCode = result.getResultCode();

                        if (resultCode == RESULT_OK
                                || resultCode == RESULT_CANCELED
                                || resultCode == 2) {
                            restartHome();
                        } else {
                            Toast.makeText(
                                    getApplicationContext(),
                                    "Profile update failed",
                                    Toast.LENGTH_SHORT
                            ).show();
                            restartHome();
                        }
                    }
            );

    private final ActivityResultLauncher<Intent> qrScannerLauncher =
            registerForActivityResult(
                    new ActivityResultContracts.StartActivityForResult(),
                    result -> {
                        int resultCode = result.getResultCode();
                        Intent data = result.getData();

                        if (resultCode == RESULT_OK && data != null) {
                            String action = data.getStringExtra("action");
                            String eventId = data.getStringExtra("eventId");

                            if (Objects.equals(action, "CheckIn")) {
                                Intent intent = new Intent(
                                        AttendeeHomeActivity.this,
                                        AttendeeCheckInScreenActivity.class
                                );
                                intent.putExtra("eventId", eventId);
                                startActivity(intent);
                                finish();
                            } else if (Objects.equals(action, "Promotion")) {
                                Intent intent = new Intent(
                                        AttendeeHomeActivity.this,
                                        AttendeeSignUpActivity.class
                                );
                                intent.putExtra("eventId", eventId);
                                intent.putExtra(
                                        "parentActivity",
                                        "AttendeeHome"
                                );
                                startActivity(intent);
                                finish();
                            }

                            return;
                        }

                        if (resultCode != RESULT_CANCELED
                                && resultCode != 2) {
                            Toast.makeText(
                                    getApplicationContext(),
                                    "Scan failed",
                                    Toast.LENGTH_SHORT
                            ).show();
                        }

                        restartHome();
                    }
            );

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.attendee_home);

        // Get the necessary objects from the UI
        viewMyEvents = findViewById(R.id.viewMyEventsButton);
        browseAllEvents = findViewById(R.id.browseEventsButton);
        homeIcon = findViewById(R.id.imageView);
        openCamera = findViewById(R.id.openCamera);
        profileImageView = findViewById(R.id.profileImageView);

        // Get shared preferences from device
        sharedPreferences = getSharedPreferences("UserProfile", MODE_PRIVATE);

        // Get instance and reference to the firebase firestore
        db = FirebaseFirestore.getInstance();
        attendeeRef = db.collection("attendees");
        attendeeRepository = new AttendeeRepository();

        // Loads profile image
        loadProfileImage();

        // Clears the shared preferences if theres no profile on the firebase
        if (sharedPreferences.getString("attendeeId", null) != null) {
            attendeeRef.document(sharedPreferences.getString("attendeeId", null)).get().addOnCompleteListener(new OnCompleteListener<DocumentSnapshot>() {
                @Override
                public void onComplete(@NonNull Task<DocumentSnapshot> task) {
                    if (task.isSuccessful()) {
                        DocumentSnapshot doc = task.getResult();
                        if (!doc.exists()) {
                            sharedPreferences.edit().clear().apply();
                            hasProfile = false;
                        } else {
                            hasProfile = true;
                        }
                    }
                }
            });
        }

        // Set click listener for the profile icon
        profileImageView.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent intent = new Intent(AttendeeHomeActivity.this, AttendeeEditProfileActivity.class);
                editProfileLauncher.launch(intent);
            }
        });

        // Set click listener for "View My Events" button
        viewMyEvents.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (hasProfile) {
                    Intent intent = new Intent(AttendeeHomeActivity.this, AttendeeSignedUpEventsActivity.class);
                    startActivity(intent);
                    finish();
                } else {
                    Toast.makeText(getApplicationContext(),"You have no profile", Toast.LENGTH_SHORT).show();
                }
            }
        });

        // Set click listener for "Browse All Events" button
        browseAllEvents.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (hasProfile) {
                    Intent intent = new Intent(AttendeeHomeActivity.this, AttendeeBrowsePostedEventsActivity.class);
                    startActivity(intent);
                    finish();
                } else {
                    Toast.makeText(getApplicationContext(),"You have no profile", Toast.LENGTH_SHORT).show();
                }
            }
        });

        // Set click listener for the Logo
        homeIcon.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent intent = new Intent(AttendeeHomeActivity.this, MainActivity.class);
                startActivity(intent);
                finish();
            }
        });

        // Set click listener for the "Scan QR" button
        openCamera.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (hasProfile) {
                    Intent intent = new Intent(AttendeeHomeActivity.this, QRCodeScannerActivity.class);
                    intent.putExtra("parentActivity", "AttendeeHome");
                    qrScannerLauncher.launch(intent);
                } else {
                    Toast.makeText(getApplicationContext(),"You have no profile", Toast.LENGTH_SHORT).show();
                }
            }
        });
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

    private void restartHome() {
        Intent intent = new Intent(AttendeeHomeActivity.this, AttendeeHomeActivity.class);
        startActivity(intent);
        finish();
    }
}
