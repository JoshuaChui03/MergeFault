package com.example.mergefault;

import android.content.Intent;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.widget.AdapterView;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.ListView;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import com.example.mergefault.data.EventRepository;
import com.google.firebase.firestore.ListenerRegistration;


import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Objects;

/**
 * This Activity displays all of the organizer's current events
 * which are clickable and lead to a new page for more options to be done to the selected event
 */
public class OrganizerViewEventsActivity extends AppCompatActivity {
    private ImageView homeButton;
    private ListView createdEventsList;
    private Button cancelButton;
    private EventArrayAdapter eventArrayAdapter;
    private ArrayList<Event> createdEvents;
    private EventRepository eventRepository;
    private ListenerRegistration eventsListenerRegistration;
    private String organizerId;
    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.organizer_my_events);

        // Get the necessary objects from the UI
        homeButton = findViewById(R.id.imageView);
        cancelButton = findViewById(R.id.cancelButton);
        createdEventsList = findViewById(R.id.myEventListView);

        // Receive organizerId from the previous activity
        Intent recieverIntent = getIntent();
        organizerId = recieverIntent.getStringExtra("OrganizerID");

        // Set up events array adapter and link it to the listview
        createdEvents = new ArrayList<Event>();
        eventArrayAdapter = new EventArrayAdapter(this, createdEvents);
        createdEventsList.setAdapter(eventArrayAdapter);

        // Shared repository handles all Firestore access for events.
        eventRepository = new EventRepository();

        // Listen for event changes through the repository instead of accessing Firestore directly.
        eventsListenerRegistration = eventRepository.listenToEvents(
                new EventRepository.EventsListener() {
                    @Override
                    public void onEventsChanged(List<Event> events) {
                        createdEvents.clear();
                        Date currentTime = new Date();

                        for (Event event : events) {
                            if (event.getDateTime() == null) {
                                Log.w(
                                        "Firestore",
                                        "Skipping event with no DateTime: " + event.getEventID()
                                );
                                continue;
                            }

                            if (currentTime.before(event.getDateTime().getTime())) {
                                if (Objects.equals(event.getOrganizerId(), organizerId)) {
                                    createdEvents.add(event);
                                }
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
                        Log.e("Firestore", "Failed to listen for events", error);
                    }
                });

        // Set click listener for the Logo
        homeButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                // Start OrganizerHomeActivity to go back to to organizer home
                Intent intent = new Intent(OrganizerViewEventsActivity.this, OrganizerHomeActivity.class);
                startActivity(intent);
                finish();
            }
        });

        // Set click listener for the event list
        createdEventsList.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
                Event selectedEvent = (Event) createdEventsList.getItemAtPosition(position);
                // Start OrganizerEventOptions to go see more options
                Intent intent = new Intent(OrganizerViewEventsActivity.this, OrganizerEventOptions.class);
                // Passing selected event id and unique identifier for the organizer's device through intent
                intent.putExtra("EventId", selectedEvent.getEventID());
                intent.putExtra("OrganizerID", organizerId);
                startActivity(intent);
                finish();
            }
        });

        // Set click listener for the cancel button
        cancelButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                // Start OrganizerHomeActivity to go back to to organizer home
                Intent intent = new Intent(OrganizerViewEventsActivity.this, OrganizerHomeActivity.class);
                startActivity(intent);
                finish();
            }
        });

        // Set what happens when back button is pressed
        OnBackPressedCallback onBackPressedCallback = new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                // Start OrganizerHomeActivity to go back to to organizer home
                Intent intent = new Intent(OrganizerViewEventsActivity.this, OrganizerHomeActivity.class);
                startActivity(intent);
                finish();
            }
        };
        OrganizerViewEventsActivity.this.getOnBackPressedDispatcher().addCallback(this, onBackPressedCallback);
    }

    @Override
    protected void onDestroy() {
        if (eventsListenerRegistration != null) {
            eventsListenerRegistration.remove();
        }
        super.onDestroy();
    }
}
