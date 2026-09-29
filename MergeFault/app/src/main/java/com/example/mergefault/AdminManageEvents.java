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
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import com.example.mergefault.data.EventRepository;
import com.google.firebase.firestore.*;
import com.google.firebase.storage.FirebaseStorage;
import com.google.firebase.storage.StorageReference;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;

/**
 * This activity shows a list of events in real time on the firebase currently and the admin can delete or view each of them
 */
public class AdminManageEvents extends AppCompatActivity{
    private EventRepository eventRepository;
    private ListenerRegistration eventsListenerRegistration;
    private ArrayList<Event> eventDataList;
    private EventArrayAdapter eventArrayAdapter;
    private ListView eventsList;
    private Button cancelButton;
    private ImageView homeButton;
    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState){
        super.onCreate(savedInstanceState);
        setContentView(R.layout.admin_manage_events);

        // Get the necessary objects from the UI
        eventsList = findViewById(R.id.myEventListView);
        cancelButton = findViewById(R.id.cancelButton);
        homeButton = findViewById(R.id.imageView);

        // Shared repository handles all Firestore access for events
        eventRepository = new EventRepository();

        // Set up event array adapter and link it to the listview
        eventDataList = new ArrayList<Event>();
        eventArrayAdapter = new EventArrayAdapter(this, eventDataList);
        eventsList.setAdapter(eventArrayAdapter);

        // Listen for event changes through the repository instead of accessing Firestore directly.
        eventsListenerRegistration = eventRepository.listenToEvents(
                new EventRepository.EventsListener() {
                    @Override
                    public void onEventsChanged(List<Event> events) {
                        eventDataList.clear();
                        Date currentTime = Calendar.getInstance().getTime();

                        for (Event event : events) {
                            if (event.getDateTime() != null &&
                                    currentTime.before(event.getDateTime().getTime())) {
                                eventDataList.add(event);
                            } else {
                                eventRepository.deleteEvent(event.getEventID())
                                        .addOnFailureListener(e ->
                                                Log.e(
                                                        "Firestore",
                                                        "Failed to delete expired event",
                                                        e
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

        eventsList.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(
                    AdapterView<?> parent,
                    View view,
                    int position,
                    long id
            ) {
                Event selectedEvent = eventDataList.get(position);

                new AlertDialog.Builder(AdminManageEvents.this)
                        .setTitle("Delete event?")
                        .setMessage(
                                "Are you sure you want to delete \"" +
                                        selectedEvent.getEventName() +
                                        "\"?"
                        )
                        .setNegativeButton("Cancel", null)
                        .setPositiveButton("Delete", (dialog, which) ->
                                eventRepository
                                        .deleteEvent(selectedEvent.getEventID())
                                        .addOnFailureListener(e ->
                                                Log.e(
                                                        "Firestore",
                                                        "Failed to delete event",
                                                        e
                                                )
                                        )
                        )
                        .show();
            }
        });

        // Set click listener for the "Cancel" button
        cancelButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent intent = new Intent(AdminManageEvents.this, AdminHomeActivity.class);
                startActivity(intent);
                finish();
            }
        });

        // Set what happens when back button is pressed
        OnBackPressedCallback onBackPressedCallback = new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                Intent intent = new Intent(AdminManageEvents.this, AdminHomeActivity.class);
                startActivity(intent);
                finish();
            }
        };
        AdminManageEvents.this.getOnBackPressedDispatcher().addCallback(this, onBackPressedCallback);

        // Set click listener for the Logo
        homeButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent intent = new Intent(AdminManageEvents.this, AdminHomeActivity.class);
                startActivity(intent);
                finish();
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

}
