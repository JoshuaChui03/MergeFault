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
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import com.example.mergefault.data.EventRepository;
import com.google.firebase.firestore.CollectionReference;
import com.google.firebase.firestore.EventListener;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.FirebaseFirestoreException;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.QueryDocumentSnapshot;
import com.google.firebase.firestore.QuerySnapshot;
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
    private SharedPreferences sharedPreferences;
    private ListView signedUpEventsList;
    private EventArrayAdapter eventArrayAdapter;
    private ArrayList<Event> signedUpEventDataList;
    private CollectionReference attendeeRef;
    private EventRepository eventRepository;
    private ListenerRegistration eventsListenerRegistration;
    private ImageView homeIcon;
    private Button cancelButton;
    private ImageView notificationButton;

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

        // Get shared preferences from device
        sharedPreferences = getSharedPreferences("UserProfile", MODE_PRIVATE);

        // Profile data remains attendee-specific; event data is handled by EventRepository.
        attendeeRef = FirebaseFirestore.getInstance().collection("attendees");
        eventRepository = new EventRepository();

        // Loads profile image
        loadProfileImage();

        // Set up events array adapter and link it to the listview
        signedUpEventDataList = new ArrayList<Event>();
        eventArrayAdapter = new EventArrayAdapter(this, signedUpEventDataList);
        signedUpEventsList.setAdapter(eventArrayAdapter);

        // Listen for event changes through the repository.
        eventsListenerRegistration = eventRepository.listenToEvents(
                new EventRepository.EventsListener() {
                    @Override
                    public void onEventsChanged(List<Event> events) {
                        signedUpEventDataList.clear();
                        eventArrayAdapter.notifyDataSetChanged();

                        Date currentTime = new Date();
                        String attendeeId = sharedPreferences.getString(
                                "attendeeId",
                                null
                        );

                        if (attendeeId == null) {
                            return;
                        }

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
                                        .isAttendeeSignedUp(
                                                event.getEventID(),
                                                attendeeId
                                        )
                                        .addOnSuccessListener(isSignedUp -> {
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

        // Set click listener for notification icon
        notificationButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent intent = new Intent(AttendeeSignedUpEventsActivity.this, AttendeeNotifications.class);
                startActivity(intent);

            }
        });

        // Set click listener for Logo
        homeIcon.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent intent = new Intent(AttendeeSignedUpEventsActivity.this, AttendeeHomeActivity.class);
                startActivity(intent);
                finish();
            }
        });

        // Set click listener for "Cancel" button
        cancelButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent intent = new Intent(AttendeeSignedUpEventsActivity.this, AttendeeHomeActivity.class);
                startActivity(intent);
                finish();
            }
        });

        // Set what happens if the back button is pressed
        OnBackPressedCallback onBackPressedCallback = new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                Intent intent = new Intent(AttendeeSignedUpEventsActivity.this, AttendeeHomeActivity.class);
                startActivity(intent);
                finish();
            }
        };
        AttendeeSignedUpEventsActivity.this.getOnBackPressedDispatcher().addCallback(this, onBackPressedCallback);

        // Set click listener signed up event list
        signedUpEventsList.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
                String selectedEventId = signedUpEventDataList.get(position).getEventID();
                Intent intent = new Intent(AttendeeSignedUpEventsActivity.this, AttendeeViewEventDetailsActivity.class);
                intent.putExtra("eventId", selectedEventId);
                startActivity(intent);
                finish();
            }
        });

        // Set click listener profile icon
        profileImageView.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent intent = new Intent(AttendeeSignedUpEventsActivity.this, AttendeeEditProfileActivity.class);
                startActivityForResult(intent,0);
            }
        });
    }

    /**
     * loads the profile image from the saved user profile
     */
    private void loadProfileImage() {
        attendeeRef.addSnapshotListener(new EventListener<QuerySnapshot>() {
            @Override
            public void onEvent(@Nullable QuerySnapshot value, @Nullable FirebaseFirestoreException error) {
                for (QueryDocumentSnapshot doc : value) {
                    if (doc.getId().equals(sharedPreferences.getString("attendeeId", null))) {
                        if (doc.getString("AttendeeProfile") != null) {
                            Picasso.get().load(doc.getString("AttendeeProfile")).into(profileImageView);

                        }
                    }
                }
            }
        });
    }

    @Override
    protected void onDestroy() {
        if (eventsListenerRegistration != null) {
            eventsListenerRegistration.remove();
        }
        super.onDestroy();
    }

    /**
     * This method handles what happens after a activity result is made
     * @param requestCode The integer request code originally supplied to
     *                    startActivityForResult(), allowing you to identify who this
     *                    result came from.
     * @param resultCode The integer result code returned by the child activity
     *                   through its setResult().
     * @param data An Intent, which can return result data to the caller
     *               (various data can be attached to Intent "extras").
     *
     */
    @Override
    protected void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode == RESULT_OK) {
            // Reload the profile image if changes were made
            loadProfileImage();
        }
    }
}
