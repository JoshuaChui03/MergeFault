package com.example.mergefault;

import android.content.Intent;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.widget.AdapterView;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.ListView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import com.example.mergefault.data.AttendeeRepository;
import com.example.mergefault.data.AuthRepository;
import com.example.mergefault.data.EventRepository;
import com.squareup.picasso.Picasso;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/**
 * This activity displays all currently signed up events for attendees
 * Attendees can view the list of signed up events and click on them to view event details or withdraw
 */
public class AttendeeSignedUpEventsActivity extends AppCompatActivity {
    private ImageView profileImageView;
    private ListView signedUpEventsList;
    private EventArrayAdapter eventArrayAdapter;
    private ArrayList<Event> signedUpEventDataList;
    private AttendeeRepository attendeeRepository;
    private EventRepository eventRepository;
    private EventRepository.Subscription eventsListenerRegistration;
    private int listGeneration;
    private ImageView homeIcon;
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
        setContentView(R.layout.attendee_signed_up_events);

        // Get the necessary objects from the UI
        profileImageView = findViewById(R.id.pfpImageView);
        signedUpEventsList = findViewById(R.id.myEventListView);
        homeIcon = findViewById(R.id.imageView);
        profileImageView = findViewById(R.id.pfpImageView);
        cancelButton = findViewById(R.id.cancelButton);
        notificationButton = findViewById(R.id.notifBellImageView);
        NotificationBellHelper.bind(notificationButton);

        attendeeRepository = new AttendeeRepository();
        eventRepository = new EventRepository();

        // Loads profile image
        loadProfileImage();

        // Set up events array adapter and link it to the listview
        signedUpEventDataList = new ArrayList<Event>();
        eventArrayAdapter = new EventArrayAdapter(this, signedUpEventDataList);
        signedUpEventsList.setAdapter(eventArrayAdapter);

        // Set click listener for notification icon
        notificationButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent intent = new Intent(AttendeeSignedUpEventsActivity.this, AttendeeNotifications.class);
                intent.putExtra(AttendeeNotifications.EXTRA_HOME_ROLE,
                        AttendeeNotifications.ROLE_ATTENDEE);
                startActivity(intent);

            }
        });

        // Logo returns to the existing Attendee Home.
        homeIcon.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent intent = new Intent(AttendeeSignedUpEventsActivity.this, AttendeeHomeActivity.class);
                intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                startActivity(intent);
                finish();
            }
        });

        // Back closes My Events and reveals the existing Attendee Home.
        cancelButton.setOnClickListener(v -> finish());

        // Set click listener signed up event list
        signedUpEventsList.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
                String selectedEventId = signedUpEventDataList.get(position).getEventID();
                Intent intent = new Intent(AttendeeSignedUpEventsActivity.this, AttendeeViewEventDetailsActivity.class);
                intent.putExtra("eventId", selectedEventId);
                startActivity(intent);
            }
        });

        // Set click listener profile icon
        profileImageView.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent intent = new Intent(AttendeeSignedUpEventsActivity.this, AttendeeEditProfileActivity.class);
                editProfileLauncher.launch(intent);
            }
        });
    }

    /**
     * loads the profile image from the saved user profile
     */
    private void loadProfileImage() {
        String attendeeId = new AuthRepository().getCurrentUserId();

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
    protected void onResume() {
        super.onResume();
        int generation = ++listGeneration;
        listenToSignedUpEvents(generation);
    }

    private void listenToSignedUpEvents(int generation) {
        // Restart this listener whenever My Events becomes visible again.
        // Membership changes (such as Withdraw) do not update event documents.
        eventsListenerRegistration = eventRepository.listenToPublishedEvents(
                new EventRepository.EventsListener() {
                    @Override
                    public void onEventsChanged(List<Event> events) {
                        if (generation != listGeneration) {
                            return;
                        }
                        signedUpEventDataList.clear();
                        eventArrayAdapter.notifyDataSetChanged();

                        Date currentTime = new Date();
                        for (Event event : events) {
                            if (event.getDateTime() == null) {
                                Log.w(
                                        "Firestore",
                                        "Skipping event with no DateTime: " +
                                                event.getEventID()
                                );
                                continue;
                            }

                            if (currentTime.before(event.getDateTime().getTime())) {
                                eventRepository
                                        .isAttendeeSignedUp(event.getEventID())
                                        .addOnSuccessListener(isSignedUp -> {
                                            if (generation != listGeneration) {
                                                return;
                                            }
                                            if (isSignedUp) {
                                                signedUpEventDataList.add(event);
                                                eventArrayAdapter
                                                        .notifyDataSetChanged();
                                            }
                                        })
                                        .addOnFailureListener(error ->
                                                Log.e(
                                                        "Firestore",
                                                        "Failed to check event sign-up",
                                                        error
                                                )
                                        );
                            }
                        }
                    }

                    @Override
                    public void onError(Exception error) {
                        if (generation != listGeneration) {
                            return;
                        }
                        Log.e(
                                "Firestore",
                                "Failed to listen for events",
                                error
                        );
                    }
                });

    }

    @Override
    protected void onPause() {
        // Stop the old list while a details/profile screen is open. Reopening
        // My Events re-queries membership, including any withdrawals.
        listGeneration++;
        if (eventsListenerRegistration != null) {
            eventsListenerRegistration.remove();
            eventsListenerRegistration = null;
        }
        super.onPause();
    }

}
