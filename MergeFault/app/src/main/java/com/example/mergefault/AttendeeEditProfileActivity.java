package com.example.mergefault;

import android.Manifest;
import android.content.Intent;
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
    private Button saveButton;
    private Button backButton;
    private ImageView homeButton;
    private ImageButton deleteImageButton;
    private SwitchCompat geoLocSwitch;
    private SwitchCompat notifSwitch;
    private Uri imageUri;
    private AttendeeRepository attendeeRepository;
    private String name;
    private String phonenumber;
    private String email;
    private Boolean geoLocChecked;
    private Boolean notifChecked;
    private boolean loadingProfile = true;
    private boolean profileExists;
    private boolean notificationRequestPending;
    private boolean imageDeletionPending;
    private String attendeeId;
    private ImageView notificationButton;
    private static final int LOCATION_PERMISSION_REQUEST_CODE = 1001;

    private final ActivityResultLauncher<String> notificationPermissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(),
                    granted -> {
                        notificationRequestPending = false;
                        if (!granted || !NotificationPermissionHelper.canDisplayNotifications(this)) {
                            disablePushWhenSystemNotificationsAreOff();
                            NotificationPermissionHelper.showSettingsDialog(this);
                        }
                        // Do not allow a profile save until permission is resolved.
                        saveButton.setEnabled(!loadingProfile);
                    });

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
        saveButton = findViewById(R.id.saveButton);
        backButton = findViewById(R.id.backButton);
        deleteImageButton = findViewById(R.id.deleteImageButton);
        homeButton = findViewById(R.id.imageView2);
        geoLocSwitch = findViewById(R.id.geolocationTrackSwitch);
        notifSwitch = findViewById(R.id.notifSwitch);
        notificationButton = findViewById(R.id.notifBellImageView);
        NotificationBellHelper.bind(notificationButton);

        attendeeRepository = new AttendeeRepository();
        setProfileLoading(true);
        loadProfileData();

        // Set click listener for the notification icon
        notificationButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent intent = new Intent(AttendeeEditProfileActivity.this, AttendeeNotifications.class);
                intent.putExtra(AttendeeNotifications.EXTRA_HOME_ROLE,
                        AttendeeNotifications.ROLE_ATTENDEE);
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

        // Back discards form edits; only Save writes them to Firestore.
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                discardAndReturn();
            }
        });

        backButton.setOnClickListener(view -> discardAndReturn());
        saveButton.setOnClickListener(view -> saveIfReady());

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
            if (loadingProfile) return;
            if (isChecked) requestLocationPermission();
        });

        // This switch controls the Firestore preference, not Android permission.
        // Turning it off suppresses future attendee messages after profile save.
        notifSwitch.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (loadingProfile) return;
            if (isChecked) requestNotificationPermission();
        });
    }

    /** Stage removal of the profile picture until the user explicitly saves. */
    private void deleteProfilePicture() {
        // Defer Storage deletion until Save; Back must leave the original image intact.
        imageDeletionPending = profileExists;
        imageViewProfile.setImageResource(R.drawable.pfp);
        imageUri = null;
        Toast.makeText(this, R.string.profile_picture_removal_pending,
                Toast.LENGTH_SHORT).show();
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
        if (NotificationPermissionHelper.needsPermissionRequest(this)) {
            notificationRequestPending = true;
            saveButton.setEnabled(false);
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS);
        } else if (!NotificationPermissionHelper.canDisplayNotifications(this)) {
            disablePushWhenSystemNotificationsAreOff();
            NotificationPermissionHelper.showSettingsDialog(this);
        }
    }

    /** Keep the global push setting off when Android blocks system alerts. */
    private void disablePushWhenSystemNotificationsAreOff() {
        if (loadingProfile || notificationRequestPending || !notifSwitch.isChecked()
                || NotificationPermissionHelper.canDisplayNotifications(this)) return;
        notifSwitch.setChecked(false);
        notifChecked = false;
        if (profileExists) {
            attendeeRepository.disablePushForMissingSystemPermission()
                    .addOnFailureListener(error ->
                            Log.e("NotificationPreference",
                                    "Failed to synchronize denied permission", error));
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        // Permission can also be revoked in Android Settings while away.
        if (!notificationRequestPending) {
            disablePushWhenSystemNotificationsAreOff();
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
                Toast.makeText(this, R.string.ui_location_permission_granted, Toast.LENGTH_SHORT).show();
            } else {
                Toast.makeText(this, R.string.ui_location_permission_denied, Toast.LENGTH_SHORT).show();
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
                    imageDeletionPending = false;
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
     * Load all profile fields from the Firestore attendee document. Firebase
     * Authentication determines the UID; missing profiles start with blank UI.
     */
    private void loadProfileData() {
        attendeeRepository.getCurrentProfile()
                .addOnSuccessListener(profile -> {
                    attendeeId = attendeeRepository.getCurrentAttendeeId();
                    profileExists = profile != null;
                    name = profile == null ? null : profile.getName();
                    email = profile == null ? null : profile.getEmailId();
                    phonenumber = profile == null ? null : profile.getPhoneNum();
                    String imageUrl = profile == null ? null : profile.getProfImageURL();
                    geoLocChecked = profile != null &&
                            Boolean.TRUE.equals(profile.getGeolocationPref());
                    notifChecked = profile != null &&
                            Boolean.TRUE.equals(profile.getNotificationPref());

                    editTextName.setText(name == null ? "" : name);
                    editTextEmail.setText(email == null ? "" : email);
                    editTextPhoneNumber.setText(phonenumber == null ? "" : phonenumber);
                    imageDeletionPending = false;
                    if (imageUrl != null && !imageUrl.isEmpty()) {
                        imageUri = Uri.parse(imageUrl);
                        Picasso.get().load(imageUrl).into(imageViewProfile);
                    } else {
                        imageUri = null;
                        imageViewProfile.setImageResource(R.drawable.pfp);
                    }
                    // Listeners ignore these initial values until loading ends.
                    geoLocSwitch.setChecked(geoLocChecked);
                    notifSwitch.setChecked(notifChecked);
                    setProfileLoading(false);
                    disablePushWhenSystemNotificationsAreOff();
                })
                .addOnFailureListener(error -> {
                    Log.e("Profile", "Could not load attendee profile", error);
                    Toast.makeText(this, R.string.profile_load_failed_retry,
                            Toast.LENGTH_SHORT).show();
                    // Keep saving disabled rather than overwrite Firestore
                    // with empty values after a failed read.
                });
    }

    /** Prevent editing or saving until the Firestore profile is loaded. */
    private void setProfileLoading(boolean loading) {
        loadingProfile = loading;
        editTextName.setEnabled(!loading);
        editTextEmail.setEnabled(!loading);
        editTextPhoneNumber.setEnabled(!loading);
        textEditImage.setEnabled(!loading);
        deleteImageButton.setEnabled(!loading);
        geoLocSwitch.setEnabled(!loading);
        notifSwitch.setEnabled(!loading);
        saveButton.setEnabled(!loading && !notificationRequestPending);
    }

    private void discardAndReturn() {
        setResult(RESULT_CANCELED);
        finish();
    }

    private void saveIfReady() {
        if (notificationRequestPending) {
            Toast.makeText(this, R.string.notification_permission_pending,
                    Toast.LENGTH_SHORT).show();
            return;
        }
        if (loadingProfile) {
            Toast.makeText(this, R.string.profile_loading_message, Toast.LENGTH_SHORT).show();
            return;
        }
        if (editTextName.getText().toString().trim().isEmpty() ||
                editTextEmail.getText().toString().trim().isEmpty()) {
            Toast.makeText(this, R.string.profile_required_fields_missing,
                    Toast.LENGTH_SHORT).show();
            return;
        }
        saveProfile();
    }

    /**
     * this method saves the profile the attendee made onto firebase.
     */
    private void saveProfile() {
        if (loadingProfile) {
            Toast.makeText(this, R.string.profile_loading_message, Toast.LENGTH_SHORT).show();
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
        boolean wantsPushAlerts = notifSwitch.isChecked();
        boolean androidAllowsAlerts = NotificationPermissionHelper.canDisplayNotifications(this);
        notifChecked = wantsPushAlerts && androidAllowsAlerts;
        if (wantsPushAlerts && !androidAllowsAlerts) {
            // Reflect the actual saved preference in the switch.
            notifSwitch.setChecked(false);
        }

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
                                            Toast.makeText(this, R.string.ui_could_not_upload_profile_picture,
                                                    Toast.LENGTH_SHORT).show();
                                        });
                            })
                            .addOnFailureListener(error ->
                                    Log.e("Profile", "Failed to check attendee profile", error));
                })
                .addOnFailureListener(error -> {
                    Log.e("FirebaseAuth", "Failed to authenticate attendee", error);
                    Toast.makeText(this, R.string.ui_unable_to_sign_in, Toast.LENGTH_SHORT).show();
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
                                    finishAfterSave();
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
                            R.string.ui_could_not_save_profile,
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
                .addOnSuccessListener(unused -> finishAfterSave())
                .addOnFailureListener(error -> {
                    Log.e("Profile", "Failed to save attendee profile", error);
                    Toast.makeText(
                            getApplicationContext(),
                            R.string.ui_could_not_save_profile,
                            Toast.LENGTH_SHORT
                    ).show();
                });
    }

    /** Complete the save only after Firestore has persisted the profile. */
    private void finishAfterSave() {
        if (imageDeletionPending) {
            attendeeRepository.deleteProfileImage(attendeeId)
                    .addOnSuccessListener(unused -> completeProfileSave())
                    .addOnFailureListener(error -> {
                        Log.e("ProfileImage", "Could not remove old profile image", error);
                        Toast.makeText(this, R.string.profile_old_image_cleanup_failed,
                                Toast.LENGTH_LONG).show();
                        setResult(RESULT_OK);
                        finish();
                    });
            return;
        }
        completeProfileSave();
    }

    private void completeProfileSave() {
        Toast.makeText(this, R.string.profile_save_success, Toast.LENGTH_SHORT).show();
        setResult(RESULT_OK);
        finish();
    }
}