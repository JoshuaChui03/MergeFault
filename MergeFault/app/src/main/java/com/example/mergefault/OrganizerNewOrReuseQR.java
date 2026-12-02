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

import com.example.mergefault.data.EventRepository;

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
    private Uri selectedImage;

    private EventRepository eventRepository;
    private boolean discardingDraft;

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

        eventRepository = new EventRepository();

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
        if (discardingDraft) {
            return;
        }
        discardingDraft = true;
        setNavigationEnabled(false);

        discardDraft(() -> {
            Intent homeIntent =
                    new Intent(
                            OrganizerNewOrReuseQR.this,
                            OrganizerHomeActivity.class
                    );

            homeIntent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP
                    | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            startActivity(homeIntent);
            finish();
        });
    }

    /**
     * Removes the unfinished draft before returning to event creation.
     */
    private void discardDraftAndOpenAddEvent() {
        if (discardingDraft) {
            return;
        }
        discardingDraft = true;
        setNavigationEnabled(false);

        discardDraft(() -> {
            Intent addEventIntent =
                    new Intent(
                            OrganizerNewOrReuseQR.this,
                            OrganizerAddEventActivity.class
                    );

            startActivity(addEventIntent);
            finish();
        });
    }

    /**
     * Deletes the unfinished draft and its poster through the trusted backend.
     */
    private void discardDraft(Runnable onComplete) {
        eventRepository
                .deleteDraftEvent(eventId)
                .addOnSuccessListener(unused -> onComplete.run())
                .addOnFailureListener(error -> {
                    Log.e("EventCleanup", "Failed to discard draft", error);
                    Toast.makeText(this,
                            "Couldn't discard event draft; please try again",
                            Toast.LENGTH_LONG).show();
                    discardingDraft = false;
                    setNavigationEnabled(true);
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
