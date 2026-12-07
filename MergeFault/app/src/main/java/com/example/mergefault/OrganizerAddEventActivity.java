package com.example.mergefault;

import android.Manifest;
import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import android.content.Intent;
import android.icu.text.DateFormat;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.widget.Button;
import android.widget.DatePicker;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.TimePicker;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.PickVisualMediaRequest;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.SwitchCompat;
import androidx.fragment.app.DialogFragment;

import com.example.mergefault.data.EventLocationRepository;
import com.example.mergefault.data.EventMediaRepository;
import com.example.mergefault.data.EventRepository;
import com.google.android.libraries.places.api.model.AutocompletePrediction;
import com.google.android.libraries.places.widget.PlaceAutocomplete;
import com.google.android.libraries.places.widget.PlaceAutocompleteActivity;

import java.util.Calendar;
import java.util.Date;

/**
 * Activity where an organizer creates a new event.
 */
public class OrganizerAddEventActivity extends AppCompatActivity
        implements TimePickerDialog.OnTimeSetListener,
        DatePickerDialog.OnDateSetListener,
        AddLimitFragment.AddLimitDialogListener,
        AddDescriptionFragment.AddDescriptionDialogListener {

    private Button editAddressButton;
    private Button editTimeButton;
    private Button editDateButton;
    private Button editLimitButton;
    private Button createEventButton;
    private Button descriptionButton;
    private Button cancelButton;

    private ImageView homeButton;
    private ImageView eventPosterImageView;

    private SwitchCompat geoLocSwitch;

    private TextView addressText;
    private TextView limitText;
    private TextView timeText;
    private TextView dayText;
    private TextView descriptionText;

    private EditText eventNameEditText;

    private String eventName;
    private String location;
    private String placeId;
    private String description;
    private String eventId;
    private String time;
    private String day;

    private final Calendar dateTime = Calendar.getInstance();

    private Integer attendeeLimit;
    private Uri selectedImage;

    private EventRepository eventRepository;
    private EventLocationRepository eventLocationRepository;
    private EventMediaRepository eventMediaRepository;

    // Draft creation can finish while Android's notification prompt is open.
    // Only navigation to the QR screen waits for the permission response.
    private boolean creationInProgress;
    private boolean notificationPermissionPending;
    private String eventReadyForQrSetup;
    private Uri posterReadyForQrSetup;

    private final ActivityResultLauncher<String> notificationPermissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(),
                    granted -> {
                        notificationPermissionPending = false;
                        if (!granted || !NotificationPermissionHelper.canDisplayNotifications(this)) {
                            NotificationPermissionHelper.showDisabledToast(this);
                        }
                        openQrSetupWhenReady();
                    });

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.organizer_add_event_details);

        editAddressButton = findViewById(R.id.locationSetButton);
        editTimeButton = findViewById(R.id.timeSetButton);
        editDateButton = findViewById(R.id.datSetButton);
        editLimitButton = findViewById(R.id.attendeeLimitSetButton);
        descriptionButton = findViewById(R.id.descriptionSetButton);

        geoLocSwitch = findViewById(R.id.switch1);

        addressText = findViewById(R.id.locationText);
        limitText = findViewById(R.id.attendeeLimitText);
        descriptionText = findViewById(R.id.descriptionText);

        eventNameEditText = findViewById(R.id.eventNameEditText);
        eventPosterImageView = findViewById(R.id.eventPosterImageView);

        createEventButton = findViewById(R.id.createEventButton);
        cancelButton = findViewById(R.id.cancelButton);
        homeButton = findViewById(R.id.logoImageView);

        eventRepository = new EventRepository();
        eventLocationRepository = new EventLocationRepository();
        eventMediaRepository = new EventMediaRepository();

        homeButton.setOnClickListener(v -> leaveEventEditor());

        eventPosterImageView.setOnClickListener(v ->
                pickMedia.launch(
                        new PickVisualMediaRequest.Builder()
                                .setMediaType(
                                        ActivityResultContracts
                                                .PickVisualMedia
                                                .ImageOnly
                                                .INSTANCE
                                )
                                .build()
                )
        );

        editAddressButton.setOnClickListener(v -> {
            Intent intent =
                    new PlaceAutocomplete.IntentBuilder()
                            .build(OrganizerAddEventActivity.this);

            startAutocomplete.launch(intent);
        });

        editDateButton.setOnClickListener(v -> {
            DialogFragment datePicker = new DatePickerFragment();

            datePicker.show(
                    getSupportFragmentManager(),
                    "Date Picker"
            );
        });

        editTimeButton.setOnClickListener(v -> {
            DialogFragment timePicker = new TimePickerFragment();

            timePicker.show(
                    getSupportFragmentManager(),
                    "Time Picker"
            );
        });

        editLimitButton.setOnClickListener(v -> {
            Bundle args = new Bundle();
            if (attendeeLimit != null) {
                args.putInt("attendeeLimit", attendeeLimit);
            }
            AddLimitFragment fragment = new AddLimitFragment();
            fragment.setArguments(args);
            fragment.show(getSupportFragmentManager(), "Add Limit");
        });

        descriptionButton.setOnClickListener(v ->
                new AddDescriptionFragment().show(
                        getSupportFragmentManager(),
                        "Add Description"
                )
        );

        createEventButton.setOnClickListener(v -> {
            eventName =
                    eventNameEditText
                            .getText()
                            .toString()
                            .trim();

            Date currentTime =
                    Calendar.getInstance().getTime();

            boolean requiredFieldsSet =
                    location != null
                            && day != null
                            && time != null
                            && !eventName.isEmpty()
                            && selectedImage != null
                            && description != null;

            if (!requiredFieldsSet) {
                Toast.makeText(
                        getApplicationContext(),
                        R.string.required_info_missing,
                        Toast.LENGTH_SHORT
                ).show();

                return;
            }

            if (!currentTime.before(dateTime.getTime())) {
                Toast.makeText(
                        getApplicationContext(),
                        R.string.ui_selected_time_has_passed,
                        Toast.LENGTH_SHORT
                ).show();

                return;
            }

            Event event = new Event(
                    eventName,
                    location,
                    dateTime,
                    attendeeLimit,
                    selectedImage,
                    description,
                    geoLocSwitch.isChecked(),
                    null,
                    placeId
            );

            // Resolve the selected Google Place before the backend stores an
            // on-site-only event. Fail closed if Places cannot provide a center.
            setCreationInProgress(true);
            if (Boolean.TRUE.equals(event.getGeoLocOn())) {
                eventLocationRepository.getCoordinates(this, placeId)
                        .addOnSuccessListener(coordinates -> {
                            event.setCheckInLatitude(coordinates.latitude);
                            event.setCheckInLongitude(coordinates.longitude);
                            createResolvedEvent(event);
                        })
                        .addOnFailureListener(error -> {
                            setCreationInProgress(false);
                            Log.e("EventLocation", "Could not resolve venue", error);
                            Toast.makeText(this, R.string.event_location_lookup_failed,
                                    Toast.LENGTH_LONG).show();
                        });
            } else {
                createResolvedEvent(event);
            }
        });

        OnBackPressedCallback callback =
                new OnBackPressedCallback(true) {
                    @Override
                    public void handleOnBackPressed() {
                        leaveEventEditor();
                    }
                };

        getOnBackPressedDispatcher()
                .addCallback(this, callback);

        cancelButton.setOnClickListener(v -> leaveEventEditor());
    }

    /** Starts the normal draft workflow after any required venue lookup. */
    private void createResolvedEvent(Event event) {
        notificationPermissionPending =
                NotificationPermissionHelper.needsPermissionRequest(this);
        if (notificationPermissionPending) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS);
        } else if (!NotificationPermissionHelper.canDisplayNotifications(this)) {
            NotificationPermissionHelper.showDisabledToast(this);
        }
        addEvent(event);
    }

    /**
     * Back and the logo discard the unsaved form and reveal the existing home.
     * Once draft creation starts, prevent abandoning the asynchronous save.
     */
    private void leaveEventEditor() {
        if (creationInProgress) {
            Toast.makeText(this, R.string.event_setup_finishing, Toast.LENGTH_SHORT).show();
            return;
        }
        finish();
    }

    private void setCreationInProgress(boolean inProgress) {
        creationInProgress = inProgress;
        createEventButton.setEnabled(!inProgress);
        cancelButton.setEnabled(!inProgress);
        homeButton.setEnabled(!inProgress);
    }

    /**
     * Opens Google Places autocomplete and stores the selected address and
     * place ID.
     */
    private final ActivityResultLauncher<Intent> startAutocomplete =
            registerForActivityResult(
                    new ActivityResultContracts.StartActivityForResult(),
                    result -> {
                        Intent intent = result.getData();

                        if (intent == null
                                || result.getResultCode()
                                != PlaceAutocompleteActivity.RESULT_OK) {
                            return;
                        }

                        AutocompletePrediction prediction =
                                PlaceAutocomplete
                                        .getPredictionFromIntent(intent);

                        String address =
                                prediction
                                        .getFullText(null)
                                        .toString();

                        String selectedPlaceId =
                                prediction.getPlaceId();

                        addAddress(
                                address,
                                selectedPlaceId
                        );
                    }
            );

    /**
     * Opens the system image picker and stores the selected poster URI.
     */
    private final ActivityResultLauncher<PickVisualMediaRequest> pickMedia =
            registerForActivityResult(
                    new ActivityResultContracts.PickVisualMedia(),
                    uri -> {
                        if (uri != null) {
                            selectedImage = uri;
                            eventPosterImageView.setImageURI(
                                    selectedImage
                            );
                        }
                    }
            );

    /**
     * Stores the selected event time.
     */
    @Override
    public void onTimeSet(
            TimePicker view,
            int hourOfDay,
            int minute
    ) {
        timeText = findViewById(R.id.timeText);

        dateTime.set(
                Calendar.HOUR_OF_DAY,
                hourOfDay
        );

        dateTime.set(
                Calendar.MINUTE,
                minute
        );

        dateTime.set(
                Calendar.SECOND,
                0
        );

        dateTime.set(
                Calendar.MILLISECOND,
                0
        );

        time =
                DateFormat
                        .getPatternInstance(
                                DateFormat.HOUR24_MINUTE
                        )
                        .format(
                                dateTime.getTime()
                        );

        timeText.setText(
                getString(R.string.event_field_time, time)
        );
    }

    /**
     * Stores the selected event date.
     */
    @Override
    public void onDateSet(
            DatePicker view,
            int year,
            int month,
            int dayOfMonth
    ) {
        dayText = findViewById(R.id.dayText);

        dateTime.set(
                Calendar.YEAR,
                year
        );

        dateTime.set(
                Calendar.MONTH,
                month
        );

        dateTime.set(
                Calendar.DAY_OF_MONTH,
                dayOfMonth
        );

        day =
                DateFormat
                        .getDateInstance(
                                DateFormat.MEDIUM
                        )
                        .format(
                                dateTime.getTime()
                        );

        dayText.setText(
                getString(R.string.event_field_day, day)
        );
    }

    /**
     * Stores the selected event address.
     */
    public void addAddress(
            String address,
            String selectedPlaceId
    ) {
        addressText.setText(
                getString(R.string.event_field_address, address)
        );

        location = address;
        placeId = selectedPlaceId;
    }

    /**
     * Stores the event attendee limit.
     */
    @Override
    public void addLimit(Integer limit) {
        attendeeLimit = limit;

        if (limit == null) {
            limitText.setText(R.string.ui_attendee_limit_none);
        } else {
            limitText.setText(getString(R.string.event_field_limit, limit));
        }
    }

    /**
     * Stores the event description.
     */
    @Override
    public void addDescription(String description) {
        this.description = description;

        descriptionText.setText(
                getString(R.string.event_field_description, description)
        );
    }

    /**
     * Creates the unpublished draft event through EventRepository.
     *
     * After Firestore creates the event, the poster is uploaded separately
     * through EventMediaRepository.
     */
    public void addEvent(Event event) {
        setCreationInProgress(true);

        eventRepository
                .createDraftEvent(event)
                .addOnSuccessListener(createdEventId -> {
                    eventId = createdEventId;
                    event.setEventID(createdEventId);

                    uploadEventPoster(event);
                })
                .addOnFailureListener(error -> {
                    setCreationInProgress(false);

                    Log.e(
                            "Firestore",
                            "Failed to create draft event",
                            error
                    );

                    Toast.makeText(
                            OrganizerAddEventActivity.this,
                            R.string.event_create_failed,
                            Toast.LENGTH_SHORT
                    ).show();
                });
    }

    /**
     * Uploads the selected poster and stores its download URL on the draft
     * event document.
     */
    private void uploadEventPoster(Event event) {
        eventMediaRepository
                .uploadEventPoster(
                        event.getEventID(),
                        event.getEventPoster()
                )
                .onSuccessTask(downloadUrl -> {
                    event.setEventPoster(downloadUrl);

                    return eventRepository
                            .updateEventPoster(
                                    event.getEventID(),
                                    downloadUrl
                            );
                })
                .addOnSuccessListener(unused -> {
                    eventReadyForQrSetup = event.getEventID();
                    posterReadyForQrSetup = selectedImage;
                    openQrSetupWhenReady();
                })
                .addOnFailureListener(error -> {
                    Log.e(
                            "EventMedia",
                            "Failed to upload or save event poster",
                            error
                    );

                    // The draft exists by this point. Clean it up before
                    // letting the organizer try creating the event again.
                    eventRepository.deleteDraftEvent(event.getEventID())
                            .addOnCompleteListener(cleanup -> {
                                if (!cleanup.isSuccessful()) {
                                    Log.e("EventCleanup",
                                            "Failed to discard incomplete draft",
                                            cleanup.getException());
                                }
                                setCreationInProgress(false);
                                Toast.makeText(
                                        OrganizerAddEventActivity.this,
                                        cleanup.isSuccessful()
                                                ? R.string.event_poster_save_failed
                                                : R.string.event_poster_cleanup_failed,
                                        Toast.LENGTH_LONG
                                ).show();
                            });
                });
    }

    /**
     * Navigates after both the draft is saved and the permission prompt has
     * been answered (or no runtime permission request was necessary).
     */
    private void openQrSetupWhenReady() {
        if (notificationPermissionPending || eventReadyForQrSetup == null) {
            return;
        }

        String readyEventId = eventReadyForQrSetup;
        Uri readyPoster = posterReadyForQrSetup;
        eventReadyForQrSetup = null;
        posterReadyForQrSetup = null;
        switchActivities(readyEventId, readyPoster);
    }

    /**
     * Opens the QR selection screen after draft creation is complete.
     */
    public void switchActivities(
            String eventId,
            Uri selectedImage
    ) {
        Intent intent =
                new Intent(
                        OrganizerAddEventActivity.this,
                        OrganizerNewOrReuseQR.class
                )
                        .setData(selectedImage)
                        .setFlags(
                                Intent.FLAG_GRANT_READ_URI_PERMISSION
                        );

        intent.putExtra(
                "EventId",
                eventId
        );

        startActivity(intent);
        finish();
    }

}
