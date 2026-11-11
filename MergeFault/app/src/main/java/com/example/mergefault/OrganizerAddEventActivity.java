package com.example.mergefault;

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

import com.example.mergefault.data.EventMediaRepository;
import com.example.mergefault.data.EventRepository;
import com.google.android.gms.tasks.OnCompleteListener;
import com.google.android.gms.tasks.Task;
import com.google.android.libraries.places.api.model.AutocompletePrediction;
import com.google.android.libraries.places.widget.PlaceAutocomplete;
import com.google.android.libraries.places.widget.PlaceAutocompleteActivity;
import com.google.firebase.messaging.FirebaseMessaging;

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
    private String organizerId;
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
    private EventMediaRepository eventMediaRepository;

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

        Intent receiverIntent = getIntent();
        organizerId = receiverIntent.getStringExtra("OrganizerID");

        eventRepository = new EventRepository();
        eventMediaRepository = new EventMediaRepository();

        homeButton.setOnClickListener(v -> {
            Intent intent = new Intent(
                    OrganizerAddEventActivity.this,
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

        editLimitButton.setOnClickListener(v ->
                new AddLimitFragment().show(
                        getSupportFragmentManager(),
                        "Add Limit"
                )
        );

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
                        "Please enter all required info",
                        Toast.LENGTH_SHORT
                ).show();

                return;
            }

            if (!currentTime.before(dateTime.getTime())) {
                Toast.makeText(
                        getApplicationContext(),
                        "Selected time has passed",
                        Toast.LENGTH_SHORT
                ).show();

                return;
            }

            Event event = new Event(
                    eventName,
                    organizerId,
                    location,
                    dateTime,
                    attendeeLimit,
                    selectedImage,
                    description,
                    geoLocSwitch.isChecked(),
                    null,
                    placeId
            );

            addEvent(event);
        });

        OnBackPressedCallback callback =
                new OnBackPressedCallback(true) {
                    @Override
                    public void handleOnBackPressed() {
                        Intent intent =
                                new Intent(
                                        OrganizerAddEventActivity.this,
                                        OrganizerHomeActivity.class
                                );

                        startActivity(intent);
                        finish();
                    }
                };

        getOnBackPressedDispatcher()
                .addCallback(this, callback);

        cancelButton.setOnClickListener(v -> {
            Intent intent =
                    new Intent(
                            OrganizerAddEventActivity.this,
                            OrganizerHomeActivity.class
                    );

            startActivity(intent);
            finish();
        });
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
                "Time: " + time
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
                "Day: " + day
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
                "Address: " + address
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

        limitText.setText(
                "Limit: " + limit
        );
    }

    /**
     * Stores the event description.
     */
    @Override
    public void addDescription(String description) {
        this.description = description;

        descriptionText.setText(
                "Description: " + description
        );
    }

    /**
     * Creates the unpublished draft event through EventRepository.
     *
     * After Firestore creates the event, the poster is uploaded separately
     * through EventMediaRepository.
     */
    public void addEvent(Event event) {
        createEventButton.setEnabled(false);

        eventRepository
                .createDraftEvent(event)
                .addOnSuccessListener(createdEventId -> {
                    eventId = createdEventId;
                    event.setEventID(createdEventId);

                    uploadEventPoster(event);
                })
                .addOnFailureListener(error -> {
                    createEventButton.setEnabled(true);

                    Log.e(
                            "Firestore",
                            "Failed to create draft event",
                            error
                    );

                    Toast.makeText(
                            OrganizerAddEventActivity.this,
                            "Failed to create event",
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
                .addOnSuccessListener(unused ->
                        switchActivities(
                                event.getEventID(),
                                selectedImage
                        )
                )
                .addOnFailureListener(error -> {
                    createEventButton.setEnabled(true);

                    Log.e(
                            "EventMedia",
                            "Failed to upload or save event poster",
                            error
                    );

                    Toast.makeText(
                            OrganizerAddEventActivity.this,
                            "Failed to save event poster",
                            Toast.LENGTH_SHORT
                    ).show();
                });
    }

    /**
     * Opens the QR selection screen after draft creation is complete.
     */
    public void switchActivities(
            String eventId,
            Uri selectedImage
    ) {
        subscribeOrganizer();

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

        intent.putExtra(
                "OrganizerID",
                organizerId
        );

        startActivity(intent);
        finish();
    }

    /**
     * Subscribes this organizer device to notifications for the event.
     */
    public void subscribeOrganizer() {
        String topic =
                eventId + "_organizer";

        FirebaseMessaging
                .getInstance()
                .subscribeToTopic(topic)
                .addOnCompleteListener(
                        new OnCompleteListener<Void>() {
                            @Override
                            public void onComplete(
                                    @NonNull Task<Void> task
                            ) {
                                if (!task.isSuccessful()) {
                                    Exception error =
                                            task.getException();

                                    if (error != null) {
                                        Log.e(
                                                "OrganizerSubscribe",
                                                "Failed to subscribe to topic",
                                                error
                                        );
                                    }
                                }
                            }
                        }
                );
    }
}