package com.example.mergefault;

import android.app.Activity;
import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import android.content.Intent;
import android.icu.text.DateFormat;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;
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
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.SwitchCompat;
import androidx.fragment.app.DialogFragment;

import com.example.mergefault.data.EventMediaRepository;
import com.example.mergefault.data.EventRepository;
import com.google.android.gms.tasks.Task;
import com.google.android.libraries.places.api.model.Place;
import com.google.android.libraries.places.widget.Autocomplete;
import com.google.android.libraries.places.widget.model.AutocompleteActivityMode;
import com.squareup.picasso.Picasso;

import java.util.Arrays;
import java.util.Calendar;
import java.util.List;

/**
 * Activity where an organizer edits an existing event.
 */
public class OrganizerEditEventActivity extends AppCompatActivity
        implements TimePickerDialog.OnTimeSetListener,
        DatePickerDialog.OnDateSetListener,
        EditLimitFragment.EditLimitDialogListener,
        EditDescriptionFragment.EditDescriptionDialogListener {

    private Button editAddressButton;
    private Button editTimeButton;
    private Button editDateButton;
    private Button editLimitButton;
    private Button editEventButton;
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
    private String organizerId;
    private String location;
    private String placeId;
    private String description;
    private String eventId;

    private Calendar dateTime = Calendar.getInstance();

    private Integer attendeeLimit;
    private Uri selectedImage;
    private Uri downloadUrl;
    private Boolean geoLocOn;

    private Event event;

    private EventRepository eventRepository;
    private EventMediaRepository eventMediaRepository;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.organizer_add_event_details);

        editAddressButton = findViewById(R.id.locationSetButton);
        editAddressButton.setText("Edit Location");

        editTimeButton = findViewById(R.id.timeSetButton);
        editTimeButton.setText("Edit Time");

        editDateButton = findViewById(R.id.datSetButton);
        editDateButton.setText("Edit Day");

        editLimitButton = findViewById(R.id.attendeeLimitSetButton);
        editLimitButton.setText("Edit Limit");

        descriptionButton = findViewById(R.id.descriptionSetButton);
        descriptionButton.setText("Edit Description");

        editEventButton = findViewById(R.id.createEventButton);
        editEventButton.setText("Edit Event");

        cancelButton = findViewById(R.id.cancelButton);
        homeButton = findViewById(R.id.logoImageView);

        eventPosterImageView =
                findViewById(R.id.eventPosterImageView);

        geoLocSwitch =
                findViewById(R.id.switch1);

        addressText =
                findViewById(R.id.locationText);

        limitText =
                findViewById(R.id.attendeeLimitText);

        descriptionText =
                findViewById(R.id.descriptionText);

        eventNameEditText =
                findViewById(R.id.eventNameEditText);

        timeText =
                findViewById(R.id.timeText);

        dayText =
                findViewById(R.id.dayText);

        Intent receiverIntent = getIntent();

        eventId =
                receiverIntent.getStringExtra("EventId");

        organizerId =
                receiverIntent.getStringExtra("OrganizerID");

        eventRepository =
                new EventRepository();

        eventMediaRepository =
                new EventMediaRepository();

        loadEvent();

        homeButton.setOnClickListener(v -> {
            Intent intent =
                    new Intent(
                            OrganizerEditEventActivity.this,
                            OrganizerHomeActivity.class
                    );

            startActivity(intent);
            finish();
        });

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
            List<Place.Field> fields =
                    Arrays.asList(
                            Place.Field.ID,
                            Place.Field.DISPLAY_NAME
                    );

            Intent intent =
                    new Autocomplete.IntentBuilder(
                            AutocompleteActivityMode.OVERLAY,
                            fields
                    ).build(
                            OrganizerEditEventActivity.this
                    );

            startAutocomplete.launch(intent);
        });

        editDateButton.setOnClickListener(v -> {
            DialogFragment datePicker =
                    new DatePickerFragment();

            datePicker.show(
                    getSupportFragmentManager(),
                    "Date Picker"
            );
        });

        editTimeButton.setOnClickListener(v -> {
            DialogFragment timePicker =
                    new TimePickerFragment();

            timePicker.show(
                    getSupportFragmentManager(),
                    "Time Picker"
            );
        });

        editLimitButton.setOnClickListener(v -> {
            Bundle bundle = new Bundle();

            if (attendeeLimit != null) {
                bundle.putString(
                        "attendeeLimit",
                        attendeeLimit.toString()
                );
            }

            EditLimitFragment fragment =
                    new EditLimitFragment();

            fragment.setArguments(bundle);

            fragment.show(
                    getSupportFragmentManager(),
                    "Edit Limit"
            );
        });

        descriptionButton.setOnClickListener(v -> {
            Bundle bundle = new Bundle();

            bundle.putString(
                    "description",
                    description
            );

            EditDescriptionFragment fragment =
                    new EditDescriptionFragment();

            fragment.setArguments(bundle);

            fragment.show(
                    getSupportFragmentManager(),
                    "Edit Description"
            );
        });

        editEventButton.setOnClickListener(v ->
                prepareEventForSave()
        );

        OnBackPressedCallback callback =
                new OnBackPressedCallback(true) {
                    @Override
                    public void handleOnBackPressed() {
                        switchActivities();
                    }
                };

        getOnBackPressedDispatcher()
                .addCallback(
                        this,
                        callback
                );

        cancelButton.setOnClickListener(v ->
                switchActivities()
        );
    }

    /**
     * Loads the event through EventRepository instead of accessing Firestore
     * directly from the Activity.
     */
    private void loadEvent() {
        eventRepository
                .getEvent(eventId)
                .addOnSuccessListener(loadedEvent -> {
                    if (loadedEvent == null) {
                        Toast.makeText(
                                OrganizerEditEventActivity.this,
                                "Event could not be found",
                                Toast.LENGTH_SHORT
                        ).show();

                        return;
                    }

                    event = loadedEvent;

                    eventName =
                            event.getEventName();

                    location =
                            event.getLocation();

                    placeId =
                            event.getPlaceId();

                    description =
                            event.getDescription();

                    attendeeLimit =
                            event.getAttendeeLimit();

                    downloadUrl =
                            event.getEventPoster();

                    geoLocOn =
                            event.getGeoLocOn();

                    if (event.getDateTime() != null) {
                        dateTime =
                                (Calendar)
                                        event.getDateTime()
                                                .clone();
                    }

                    if (organizerId == null) {
                        organizerId =
                                event.getOrganizerId();
                    }

                    populateEventFields();
                })
                .addOnFailureListener(error -> {
                    Log.e(
                            "Firestore",
                            "Failed to load event",
                            error
                    );

                    Toast.makeText(
                            OrganizerEditEventActivity.this,
                            "Failed to load event",
                            Toast.LENGTH_SHORT
                    ).show();
                });
    }

    /**
     * Displays the loaded event data in the edit form.
     */
    private void populateEventFields() {
        if (downloadUrl != null) {
            Picasso.get()
                    .load(downloadUrl)
                    .into(eventPosterImageView);
        }

        addressText.setText(
                "Address: " + location
        );

        dayText.setText(
                "Day: "
                        + DateFormat
                        .getDateInstance(
                                DateFormat.MEDIUM
                        )
                        .format(
                                dateTime.getTime()
                        )
        );

        timeText.setText(
                "Time: "
                        + DateFormat
                        .getPatternInstance(
                                DateFormat.HOUR24_MINUTE
                        )
                        .format(
                                dateTime.getTime()
                        )
        );

        if (attendeeLimit != null) {
            limitText.setText(
                    "Limit: " + attendeeLimit
            );
        } else {
            limitText.setText(
                    "Attendee Limit: None"
            );
        }

        descriptionText.setText(
                "Description: " + description
        );

        eventNameEditText.setText(
                eventName
        );

        geoLocSwitch.setChecked(
                Boolean.TRUE.equals(geoLocOn)
        );
    }

    /**
     * Opens Google Places autocomplete and saves the selected location.
     */
    private final ActivityResultLauncher<Intent> startAutocomplete =
            registerForActivityResult(
                    new ActivityResultContracts.StartActivityForResult(),
                    result -> {
                        if (result.getResultCode()
                                != Activity.RESULT_OK) {
                            return;
                        }

                        Intent intent =
                                result.getData();

                        if (intent == null) {
                            return;
                        }

                        Place place =
                                Autocomplete
                                        .getPlaceFromIntent(
                                                intent
                                        );

                        addAddress(
                                place.getDisplayName(),
                                place.getId()
                        );
                    }
            );

    /**
     * Opens the system photo picker for a replacement event poster.
     */
    private final ActivityResultLauncher<PickVisualMediaRequest> pickMedia =
            registerForActivityResult(
                    new ActivityResultContracts.PickVisualMedia(),
                    uri -> {
                        if (uri != null) {
                            selectedImage = uri;

                            eventPosterImageView
                                    .setImageURI(
                                            selectedImage
                                    );
                        }
                    }
            );

    /**
     * Updates the selected event time.
     */
    @Override
    public void onTimeSet(
            TimePicker view,
            int hourOfDay,
            int minute
    ) {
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

        String time =
                DateFormat
                        .getPatternInstance(
                                DateFormat.HOUR24_MINUTE
                        )
                        .format(
                                dateTime.getTime()
                        );

        timeText.setText(
                "Time: " + time
        );
    }

    /**
     * Updates the selected event date.
     */
    @Override
    public void onDateSet(
            DatePicker view,
            int year,
            int month,
            int dayOfMonth
    ) {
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

        String day =
                DateFormat
                        .getDateInstance(
                                DateFormat.MEDIUM
                        )
                        .format(
                                dateTime.getTime()
                        );

        dayText.setText(
                "Day: " + day
        );
    }

    /**
     * Updates the event location selected by the organizer.
     */
    public void addAddress(
            String address,
            String selectedPlaceId
    ) {
        if (address == null) {
            return;
        }

        addressText.setText(
                "Address: " + address
        );

        location = address;
        placeId = selectedPlaceId;
    }

    /**
     * Updates the event attendee limit.
     */
    @Override
    public void editLimit(Integer limit) {
        attendeeLimit = limit;

        if (limit != null) {
            limitText.setText(
                    "Limit: " + limit
            );
        } else {
            limitText.setText(
                    "Attendee Limit: None"
            );
        }
    }

    /**
     * Updates the event description.
     */
    @Override
    public void editDescription(
            String description
    ) {
        this.description =
                description;

        descriptionText.setText(
                "Description: " + description
        );
    }

    /**
     * Copies the current form values into the loaded Event model before
     * sending it to the repository.
     */
    private void prepareEventForSave() {
        if (event == null) {
            Toast.makeText(
                    getApplicationContext(),
                    "Event is still loading",
                    Toast.LENGTH_SHORT
            ).show();

            return;
        }

        eventName =
                eventNameEditText
                        .getText()
                        .toString()
                        .trim();

        if (eventName.isEmpty()
                || location == null
                || description == null) {

            Toast.makeText(
                    getApplicationContext(),
                    "Please enter all required info",
                    Toast.LENGTH_SHORT
            ).show();

            return;
        }

        event.setEventName(
                eventName
        );

        event.setLocation(
                location
        );

        event.setDateTime(
                dateTime
        );

        event.setAttendeeLimit(
                attendeeLimit
        );

        event.setDescription(
                description
        );

        event.setGeoLocOn(
                geoLocSwitch.isChecked()
        );

        event.setPlaceId(
                placeId
        );

        editEvent();
    }

    /**
     * Saves the event through EventRepository.
     *
     * If the organizer selected a new poster, EventMediaRepository uploads it
     * first and its download URL is placed on the Event before the Firestore
     * update occurs.
     */
    public void editEvent() {
        editEventButton.setEnabled(false);

        Task<Void> saveTask;

        if (selectedImage != null) {
            saveTask =
                    eventMediaRepository
                            .uploadEventPoster(
                                    eventId,
                                    selectedImage
                            )
                            .onSuccessTask(
                                    posterUrl -> {
                                        downloadUrl =
                                                posterUrl;

                                        event.setEventPoster(
                                                posterUrl
                                        );

                                        return eventRepository
                                                .updateEvent(
                                                        event
                                                );
                                    }
                            );
        } else {
            saveTask =
                    eventRepository
                            .updateEvent(
                                    event
                            );
        }

        saveTask
                .addOnSuccessListener(unused ->
                        switchActivities()
                )
                .addOnFailureListener(error -> {
                    editEventButton.setEnabled(true);

                    Log.e(
                            "EventEdit",
                            "Failed to update event",
                            error
                    );

                    Toast.makeText(
                            OrganizerEditEventActivity.this,
                            "Failed to update event",
                            Toast.LENGTH_SHORT
                    ).show();
                });
    }

    /**
     * Returns to the event options screen.
     */
    public void switchActivities() {
        Intent intent =
                new Intent(
                        OrganizerEditEventActivity.this,
                        OrganizerEventOptions.class
                );

        intent.putExtra(
                "EventId",
                eventId
        );

        intent.putExtra(
                "OrganizerID",
                organizerId
        );

        startActivity(intent);
        finish();
    }
}