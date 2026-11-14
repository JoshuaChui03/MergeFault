package com.example.mergefault;

import android.app.AlertDialog;
import android.content.Intent;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.widget.AdapterView;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.ListView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import com.example.mergefault.data.AttendeeRepository;

import java.util.ArrayList;
import java.util.List;

/**
 * This activity shows a list of events in real time on the firebase currently and the admin can delete or view each of them
 */
public class AdminManageProfiles extends AppCompatActivity{
    private AttendeeRepository attendeeRepository;
    private AttendeeRepository.Subscription attendeeSubscription;
    private ArrayList<Attendee> attendees;
    private AttendeeArrayAdapter attendeeArrayAdapter;
    private ListView attendeeList;
    private Button cancelButton;
    private ImageView homeButton;
    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState){
        super.onCreate(savedInstanceState);
        setContentView(R.layout.admin_manage_profiles);

        // Get the necessary objects from the UI
        attendeeList = findViewById(R.id.profileLinearLayout);
        cancelButton = findViewById(R.id.cancelButton);
        homeButton = findViewById(R.id.imageView);

        // Access attendee data through the shared repository.
        attendeeRepository = new AttendeeRepository();

        // Set up image attendee adapter and link it to the listview
        attendees = new ArrayList<Attendee>();
        attendeeArrayAdapter = new AttendeeArrayAdapter(this,attendees,"admin");
        attendeeList.setAdapter(attendeeArrayAdapter);

        // Keep admin-only actions in the Activity so the adapter remains reusable.
        attendeeList.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
                Attendee attendee = attendees.get(position);

                new AlertDialog.Builder(AdminManageProfiles.this)
                        .setTitle("Remove Profile")
                        .setMessage("Are you sure you want to remove this profile?")
                        .setNegativeButton("Cancel", null)
                        .setPositiveButton("Remove", (dialog, which) ->
                                deleteAttendee(attendee)
                        )
                        .show();
            }
        });

        // Keep the displayed profile list synchronized through the repository.
        attendeeSubscription = attendeeRepository.listenToAttendees(
                new AttendeeRepository.AttendeeListListener() {
                    @Override
                    public void onAttendeesChanged(
                            List<Attendee> updatedAttendees
                    ) {
                        attendees.clear();
                        attendees.addAll(updatedAttendees);
                        attendeeArrayAdapter.notifyDataSetChanged();
                    }

                    @Override
                    public void onError(Exception error) {
                        Log.e(
                                "Firestore",
                                "Failed to listen for attendee profiles",
                                error
                        );
                    }
                }
        );

        // Set click listener for the "Cancel" button
        cancelButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent intent = new Intent(AdminManageProfiles.this, AdminHomeActivity.class);
                startActivity(intent);
                finish();
            }
        });

        // Set what happens when back button is pressed
        OnBackPressedCallback onBackPressedCallback = new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                Intent intent = new Intent(AdminManageProfiles.this, AdminHomeActivity.class);
                startActivity(intent);
                finish();
            }
        };
        AdminManageProfiles.this.getOnBackPressedDispatcher().addCallback(this, onBackPressedCallback);

        // Set click listener for the Logo
        homeButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent intent = new Intent(AdminManageProfiles.this, AdminHomeActivity.class);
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

    /**
     * Deletes an attendee profile through the shared attendee repository.
     */
    private void deleteAttendee(Attendee attendee) {
        attendeeRepository
                .deleteAttendeeForAdminDebug(attendee.getAttendeeId())
                .addOnSuccessListener(unused -> {
                    Toast.makeText(
                            AdminManageProfiles.this,
                            "Profile deleted successfully",
                            Toast.LENGTH_SHORT
                    ).show();
                    Log.d("Firestore", "Attendee profile deleted successfully");
                })
                .addOnFailureListener(error -> {
                    Log.e("Firestore", "Failed to delete attendee profile", error);
                    Toast.makeText(
                            AdminManageProfiles.this,
                            "Could not delete profile",
                            Toast.LENGTH_SHORT
                    ).show();
                });
    }
}
