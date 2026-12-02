package com.example.mergefault;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.ListView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import com.example.mergefault.data.EventMediaRepository;
import com.example.mergefault.data.EventRepository;

import java.util.ArrayList;

/**
 * Allows organizers to reuse QR codes left behind by previously deleted events.
 */
public class OrganizerReuseQR extends AppCompatActivity {

    private String eventId;
    private Uri selectedImage;

    private EventMediaRepository eventMediaRepository;
    private EventRepository eventRepository;

    private QRArrayAdapter qrArrayAdapter;
    private ListView prevQRListView;
    private Button cancelButton;
    private ImageView homeButton;
    private boolean operationInProgress;

    private final ArrayList<String> reusableEventIds = new ArrayList<>();

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.organizer_reuse_qr);

        prevQRListView = findViewById(R.id.prevQRListView);
        homeButton = findViewById(R.id.imageView);
        cancelButton = findViewById(R.id.cancelButton);

        Intent intent = getIntent();
        eventId = intent.getStringExtra("EventId");
        selectedImage = intent.getData();

        eventRepository = new EventRepository();
        eventMediaRepository = new EventMediaRepository();

        qrArrayAdapter = new QRArrayAdapter(
                this,
                reusableEventIds
        );
        prevQRListView.setAdapter(qrArrayAdapter);

        loadReusableQrCodes();

        prevQRListView.setOnItemClickListener(
                (parent, view, position, id) -> {
                    if (selectedImage == null) {
                        Toast.makeText(
                                OrganizerReuseQR.this,
                                "Event poster is unavailable",
                                Toast.LENGTH_SHORT
                        ).show();
                        return;
                    }

                    reuseQrCode(reusableEventIds.get(position));
                }
        );

        homeButton.setOnClickListener(v -> {
            if (operationInProgress) {
                return;
            }
            operationInProgress = true;
            setInteractionEnabled(false);

            eventRepository
                    .deleteDraftEvent(eventId)
                    .addOnSuccessListener(unused -> {
                        Intent homeIntent = new Intent(
                                OrganizerReuseQR.this,
                                OrganizerHomeActivity.class
                        );
                        homeIntent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP
                                | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                        startActivity(homeIntent);
                        finish();
                    })
                    .addOnFailureListener(error -> {
                        Log.e("EventCleanup", "Failed to delete draft event", error);
                        Toast.makeText(this,
                                "Couldn't discard event draft; please try again",
                                Toast.LENGTH_LONG).show();
                        operationInProgress = false;
                        setInteractionEnabled(true);
                    });
        });

        cancelButton.setOnClickListener(v -> openQrChoiceScreen());

        OnBackPressedCallback onBackPressedCallback =
                new OnBackPressedCallback(true) {
                    @Override
                    public void handleOnBackPressed() {
                        openQrChoiceScreen();
                    }
                };

        getOnBackPressedDispatcher()
                .addCallback(
                        this,
                        onBackPressedCallback
                );
    }

    /**
     * Loads reusable QR IDs through the backend rather than listing Storage
     * directly from Android.
     */
    private void loadReusableQrCodes() {
        prevQRListView.setEnabled(false);

        eventRepository
                .listReusableQrIds(eventId)
                .addOnSuccessListener(eventIds -> {
                    reusableEventIds.clear();
                    reusableEventIds.addAll(eventIds);
                    qrArrayAdapter.notifyDataSetChanged();
                    prevQRListView.setEnabled(true);
                })
                .addOnFailureListener(error -> {
                    prevQRListView.setEnabled(true);

                    Log.e(
                            "QrReuse",
                            "Failed to load reusable QR codes",
                            error
                    );

                    Toast.makeText(
                            OrganizerReuseQR.this,
                            "Failed to load reusable QR codes",
                            Toast.LENGTH_SHORT
                    ).show();
                });
    }

    /**
     * Reserves the old QR ID before uploading its poster, then asks the backend
     * to publish the reused event and remove the temporary source draft.
     */
    private void reuseQrCode(String reusedEventId) {
        if (operationInProgress) {
            return;
        }
        operationInProgress = true;
        setInteractionEnabled(false);

        eventRepository
                .prepareQrReuse(
                        eventId,
                        reusedEventId
                )
                .onSuccessTask(unused ->
                        eventMediaRepository.uploadEventPoster(
                                reusedEventId,
                                selectedImage
                        )
                )
                .onSuccessTask(downloadUrl ->
                        eventRepository.finalizeQrReuse(
                                eventId,
                                reusedEventId,
                                downloadUrl
                        )
                )
                .addOnSuccessListener(unused -> {
                    Intent shareIntent = new Intent(
                            OrganizerReuseQR.this,
                            OrganizerShareQR.class
                    );

                    shareIntent.putExtra(
                            "EventId",
                            reusedEventId
                    );
                    shareIntent.putExtra(
                            "ParentActivity",
                            "OrganizerReuseQR"
                    );

                    startActivity(shareIntent);
                    finish();
                })
                .addOnFailureListener(error ->
                        eventRepository
                                .cancelQrReuse(
                                        eventId,
                                        reusedEventId
                                )
                                .addOnCompleteListener(cleanupTask -> {
                                    if (!cleanupTask.isSuccessful()) {
                                        Log.e(
                                                "QrReuse",
                                                "Failed to clean QR reuse reservation",
                                                cleanupTask.getException()
                                        );
                                    }

                                    Log.e(
                                            "QrReuse",
                                            "Failed to reuse QR code",
                                            error
                                    );

                                    Toast.makeText(
                                            OrganizerReuseQR.this,
                                            "Failed to reuse QR code",
                                            Toast.LENGTH_SHORT
                                    ).show();

                                    operationInProgress = false;
                                    setInteractionEnabled(true);
                                    loadReusableQrCodes();
                                })
                );
    }

    /**
     * Returns to the New / Reuse choice while preserving the poster URI and
     * organizer context needed if the organizer chooses reuse again.
     */
    private void openQrChoiceScreen() {
        // An in-flight reservation/publication must not be abandoned by Back.
        if (operationInProgress) {
            return;
        }
        Intent intent = new Intent(
                OrganizerReuseQR.this,
                OrganizerNewOrReuseQR.class
        );

        if (selectedImage != null) {
            intent.setData(selectedImage)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        }

        intent.putExtra("EventId", eventId);

        startActivity(intent);
        finish();
    }

    private void setInteractionEnabled(boolean enabled) {
        prevQRListView.setEnabled(enabled);
        cancelButton.setEnabled(enabled);
        homeButton.setEnabled(enabled);
    }
}
