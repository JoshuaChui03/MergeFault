package com.example.mergefault;

import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.widget.AdapterView;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.ListView;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import com.example.mergefault.data.AttendeeRepository;
import com.example.mergefault.data.EventRepository;
import com.google.firebase.firestore.ListenerRegistration;
import com.squareup.picasso.Picasso;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/**
 * This activity displays the current list of all events posted on the app
 * Attendees can view all event details and sign up to any event
 */
public class AttendeeBrowsePostedEventsActivity extends AppCompatActivity {
    private ImageView profileImageView;
    private SharedPreferences sharedPreferences;
    private ListView eventsList;
    private EventArrayAdapter eventArrayAdapter;
    private ImageView homeIcon;
    private ArrayList<Event> eventDataList;
    private AttendeeRepository attendeeRepository;
    private EventRepository eventRepository;
    private ListenerRegistration eventsListenerRegistration;
    private Button cancelButton;
    private ImageView notificationButton;

    private final ActivityResultLauncher<Intent> editProfileLauncher =
            registerForActivityResult(
                    new ActivityResultContracts.StartActivityForResult(),
                    result -> {
                        if (result.getResultCode() == RESULT_OK) {
                            loadProfileImage();
                        }
                    }
            );

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.attendee_browse_posted_events);

        // Get the necessary objects from the UI
        profileImageView = findViewById(R.id.pfpImageView);
        eventsList = findViewById(R.id.myEventListView);
        homeIcon = findViewById(R.id.imageView);
        cancelButton = findViewById(R.id.cancelButton);
        notificationButton = findViewById(R.id.notifBellImageView);

        // Get shared preferences from device
        sharedPreferences = getSharedPreferences("UserProfile", MODE_PRIVATE);

        attendeeRepository = new AttendeeRepository();
        eventRepository = new EventRepository();

        // Set up events array adapter and link it to the listview
        eventDataList = new ArrayList<Event>();
        eventArrayAdapter = new EventArrayAdapter(this, eventDataList);
        eventsList.setAdapter(eventArrayAdapter);

        // Loads profile image
        loadProfileImage();

        // Listen for event changes through the repository.
        eventsListenerRegistration = eventRepository.listenToPublishedEvents(
                new EventRepository.EventsListener() {
                    @Override
                    public void onEventsChanged(List<Event> events) {
                        eventDataList.clear();
                        Date currentDate = new Date();

                        for (Event event : events) {
                            if (event.getDateTime() == null) {
                                Log.w(
                                        "Firestore",
                                        "Skipping event with no DateTime: " +
                                                event.getEventID()
                                );
                                continue;
                            }

                            if (currentDate.before(event.getDateTime().getTime())) {
                                eventDataList.add(event);
                            } else {
                                eventRepository.deleteEvent(event.getEventID())
                                        .addOnFailureListener(error ->
                                                Log.e(
                                                        "Firestore",
                                                        "Failed to delete expired event",
                                                        error
                                                )
                                        );
                            }
                        }

                        eventArrayAdapter.notifyDataSetChanged();
                    }

                    @Override
                    public void onError(Exception error) {
                        Log.e(
                                "Firestore",
                                "Failed to listen for events",
                                error
                        );
                    }
                });

        // Set click listener for Logo
        homeIcon.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent intent = new Intent(AttendeeBrowsePostedEventsActivity.this, AttendeeHomeActivity.class);
                startActivity(intent);
                finish();
            }
        });

        // Set click listener for the notification icon
        notificationButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent intent = new Intent(AttendeeBrowsePostedEventsActivity.this, AttendeeNotifications.class);
                startActivity(intent);

            }
        });

        // Set click listener for the "Cancel" button
        cancelButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent intent = new Intent(AttendeeBrowsePostedEventsActivity.this, AttendeeHomeActivity.class);
                startActivity(intent);
                finish();
            }
        });

        // Set what happens when back button is pressed
        OnBackPressedCallback onBackPressedCallback = new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                Intent intent = new Intent(AttendeeBrowsePostedEventsActivity.this, AttendeeHomeActivity.class);
                startActivity(intent);
                finish();
            }
        };
        AttendeeBrowsePostedEventsActivity.this.getOnBackPressedDispatcher().addCallback(this, onBackPressedCallback);

        // Set click listener for the event list
        eventsList.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
                String selectedEventId = eventDataList.get(position).getEventID();
                Intent intent = new Intent(AttendeeBrowsePostedEventsActivity.this, AttendeeSignUpActivity.class);
                intent.putExtra("eventId", selectedEventId);
                startActivity(intent);
                finish();
            }
        });

        // Set click listener for the profile icon
        profileImageView.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent intent = new Intent(AttendeeBrowsePostedEventsActivity.this, AttendeeEditProfileActivity.class);
                editProfileLauncher.launch(intent);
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

    @Override
    protected void onDestroy() {
        if (eventsListenerRegistration != null) {
            eventsListenerRegistration.remove();
        }
        super.onDestroy();
    }

}
