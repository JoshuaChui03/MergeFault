package com.example.mergefault;

import android.content.Intent;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.ListView;
import android.widget.TextView;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import com.example.mergefault.data.AttendeeRepository;

import java.util.ArrayList;
import java.util.List;

/**
 * This activity displays the list of attendees for an event to the organizer.
 * It also provides functionality to count the number of attendees who have checked in or signed up for the event.
 */
public class OrganizerAttendeeList extends AppCompatActivity{
    private AttendeeRepository attendeeRepository;
    private AttendeeRepository.Subscription attendeeSubscription;
    private String eventId;
    private String organizerId;
    private ArrayList<Attendee> attendees;
    private AttendeeArrayAdapter attendeeArrayAdapter;
    private ListView attendeeList;
    private TextView checkInText;
    private TextView signUpText;
    private Button cancelButton;
    private ImageView homeButton;
    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState){
        super.onCreate(savedInstanceState);
        setContentView(R.layout.organizer_attendee_list);

        // Get all the necessary objects from the UI
        attendeeList = findViewById(R.id.myEventListView);
        checkInText = findViewById(R.id.checkInCountText);
        signUpText = findViewById(R.id.signUpCountText);
        cancelButton = findViewById(R.id.cancelButton);
        homeButton = findViewById(R.id.imageView);

        // Receive organizerId and eventId from previous activity
        Intent receiverIntent = getIntent();
        eventId = receiverIntent.getStringExtra("EventId");
        organizerId = receiverIntent.getStringExtra("OrganizerID");

        // Access attendee data through the shared repository.
        attendeeRepository = new AttendeeRepository();

        // Set up attendee array adapter and link it to the listview
        attendees = new ArrayList<Attendee>();
        attendeeArrayAdapter = new AttendeeArrayAdapter(this,attendees,"organizer");
        attendeeList.setAdapter(attendeeArrayAdapter);

        // Keep event attendee membership synchronized through the repository.
        attendeeSubscription = attendeeRepository.listenToEventAttendees(
                eventId,
                new AttendeeRepository.EventAttendeeListListener() {
                    @Override
                    public void onAttendeesChanged(
                            List<Attendee> updatedAttendees,
                            int checkInCount,
                            int signUpCount
                    ) {
                        attendees.clear();
                        attendees.addAll(updatedAttendees);
                        attendeeArrayAdapter.notifyDataSetChanged();

                        checkInText.setText(
                                "Check-in Count: " + checkInCount
                        );
                        signUpText.setText(
                                "Sign-up Count: " + signUpCount
                        );
                    }

                    @Override
                    public void onError(Exception error) {
                        Log.e(
                                "Firestore",
                                "Failed to listen for event attendees",
                                error
                        );
                    }
                }
        );

        // Set click listener for the Logo
        homeButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                // Start OrganizerAttendeeList to go see the event's attendee list
                Intent intent = new Intent(OrganizerAttendeeList.this, OrganizerHomeActivity.class);
                startActivity(intent);
                finish();
            }
        });

        // Set what happens when back button is pressed
        OnBackPressedCallback callback = new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                Intent intent = new Intent(OrganizerAttendeeList.this, OrganizerEventOptions.class);
                intent.putExtra("EventId", eventId);
                intent.putExtra("OrganizerID", organizerId);
                startActivity(intent);
                finish();
            }
        };
        OrganizerAttendeeList.this.getOnBackPressedDispatcher().addCallback(this, callback);

        // Set click listener for the "Cancel" button
        cancelButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent intent = new Intent(OrganizerAttendeeList.this, OrganizerEventOptions.class);
                intent.putExtra("EventId", eventId);
                intent.putExtra("OrganizerID", organizerId);
                startActivity(intent);
                finish();
            }
        });
    }

    @Override
    protected void onDestroy() {
        if (attendeeSubscription != null) {
            attendeeSubscription.remove();
        }

        super.onDestroy();
    }

}
