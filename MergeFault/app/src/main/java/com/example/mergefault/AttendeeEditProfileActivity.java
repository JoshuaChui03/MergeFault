package com.example.mergefault;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.PickVisualMediaRequest;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.SwitchCompat;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import com.example.mergefault.data.AttendeeRepository;
import com.squareup.picasso.Picasso;


/**
 * This activity allows attendees to edit their profile information.
 * They can edit their name, email, phone number, and profile picture.
 */
public class AttendeeEditProfileActivity extends AppCompatActivity {
    private ImageView imageViewProfile;
    private TextView textEditImage;
    private EditText editTextName;
    private EditText editTextEmail;
    private EditText editTextPhoneNumber;
    private Button cancelButton;
    private ImageView homeButton;
    private ImageButton deleteImageButton;
    private SwitchCompat geoLocSwitch;
    private SwitchCompat notifSwitch;
    private SharedPreferences sharedPreferences;
    private Uri imageUri;
    private AttendeeRepository attendeeRepository;
    private String name;
    private String phonenumber;
    private String email;
    private Boolean geoLocChecked;
    private Boolean notifChecked;
    private boolean loadingNotificationPreference = true;
    private String attendeeId;
    private ImageView notificationButton;
    private static final int LOCATION_PERMISSION_REQUEST_CODE = 1001;
    private static final int NOTIFICATION_PERMISSION_REQUEST_CODE = 99;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.attendee_edit_profile);

        // Get the necessary objects from the UI
        imageViewProfile = findViewById(R.id.imageView);
        textEditImage = findViewById(R.id.editProfilePictureButton);
        editTextName = findViewById(R.id.editAttendeeName);
        editTextEmail = findViewById(R.id.editEmailText);
        editTextPhoneNumber = findViewById(R.id.editPhoneNumber);
        cancelButton = findViewById(R.id.cancelButton);
        deleteImageButton = findViewById(R.id.deleteImageButton);
        homeButton = findViewById(R.id.imageView2);
        geoLocSwitch = findViewById(R.id.geolocationTrackSwitch);
        notifSwitch = findViewById(R.id.notifSwitch);
        notificationButton = findViewById(R.id.notifBellImageView);
        geoLocSwitch = findViewById(R.id.geolocationTrackSwitch);
        notifSwitch = findViewById(R.id.notifSwitch);

        // Get shared preferences from device
        sharedPreferences = getSharedPreferences("UserProfile", MODE_PRIVATE);

        attendeeRepository = new AttendeeRepository();

        // Loads profile image
        loadProfileData();

        // Set click listener for the notification icon
        notificationButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent intent = new Intent(AttendeeEditProfileActivity.this, AttendeeNotifications.class);
                startActivity(intent);

            }
        });

        // Set click listener for the Logo
        homeButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                setResult(2);
                finish();
            }
        });

        // Set what happens when the back button is pressed
        OnBackPressedCallback onBackPressedCallback = new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (!editTextName.getText().toString().equals("") && !editTextEmail.getText().toString().equals("")) {
                    saveProfile();
                } else {
                    Toast.makeText(getApplicationContext(), "Please enter all required information. Profile not saved.", Toast.LENGTH_SHORT).show();
                    setResult(RESULT_CANCELED);
                    finish();
                }
            }
        };
        AttendeeEditProfileActivity.this.getOnBackPressedDispatcher().addCallback(this, onBackPressedCallback);

        // Set click listener for the "Cancel" button
        cancelButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                if (!editTextName.getText().toString().equals("") && !editTextEmail.getText().toString().equals("")) {
                    saveProfile();
                } else {
                    Toast.makeText(getApplicationContext(), "Please enter all required information. Profile not saved.", Toast.LENGTH_SHORT).show();
                    setResult(RESULT_CANCELED);
                    finish();
                }

            }
        });

        // Set click listener for the "Edit Profile Picture" button
        textEditImage.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                pickMedia.launch(new PickVisualMediaRequest.Builder()
                        .setMediaType(ActivityResultContracts.PickVisualMedia.ImageOnly.INSTANCE)
                        .build());
            }
        });

        // Set click listener for the delete icon
        deleteImageButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                deleteProfilePicture();
            }
        });

        // Set click listener for the "Geolocation Tracking" switch
        geoLocSwitch.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (isChecked) {
                requestLocationPermission();
            } else {
                geoLocSwitch.setChecked(false);
                Toast.makeText(this, "Permission denied. Please manage permissions in Settings.", Toast.LENGTH_SHORT).show();
            }
        });

        // Set click listener for the "Notification Preference" button
        notifSwitch.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (loadingNotificationPreference) return;
            if (isChecked) {
                requestNotificationPermission();

            } else {
                notifSwitch.setChecked(false);
                Toast.makeText(this, "Permission denied. Please manage permissions in Settings.", Toast.LENGTH_SHORT).show();
            }
        });
    }

    /**
     * This method deletes the attendees profile picture
     */
    private void deleteProfilePicture() {
        if (attendeeId == null) {
            resetProfilePicture();
            return;
        }

        attendeeRepository
                .deleteProfileImage(attendeeId)
                .addOnSuccessListener(unused -> resetProfilePicture())
                .addOnFailureListener(error -> {
                    Log.e(
                            "ProfileImage",
                            "Failed to delete profile image",
                            error
                    );
                    Toast.makeText(
                            this,
                            "Could not delete profile picture",
                            Toast.LENGTH_SHORT
                    ).show();
                });
    }

    private void resetProfilePicture() {
        imageViewProfile.setImageResource(R.drawable.pfp);
        imageUri = null;
        Toast.makeText(
                this,
                "Profile picture deleted",
                Toast.LENGTH_SHORT
        ).show();
    }

    /**
     * This method asks the attendee for location permission
     */
    private void requestLocationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
                    != PackageManager.PERMISSION_GRANTED) {
                ActivityCompat.requestPermissions(this,
                        new String[]{Manifest.permission.ACCESS_FINE_LOCATION},
                        LOCATION_PERMISSION_REQUEST_CODE);
            }
        }
    }

    /**
     * Request notification permission if the attendee enables notifications.
     */
    private void requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            if (ContextCompat.checkSelfPermission(this, android.Manifest.permission.POST_NOTIFICATIONS)
                    != PackageManager.PERMISSION_GRANTED) {
                ActivityCompat.requestPermissions(this,
                        new String[]{Manifest.permission.POST_NOTIFICATIONS},
                        NOTIFICATION_PERMISSION_REQUEST_CODE);
            }
        }
    }

    /**
     * This method is used to handle permission request result
     *
     * @param requestCode  The request code passed in {@link #requestPermissions(
     *android.app.Activity, String[], int)}
     * @param permissions  The requested permissions. Never null.
     * @param grantResults The grant results for the corresponding permissions
     *                     which is either {@link android.content.pm.PackageManager#PERMISSION_GRANTED}
     *                     or {@link android.content.pm.PackageManager#PERMISSION_DENIED}. Never null.
     */
    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == LOCATION_PERMISSION_REQUEST_CODE) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                Toast.makeText(this, "Location permission granted", Toast.LENGTH_SHORT).show();
            } else {
                Toast.makeText(this, "Location permission denied", Toast.LENGTH_SHORT).show();
                geoLocSwitch.setChecked(false);
            }
        } else if (requestCode == NOTIFICATION_PERMISSION_REQUEST_CODE) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                Toast.makeText(this, "Notification permission granted", Toast.LENGTH_SHORT).show();

            } else {
                Toast.makeText(this, "Notification permission denied", Toast.LENGTH_SHORT).show();
                geoLocSwitch.setChecked(false);

            }
        }
    }

    /**
     * This method opens the image picker and stores the imageUri into selected Image as well as sets the eventPosterImageView to the selected image
     */
    ActivityResultLauncher<PickVisualMediaRequest> pickMedia =
            registerForActivityResult(new ActivityResultContracts.PickVisualMedia(), uri -> {
                // Callback is invoked after the user selects a media item or closes the
                // photo picker.
                if (uri != null) {
                    imageUri = uri;
                    imageViewProfile.setImageURI(imageUri);
                }
            });
    /*
    private final ActivityResultLauncher<String> startPickingImage = registerForActivityResult(
            new ActivityResultContracts.GetContent(),
            new ActivityResultCallback<Uri>() {
                @Override
                public void onActivityResult(Uri uri) {
                    if (uri != null) {
                        imageUri = uri;
                        imageViewProfile.setImageURI(imageUri);
                    }
                }
            }
    );

     */

    /**
     * Loads cached profile fields and the notification choice from Firestore.
     */
    private void loadProfileData() {
        name = sharedPreferences.getString("name", null);
        email = sharedPreferences.getString("email", null);
        String imageUriString = sharedPreferences.getString("imageUri", null);
        attendeeId = attendeeRepository.getCurrentAttendeeId();
        phonenumber = sharedPreferences.getString("phonenumber", null);
        geoLocChecked = sharedPreferences.getBoolean("geoLocChecked", false);
        // Firestore, not SharedPreferences, owns this global preference.
        notifChecked = false;
        notifSwitch.setEnabled(false);
        attendeeRepository.getNotificationPreference()
                .addOnSuccessListener(enabled -> {
                    notifChecked = enabled;
                    notifSwitch.setChecked(enabled);
                    loadingNotificationPreference = false;
                    notifSwitch.setEnabled(true);
                })
                .addOnFailureListener(error -> {
                    Log.e("Notifications", "Unable to load global preference", error);
                    Toast.makeText(this, "Could not load notification setting",
                            Toast.LENGTH_SHORT).show();
                });

        if (name != null) {
            editTextName.setText(name);
        }
        if (email != null) {
            editTextEmail.setText(email);
        }
        if (imageUriString != null) {
            imageUri = Uri.parse(imageUriString);
            Picasso.get().load(imageUri).into(imageViewProfile);
        }
        if (phonenumber != null) {
            editTextPhoneNumber.setText(phonenumber);
        }
        geoLocSwitch.setChecked(geoLocChecked);
        // Initial state remains disabled until the Firestore read completes.

    }

    /**
     * this method saves the profile the attendee made onto firebase.
     */
    private void saveProfile() {
        if (loadingNotificationPreference) {
            Toast.makeText(this, "Wait for notification settings to load",
                    Toast.LENGTH_SHORT).show();
            return;
        }
        String url = "https://api.dicebear.com/5.x/pixel-art/png?seed=";
        name = editTextName.getText().toString().trim();
        email = editTextEmail.getText().toString().trim();
        if (!editTextPhoneNumber.getText().toString().equals("")) {
            phonenumber = editTextPhoneNumber.getText().toString().trim();
        } else {
            phonenumber = null;
        }
        geoLocChecked = geoLocSwitch.isChecked();
        notifChecked = notifSwitch.isChecked();

        // Resolve the UID before creating a profile or uploading a custom image.
        attendeeRepository.getOrCreateAttendeeId()
                .addOnSuccessListener(uid -> {
                    attendeeId = uid;
                    if (imageUri == null) {
                        saveProfileWithImageUrl(url + name);
                        return;
                    }

                    String scheme = imageUri.getScheme();
                    boolean isLocalImage = "content".equalsIgnoreCase(scheme)
                            || "file".equalsIgnoreCase(scheme);

                    if (!isLocalImage) {
                        saveProfileWithImageUrl(imageUri.toString());
                        return;
                    }

                    attendeeRepository.attendeeExists(uid)
                            .addOnSuccessListener(exists -> {
                                if (!exists) {
                                    saveNewProfileWithLocalImage(url + name);
                                    return;
                                }
                                attendeeRepository.uploadProfileImage(uid, imageUri)
                                        .addOnSuccessListener(this::saveProfileWithImageUrl)
                                        .addOnFailureListener(error -> {
                                            Log.e("ProfileImage", "Failed to upload profile image", error);
                                            Toast.makeText(this, "Could not upload profile picture",
                                                    Toast.LENGTH_SHORT).show();
                                        });
                            })
                            .addOnFailureListener(error ->
                                    Log.e("Profile", "Failed to check attendee profile", error));
                })
                .addOnFailureListener(error -> {
                    Log.e("FirebaseAuth", "Failed to authenticate attendee", error);
                    Toast.makeText(this, "Unable to sign in", Toast.LENGTH_SHORT).show();
                });
    }

    /**
     * Creates the owned attendee document before uploading a first custom
     * profile image. Storage requires the UID-named profile document
     * to exist before uploading the image.
     *
     * If the custom image upload fails, the attendee profile remains valid
     * with the generated fallback avatar instead of leaving an unowned Storage
     * write or an unusable local profile.
     */
    private void saveNewProfileWithLocalImage(String fallbackProfileImageUrl) {
        attendeeRepository
                .saveProfile(
                        attendeeId,
                        name,
                        phonenumber,
                        email,
                        geoLocChecked,
                        notifChecked,
                        fallbackProfileImageUrl
                )
                .addOnSuccessListener(unused ->
                        attendeeRepository
                                .uploadProfileImage(attendeeId, imageUri)
                                .addOnSuccessListener(this::saveProfileWithImageUrl)
                                .addOnFailureListener(error -> {
                                    Log.e(
                                            "ProfileImage",
                                            "Failed to upload first profile image",
                                            error
                                    );

                                    imageUri = Uri.parse(fallbackProfileImageUrl);

                                    saveProfileData(
                                            getApplicationContext(),
                                            name,
                                            email,
                                            imageUri,
                                            phonenumber,
                                            geoLocChecked
                                    );
                                })
                )
                .addOnFailureListener(error -> {
                    Log.e(
                            "Profile",
                            "Failed to create attendee profile before image upload",
                            error
                    );
                    Toast.makeText(
                            getApplicationContext(),
                            "Could not save profile",
                            Toast.LENGTH_SHORT
                    ).show();
                });
    }

    /**
     * Saves the attendee profile using a remotely accessible profile-image URL.
     *
     * @param profileImageUrl HTTPS URL for the attendee profile image
     */
    private void saveProfileWithImageUrl(String profileImageUrl) {
        imageUri = Uri.parse(profileImageUrl);

        attendeeRepository
                .saveProfile(
                        attendeeId,
                        name,
                        phonenumber,
                        email,
                        geoLocChecked,
                        notifChecked,
                        profileImageUrl
                )
                .addOnSuccessListener(unused ->
                        saveProfileData(
                                getApplicationContext(),
                                name,
                                email,
                                imageUri,
                                phonenumber,
                                geoLocChecked
                        )
                )
                .addOnFailureListener(error -> {
                    Log.e("Profile", "Failed to save attendee profile", error);
                    Toast.makeText(
                            getApplicationContext(),
                            "Could not save profile",
                            Toast.LENGTH_SHORT
                    ).show();
                });
    }

    /**
     * @param context            This is the context of the activity
     * @param name               This is the name of the attendee
     * @param email              This is the email of the attendee
     * @param imageUri           This is the imageUri of the attendee
     * @param phonenum           This is the phonenum of the attendee
     * @param geoLocChecked      This is the geoLocChecked of the attendee
     */
    private void saveProfileData(Context context, String name, String email, Uri imageUri, String phonenum, Boolean geoLocChecked) {
        SharedPreferences.Editor editor = sharedPreferences.edit();
        editor.putString("name", name);
        editor.putString("email", email);
        editor.putString("imageUri", imageUri.toString());
        editor.putString("phonenumber", phonenum);
        editor.putBoolean("geoLocChecked", geoLocChecked);

        editor.apply();
        Toast.makeText(context, "Profile saved successfully", Toast.LENGTH_SHORT).show();
        setResult(RESULT_OK);
        finish();
    }
}