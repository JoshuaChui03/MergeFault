package com.example.mergefault;

import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.drawable.BitmapDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.FileProvider;

import com.example.mergefault.data.EventMediaRepository;
import com.google.android.gms.tasks.Task;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;

/**
 * Activity for sharing QR codes with organizers.
 */
public class OrganizerShareQR extends AppCompatActivity {
    private ImageView checkInQRImageView, promoteQRImageView;
    private Button cancelButton, shareCheckInButton, sharePromoteButton, shareBothButton;
    private ImageView homeButton;
    private String eventId;
    private String parentActivity;
    private EventMediaRepository eventMediaRepository;
    private Bitmap checkInBitmap;
    private Bitmap promoteBitmap;
    private Uri checkInUri;
    private Uri promoteUri;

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
        parentActivity = intent.getStringExtra("ParentActivity");

        // QR reuse already finalized the event. This is its completion screen,
        // whereas an existing event opened from Event Options needs Back.
        if ("OrganizerReuseQR".equals(parentActivity)) {
            cancelButton.setText(R.string.action_done);
        }

        eventMediaRepository = new EventMediaRepository();

        loadQrCode(eventMediaRepository.getCheckInQrBytes(eventId), checkInQRImageView, true);
        loadQrCode(eventMediaRepository.getPromotionQrBytes(eventId), promoteQRImageView, false);

        // Set click listener for the Logo
        homeButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openOrganizerHome();
            }
        });

        // Set click listener for the "Share Check-In QR" button
        shareCheckInButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (checkInUri != null) {
                    shareQRCode(checkInUri);
                } else {
                    Toast.makeText(OrganizerShareQR.this, R.string.qr_image_generate_failed, Toast.LENGTH_SHORT).show();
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
                    Toast.makeText(OrganizerShareQR.this, R.string.qr_image_generate_failed, Toast.LENGTH_SHORT).show();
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
                    Toast.makeText(OrganizerShareQR.this, R.string.qr_image_generate_failed, Toast.LENGTH_SHORT).show();
                }
            }
        });

        // A Share QR opened from Event Options should return to that existing screen.
        // A Share QR opened after QR reuse has no live Event Options beneath it.
        cancelButton.setOnClickListener(v -> returnToParent());

        OnBackPressedCallback callback = new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                returnToParent();
            }
        };
        getOnBackPressedDispatcher().addCallback(this, callback);
    }

    private void returnToParent() {
        if ("OrganizerEventOptions".equals(parentActivity)) {
            finish();
        } else {
            openOrganizerHome();
        }
    }

    private void openOrganizerHome() {
        Intent intent = new Intent(this, OrganizerHomeActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        startActivity(intent);
        finish();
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
            Toast.makeText(OrganizerShareQR.this, getString(R.string.qr_code_creation_failed, e.getMessage()), Toast.LENGTH_SHORT).show();
        }
        return contentUri;
    }

    /**
     * Share the QR code bitmap via an intent
     * @param contentUri This is the uri that will be shared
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

    /**
     * Downloads a QR code directly from Firebase Storage and prepares it for sharing.
     */
    private void loadQrCode(
            Task<byte[]> qrTask,
            ImageView imageView,
            boolean isCheckInQr
    ) {
        qrTask
                .addOnSuccessListener(bytes -> {
                    Bitmap bitmap = BitmapFactory.decodeByteArray(
                            bytes,
                            0,
                            bytes.length
                    );

                    if (bitmap == null) {
                        Toast.makeText(
                                OrganizerShareQR.this,
                                R.string.qr_image_load_failed,
                                Toast.LENGTH_SHORT
                        ).show();
                        return;
                    }

                    imageView.setImageBitmap(bitmap);

                    if (isCheckInQr) {
                        checkInBitmap = bitmap;
                        checkInUri = bitmapToUri(bitmap);
                    } else {
                        promoteBitmap = bitmap;
                        promoteUri = bitmapToUri(bitmap);
                    }
                })
                .addOnFailureListener(error ->
                        Toast.makeText(
                                OrganizerShareQR.this,
                                R.string.qr_image_load_failed,
                                Toast.LENGTH_SHORT
                        ).show()
                );
    }
}
