package com.example.mergefault;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.ListView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import com.example.mergefault.data.EventMediaRepository;
import com.example.mergefault.data.EventRepository;
import com.google.firebase.firestore.ListenerRegistration;

import java.util.ArrayList;
import java.util.List;

/**
 * This activity allows organizers to reuse a QR code from an expired event.
 */
public class OrganizerReuseQR extends AppCompatActivity {

    private String eventId;
    private Uri selectedImage;

    private EventMediaRepository eventMediaRepository;
    private EventRepository eventRepository;
    private ListenerRegistration eventListenerRegistration;

    private QRArrayAdapter qrArrayAdapter;
    private ListView prevQRListView;
    private Button cancelButton;
    private ImageView homeButton;

    private ArrayList<String> checkInQRList;
    private ArrayList<String> eventIdList;
    private ArrayList<String> expiredEventIdList;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.organizer_reuse_qr);

        // Get UI references.
        prevQRListView = findViewById(R.id.prevQRListView);
        homeButton = findViewById(R.id.imageView);
        cancelButton = findViewById(R.id.cancelButton);

        // Receive the temporary draft event ID and poster URI.
        Intent intent = getIntent();
        eventId = intent.getStringExtra("EventId");
        selectedImage = intent.getData();

        eventRepository = new EventRepository();
        eventMediaRepository = new EventMediaRepository();

        checkInQRList = new ArrayList<>();
        eventIdList = new ArrayList<>();
        expiredEventIdList = new ArrayList<>();

        qrArrayAdapter = new QRArrayAdapter(
                this,
                expiredEventIdList
        );
        prevQRListView.setAdapter(qrArrayAdapter);

        /*
         * Listen to events through EventRepository.
         *
         * Any check-in QR stored in Firebase Storage whose event ID is not
         * currently present in Firestore is considered reusable.
         */
        eventListenerRegistration =
                eventRepository.listenToEvents(
                        new EventRepository.EventsListener() {

                            @Override
                            public void onEventsChanged(List<Event> events) {
                                eventIdList.clear();

                                for (Event event : events) {
                                    eventIdList.add(
                                            event.getEventID()
                                    );
                                }

                                eventMediaRepository
                                        .listCheckInQrEventIds()
                                        .addOnSuccessListener(
                                                qrEventIds -> {
                                                    checkInQRList.clear();
                                                    checkInQRList.addAll(
                                                            qrEventIds
                                                    );

                                                    expiredEventIdList.clear();
                                                    expiredEventIdList.addAll(
                                                            checkInQRList
                                                    );

                                                    // Remove QR IDs belonging
                                                    // to active events.
                                                    expiredEventIdList.removeAll(
                                                            eventIdList
                                                    );

                                                    qrArrayAdapter
                                                            .notifyDataSetChanged();
                                                }
                                        )
                                        .addOnFailureListener(
                                                storageError ->
                                                        Log.e(
                                                                "EventMedia",
                                                                "Failed to list reusable QR codes",
                                                                storageError
                                                        )
                                        );
                            }

                            @Override
                            public void onError(Exception error) {
                                Log.e(
                                        "Firestore",
                                        "Failed to listen for events",
                                        error
                                );
                            }
                        }
                );

        /*
         * Reuse a QR ID for the new event.
         *
         * The poster is first uploaded under the reused event ID. Once that
         * succeeds, EventRepository atomically writes the published event under
         * the reused ID and deletes the temporary draft document.
         */
        prevQRListView.setOnItemClickListener(
                (parent, view, position, id) -> {

                    String selectedEventId =
                            expiredEventIdList.get(position);

                    // Prevent multiple selections while the operation runs.
                    prevQRListView.setEnabled(false);

                    eventMediaRepository
                            .uploadEventPoster(
                                    selectedEventId,
                                    selectedImage
                            )
                            .onSuccessTask(
                                    downloadUrl ->
                                            eventRepository
                                                    .replaceDraftWithReusedQr(
                                                            eventId,
                                                            selectedEventId,
                                                            downloadUrl
                                                    )
                            )
                            .addOnSuccessListener(
                                    unused -> {
                                        /*
                                         * The draft Firestore document has
                                         * already been removed by the
                                         * repository. Remove only its old
                                         * poster from Storage here.
                                         */
                                        eventMediaRepository
                                                .deleteEventPoster(eventId)
                                                .addOnFailureListener(
                                                        error ->
                                                                Log.e(
                                                                        "EventMedia",
                                                                        "Failed to delete draft poster",
                                                                        error
                                                                )
                                                );

                                        Intent shareIntent =
                                                new Intent(
                                                        OrganizerReuseQR.this,
                                                        OrganizerShareQR.class
                                                );

                                        shareIntent.putExtra(
                                                "EventId",
                                                selectedEventId
                                        );

                                        shareIntent.putExtra(
                                                "ParentActivity",
                                                "OrganizerReuseQR"
                                        );

                                        startActivity(shareIntent);
                                        finish();
                                    }
                            )
                            .addOnFailureListener(
                                    error -> {
                                        prevQRListView.setEnabled(true);

                                        Log.e(
                                                "Firestore",
                                                "Failed to reuse QR code",
                                                error
                                        );

                                        Toast.makeText(
                                                OrganizerReuseQR.this,
                                                "Failed to reuse QR code",
                                                Toast.LENGTH_SHORT
                                        ).show();
                                    }
                            );
                }
        );

        // Return home and discard the unfinished draft.
        homeButton.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {

                        eventMediaRepository
                                .deleteEventPoster(eventId)
                                .addOnFailureListener(
                                        error ->
                                                Log.e(
                                                        "EventMedia",
                                                        "Failed to delete draft poster",
                                                        error
                                                )
                                );

                        eventRepository
                                .deleteDraftEvent(eventId)
                                .addOnFailureListener(
                                        error ->
                                                Log.e(
                                                        "Firestore",
                                                        "Failed to delete draft event",
                                                        error
                                                )
                                );

                        Intent homeIntent =
                                new Intent(
                                        OrganizerReuseQR.this,
                                        OrganizerHomeActivity.class
                                );

                        startActivity(homeIntent);
                        finish();
                    }
                }
        );

        // Return to the New / Reuse QR selection screen.
        cancelButton.setOnClickListener(
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {

                        Intent cancelIntent =
                                new Intent(
                                        OrganizerReuseQR.this,
                                        OrganizerNewOrReuseQR.class
                                );

                        cancelIntent.putExtra(
                                "EventId",
                                eventId
                        );

                        startActivity(cancelIntent);
                        finish();
                    }
                }
        );

        OnBackPressedCallback onBackPressedCallback =
                new OnBackPressedCallback(true) {

                    @Override
                    public void handleOnBackPressed() {

                        Intent backIntent =
                                new Intent(
                                        OrganizerReuseQR.this,
                                        OrganizerNewOrReuseQR.class
                                );

                        backIntent.putExtra(
                                "EventId",
                                eventId
                        );

                        startActivity(backIntent);
                        finish();
                    }
                };

        getOnBackPressedDispatcher()
                .addCallback(
                        this,
                        onBackPressedCallback
                );
    }

    /**
     * Remove the Firestore listener when this screen is destroyed so it does
     * not continue receiving updates after the Activity has gone away.
     */
    @Override
    protected void onDestroy() {
        super.onDestroy();

        if (eventListenerRegistration != null) {
            eventListenerRegistration.remove();
        }
    }
}