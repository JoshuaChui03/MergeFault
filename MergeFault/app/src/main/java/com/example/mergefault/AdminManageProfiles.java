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

import com.google.android.gms.tasks.OnSuccessListener;
import com.google.firebase.firestore.CollectionReference;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.EventListener;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.FirebaseFirestoreException;
import com.google.firebase.firestore.QueryDocumentSnapshot;
import com.google.firebase.firestore.QuerySnapshot;

import java.util.ArrayList;
import java.util.List;

/**
 * This activity shows a list of events in real time on the firebase currently and the admin can delete or view each of them
 */
public class AdminManageProfiles extends AppCompatActivity{
    private FirebaseFirestore db;
    private CollectionReference attendeeRef;
    private CollectionReference eventRef;
    private String name;
    private String phoneNum;
    private String emailId;
    private Boolean notificationPref;
    private Boolean geolocationPref;
    private String profImageURL;
    private String attendeeId;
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

        // Get instance and reference to the firebase firestore
        db = FirebaseFirestore.getInstance();
        attendeeRef = db.collection("attendees");
        eventRef = db.collection("events");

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

        // Set up snapshot listener to listen to changes in the attendee collection on firestore and adds the attendees into a list
        attendeeRef.addSnapshotListener(new EventListener<QuerySnapshot>() {
            @Override
            public void onEvent(@Nullable QuerySnapshot value, @Nullable FirebaseFirestoreException error) {
                if (error != null) {
                    Log.e("Firestore", error.toString());
                    return;
                }
                if (value != null) {
                    attendees.clear();
                    for (QueryDocumentSnapshot doc : value){
                        name = doc.getString("AttendeeName");
                        if (doc.getString("AttendeePhoneNumber") != null) {
                            phoneNum = doc.getString("AttendeePhoneNumber");
                        } else {
                            phoneNum = null;
                        }
                        emailId = doc.getString("AttendeeEmail");
                        if (doc.getString("AttendeeProfile") != null) {
                            profImageURL = doc.getString("AttendeeProfile");
                        } else {
                            profImageURL = null;
                        }
                        geolocationPref = doc.getBoolean("geoLocChecked");
                        notificationPref = doc.getBoolean("notifChecked");
                        attendeeId = doc.getId();

                        attendees.add(new Attendee(name, phoneNum, emailId, notificationPref, geolocationPref, profImageURL, attendeeId));
                    }
                } else if (value.isEmpty()) {
                    attendees.clear();
                }
                attendeeArrayAdapter.notifyDataSetChanged();
            }
        });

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

    /**
     * Deletes an attendee profile and removes that attendee from each event they joined.
     */
    private void deleteAttendee(Attendee attendee) {
        DocumentReference attendeeDocRef = attendeeRef.document(attendee.getAttendeeId());

        attendeeDocRef.get().addOnSuccessListener(new OnSuccessListener<DocumentSnapshot>() {
            @Override
            public void onSuccess(DocumentSnapshot documentSnapshot) {
                if (documentSnapshot.get("signedInEvents") != null) {
                    List<String> signedInEvents =
                            (List<String>) documentSnapshot.get("signedInEvents");

                    for (String eventId : signedInEvents) {
                        db.collection("events")
                                .document(eventId)
                                .collection("attendees")
                                .document(attendee.getAttendeeId())
                                .delete()
                                .addOnSuccessListener(unused ->
                                        Log.d("", "deleted profile from all events")
                                );
                    }
                }

                attendeeDocRef.delete().addOnSuccessListener(unused -> {
                    Toast.makeText(
                            AdminManageProfiles.this,
                            "profile deleted successfully",
                            Toast.LENGTH_SHORT
                    ).show();
                    Log.d("", "profile deleted successfully");
                });
            }
        });
    }

}
