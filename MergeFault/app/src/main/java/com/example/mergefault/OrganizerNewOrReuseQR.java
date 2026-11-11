package com.example.mergefault;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import com.example.mergefault.data.EventMediaRepository;
import com.example.mergefault.data.EventRepository;
import com.google.android.gms.tasks.Tasks;

/**
 * Allows organizers to choose whether to generate new QR codes or reuse
 * existing QR codes for a draft event.
 */
public class OrganizerNewOrReuseQR extends AppCompatActivity {

    private Button generateNewQR;
    private Button reuseQR;
    private Button cancelButton;
    private ImageView homeButton;

    private String eventId;
    private String organizerId;
    private Uri selectedImage;

    private EventRepository eventRepository;
    private EventMediaRepository eventMediaRepository;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.organizer_generate_or_reuse);

        generateNewQR = findViewById(R.id.generateNewButton);
        cancelButton = findViewById(R.id.cancelButton);
        homeButton = findViewById(R.id.logoImgView);
        reuseQR = findViewById(R.id.continueButton);

        Intent intent = getIntent();
        selectedImage = intent.getData();
        eventId = intent.getStringExtra("EventId");
        organizerId = intent.getStringExtra("OrganizerID");

        eventRepository = new EventRepository();
        eventMediaRepository = new EventMediaRepository();

        homeButton.setOnClickListener(v ->
                discardDraftAndOpenHome()
        );

        generateNewQR.setOnClickListener(v -> {
            Intent generateIntent =
                    new Intent(
                            OrganizerNewOrReuseQR.this,
                            OrganizerGenerateAndShareQR.class
                    );

            generateIntent.putExtra(
                    "EventId",
                    eventId
            );

            startActivity(generateIntent);
            finish();
        });

        reuseQR.setOnClickListener(v -> {
            if (selectedImage == null) {
                Toast.makeText(
                        OrganizerNewOrReuseQR.this,
                        "Event poster is unavailable",
                        Toast.LENGTH_SHORT
                ).show();
                return;
            }

            Intent reuseIntent =
                    new Intent(
                            OrganizerNewOrReuseQR.this,
                            OrganizerReuseQR.class
                    )
                            .setData(selectedImage)
                            .addFlags(
                                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                            );

            reuseIntent.putExtra(
                    "EventId",
                    eventId
            );

            startActivity(reuseIntent);
            finish();
        });

        cancelButton.setOnClickListener(v ->
                discardDraftAndOpenAddEvent()
        );

        OnBackPressedCallback callback =
                new OnBackPressedCallback(true) {
                    @Override
                    public void handleOnBackPressed() {
                        discardDraftAndOpenAddEvent();
                    }
                };

        getOnBackPressedDispatcher()
                .addCallback(
                        this,
                        callback
                );
    }

    /**
     * Removes the unfinished draft before returning home.
     */
    private void discardDraftAndOpenHome() {
        setNavigationEnabled(false);

        discardDraft(() -> {
            Intent homeIntent =
                    new Intent(
                            OrganizerNewOrReuseQR.this,
                            OrganizerHomeActivity.class
                    );

            startActivity(homeIntent);
            finish();
        });
    }

    /**
     * Removes the unfinished draft before returning to event creation.
     */
    private void discardDraftAndOpenAddEvent() {
        setNavigationEnabled(false);

        discardDraft(() -> {
            Intent addEventIntent =
                    new Intent(
                            OrganizerNewOrReuseQR.this,
                            OrganizerAddEventActivity.class
                    );

            addEventIntent.putExtra(
                    "OrganizerID",
                    organizerId
            );

            startActivity(addEventIntent);
            finish();
        });
    }

    /**
     * Deletes the draft document and its uploaded poster through repositories.
     */
    private void discardDraft(Runnable onComplete) {
        Tasks.whenAll(
                        eventRepository.deleteDraftEvent(eventId),
                        eventMediaRepository.deleteEventPoster(eventId)
                )
                .addOnCompleteListener(task -> {
                    if (!task.isSuccessful()) {
                        Log.e(
                                "EventCleanup",
                                "Draft cleanup did not fully complete",
                                task.getException()
                        );
                    }

                    onComplete.run();
                });
    }

    /**
     * Prevents duplicate cleanup/navigation actions while deletion is running.
     */
    private void setNavigationEnabled(boolean enabled) {
        generateNewQR.setEnabled(enabled);
        reuseQR.setEnabled(enabled);
        cancelButton.setEnabled(enabled);
        homeButton.setEnabled(enabled);
    }
}
