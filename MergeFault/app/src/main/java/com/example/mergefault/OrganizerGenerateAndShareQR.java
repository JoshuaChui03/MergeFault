package com.example.mergefault;

import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.BitmapDrawable;
import android.net.Uri;
import android.util.Log;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.FileProvider;

import com.example.mergefault.data.EventMediaRepository;
import com.example.mergefault.data.EventRepository;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.MultiFormatWriter;
import com.google.zxing.common.BitMatrix;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.Objects;

/**
 * Activity for generating and sharing QR codes with organizers.
 */
public class OrganizerGenerateAndShareQR extends AppCompatActivity {
    private ImageView checkInQRImageView, promoteQRImageView;
    private Button cancelButton, shareCheckInButton, sharePromoteButton, shareBothButton;
    private ImageView homeButton;
    private String eventId;
    private EventMediaRepository eventMediaRepository;
    private EventRepository eventRepository;
    private Bitmap checkInBitmap;
    private Bitmap promoteBitmap;
    private Uri checkInUri;
    private Uri promoteUri;
    private boolean setupCompleted;
    private boolean setupFailed;
    private boolean discardingDraft;
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.organizer_share_qr);

        // Get the necessary objects from the UI
        checkInQRImageView = findViewById(R.id.checkInQRImageView);
        promoteQRImageView = findViewById(R.id.promoteQRImageView);
        shareCheckInButton = findViewById(R.id.shareCheckInButton);
        sharePromoteButton = findViewById(R.id.sharePromoteButton);
        shareBothButton = findViewById(R.id.shareBoth);
        cancelButton = findViewById(R.id.cancelButton);
        homeButton = findViewById(R.id.logoImgView);

        // Receive eventId from the previous activity
        Intent intent = getIntent();
        eventId = intent.getStringExtra("EventId");

        eventRepository = new EventRepository();
        eventMediaRepository = new EventMediaRepository();

        // Generate QR codes for event check-in and promotion
        checkInBitmap = generateQRCode("CheckIn." + eventId, checkInQRImageView, "CheckIn");
        promoteBitmap = generateQRCode("Promotion."  + eventId, promoteQRImageView, "Promotion");

        // A new event is not ready to share until QR uploads and the publish
        // command have both succeeded. This screen is a completion step.
        setShareEnabled(false);
        cancelButton.setText(R.string.setup_finishing);
        cancelButton.setEnabled(false);
        homeButton.setEnabled(false);

        if (checkInUri == null || promoteUri == null) {
            onSetupFailed(null);
        } else {
            eventMediaRepository
                    .uploadEventQrCodes(eventId, checkInUri, promoteUri)
                    .onSuccessTask(unused -> eventRepository.publishEvent(eventId))
                    .addOnSuccessListener(unused -> {
                        setupCompleted = true;
                        setShareEnabled(true);
                        cancelButton.setText(R.string.action_done);
                        cancelButton.setEnabled(true);
                        homeButton.setEnabled(true);
                    })
                    .addOnFailureListener(this::onSetupFailed);
        }

        // Set click listener for the "Share Check-In" button
        shareCheckInButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (checkInUri != null) {
                    shareQRCode(checkInUri);
                } else {
                    Toast.makeText(OrganizerGenerateAndShareQR.this, R.string.qr_image_generate_failed, Toast.LENGTH_SHORT).show();
                }
            }
        });

        // Set click listener for the "Share Promotional QR" button
        sharePromoteButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (promoteUri != null) {
                    shareQRCode(promoteUri);
                } else {
                    Toast.makeText(OrganizerGenerateAndShareQR.this, R.string.qr_image_generate_failed, Toast.LENGTH_SHORT).show();
                }
            }
        });

        // Set click listener for the "Share Both" button
        shareBothButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Uri combinedUri = combineBitmaps(checkInQRImageView, promoteQRImageView);
                if (combinedUri != null) {
                    shareQRCode(combinedUri);
                } else {
                    Toast.makeText(OrganizerGenerateAndShareQR.this, R.string.qr_image_generate_failed, Toast.LENGTH_SHORT).show();
                }
            }
        });

        // After publication, both the logo and Done return to the existing
        // organizer menu. On failure, either action discards the draft first.
        homeButton.setOnClickListener(v -> leaveQrSetup());
        cancelButton.setOnClickListener(v -> leaveQrSetup());

        OnBackPressedCallback callback = new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                leaveQrSetup();
            }
        };
        getOnBackPressedDispatcher().addCallback(this, callback);
    }

    private void setShareEnabled(boolean enabled) {
        shareCheckInButton.setEnabled(enabled);
        sharePromoteButton.setEnabled(enabled);
        shareBothButton.setEnabled(enabled);
    }

    private void onSetupFailed(Exception error) {
        if (error != null) {
            Log.e("EventSetup", "Failed to publish event", error);
        }
        setupFailed = true;
        cancelButton.setText(R.string.action_discard);
        cancelButton.setEnabled(true);
        homeButton.setEnabled(true);
        Toast.makeText(this,
                R.string.event_setup_failed_message,
                Toast.LENGTH_LONG).show();
    }

    private void leaveQrSetup() {
        if (discardingDraft) {
            return;
        }
        if (setupCompleted) {
            openOrganizerHome();
        } else if (setupFailed) {
            discardUnpublishedDraft();
        } else {
            Toast.makeText(this, R.string.event_setup_finishing, Toast.LENGTH_SHORT).show();
        }
    }

    private void discardUnpublishedDraft() {
        discardingDraft = true;
        cancelButton.setEnabled(false);
        homeButton.setEnabled(false);
        eventRepository.deleteDraftEvent(eventId)
                .addOnSuccessListener(unused -> openOrganizerHome())
                .addOnFailureListener(error -> {
                    Log.e("EventCleanup", "Failed to discard QR draft", error);
                    Toast.makeText(this,
                            R.string.draft_discard_failed,
                            Toast.LENGTH_LONG).show();
                    discardingDraft = false;
                    cancelButton.setEnabled(true);
                    homeButton.setEnabled(true);
                });
    }

    private void openOrganizerHome() {
        Intent intent = new Intent(this, OrganizerHomeActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP
                | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        startActivity(intent);
        finish();
    }

    /**
     * Generate a QR code bitmap for the given content and set it to the specified ImageView.
     * @param content    The content to encode into the QR code.
     * @param imageView  The ImageView to display the QR code.
     */
    private Bitmap generateQRCode(String content, ImageView imageView, String type) {
        Bitmap bitmap = null;
        MultiFormatWriter multiFormatWriter = new MultiFormatWriter();
        try {
            String contentString = String.valueOf(content);
            BitMatrix bitMatrix = multiFormatWriter.encode(content, BarcodeFormat.QR_CODE, 400, 400);
            bitmap = toBitmap(bitMatrix);
            imageView.setImageBitmap(bitmap);
            imageView.setVisibility(View.VISIBLE);
            if (Objects.equals(type, "CheckIn")) {
                checkInUri = bitmapToUri(bitmap);
            } else if (Objects.equals(type, "Promotion")) {
                promoteUri = bitmapToUri(bitmap);
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
        return bitmap;
    }

    /**
     * Convert a BitMatrix to a Bitmap.
     * @param matrix The BitMatrix to convert.
     * @return The resulting Bitmap.
     */
    private Bitmap toBitmap(BitMatrix matrix) {
        int width = matrix.getWidth();
        int height = matrix.getHeight();

        int[] pixels = new int[width * height];

        for (int y = 0; y < height; y++) {
            int offset = y * width;

            for (int x = 0; x < width; x++) {
                pixels[offset + x] = matrix.get(x, y)
                        ? android.graphics.Color.BLACK
                        : android.graphics.Color.WHITE;
            }
        }

        Bitmap bitmap = Bitmap.createBitmap(
                width,
                height,
                Bitmap.Config.ARGB_8888
        );

        bitmap.setPixels(
                pixels,
                0,
                width,
                0,
                0,
                width,
                height
        );

        return bitmap;
    }

    /**
     * Combine multiple bitmaps into a single bitmap.
     * @param imageViews ImageViews containing bitmaps to be combined.
     * @return The combined bitmap.
     */
    private Uri combineBitmaps(ImageView... imageViews) {
        Bitmap combinedBitmap = null;
        int totalWidth = 0;
        int maxHeight = 0;

        for (ImageView imageView : imageViews) {
            totalWidth += imageView.getWidth();
            maxHeight = Math.max(maxHeight, imageView.getHeight());
        }

        combinedBitmap = Bitmap.createBitmap(totalWidth, maxHeight, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(combinedBitmap);
        int currentX = 0;

        for (ImageView imageView : imageViews) {
            Bitmap bitmap = ((BitmapDrawable) imageView.getDrawable()).getBitmap();
            canvas.drawBitmap(bitmap, currentX, 0, null);
            currentX += imageView.getWidth();
        }

        return bitmapToUri(combinedBitmap);
    }

    /**
     * This method takes a bitmap and compresses it into a png uri
     * @param bitmap This is the bitmap that's going to be turned into a uri
     * @return Returns a uri created by the method
     */
    private Uri bitmapToUri(Bitmap bitmap) {
        Uri contentUri = null;
        try {
            // Create a temporary file to hold the bitmap
            File tempFile = File.createTempFile("qr_code", ".png", getCacheDir());
            tempFile.deleteOnExit(); // Delete the file when the VM exits

            // Write the bitmap to the temporary file
            FileOutputStream outputStream = new FileOutputStream(tempFile);
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, outputStream);
            outputStream.close();

            // Generate a content URI for the temporary file
            contentUri = FileProvider.getUriForFile(this, "com.example.mergefault.fileprovider", tempFile);

        } catch (IOException e) {
            e.printStackTrace();
            Toast.makeText(OrganizerGenerateAndShareQR.this, getString(R.string.qr_code_creation_failed, e.getMessage()), Toast.LENGTH_SHORT).show();
        }
        return contentUri;
    }

    /**
     * Share the QR code bitmap via an intent
     * @param contentUri This is the uri png that will be shared
     */
    private void shareQRCode(Uri contentUri) {
        // Create a sharing intent
        Intent shareIntent = new Intent(Intent.ACTION_SEND);
        shareIntent.setType("image/png");
        shareIntent.putExtra(Intent.EXTRA_STREAM, contentUri);
        shareIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);

        // Start the chooser for sharing
        startActivity(Intent.createChooser(shareIntent, getString(R.string.share_qr_chooser_title)));
    }
}
