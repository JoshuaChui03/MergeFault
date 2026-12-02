package com.example.mergefault;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.ProgressBar;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.google.zxing.NotFoundException;
import com.journeyapps.barcodescanner.ScanContract;
import com.journeyapps.barcodescanner.ScanOptions;

import java.io.IOException;
import java.io.InputStream;
import java.util.Objects;

/**
 * Reads QR codes either from the camera or from an image selected on the device.
 * Both inputs return the same action/eventId result to the calling activity.
 */
public class QRCodeScannerActivity extends AppCompatActivity {

    private String callerActivity;
    private Button cameraButton;
    private Button galleryButton;
    private ProgressBar progressBar;

    private final ActivityResultLauncher<ScanOptions> barcodeLauncher =
            registerForActivityResult(
                    new ScanContract(),
                    result -> {
                        String contents = result.getContents();
                        // Back/cancel in the camera returns to the QR choice screen,
                        // not all the way to Attendee Home.
                        if (contents == null) {
                            return;
                        }

                        // Successful scans return to the caller; invalid codes
                        // leave the choice screen open, like invalid gallery images.
                        returnQrResult(contents);
                    }
            );

    private final ActivityResultLauncher<String> cameraPermissionLauncher =
            registerForActivityResult(
                    new ActivityResultContracts.RequestPermission(),
                    isGranted -> {
                        if (isGranted) {
                            initQRCodeScanner();
                        } else {
                            Toast.makeText(
                                    this,
                                    R.string.qr_camera_permission_required,
                                    Toast.LENGTH_LONG
                            ).show();
                        }
                    }
            );

    // ACTION_GET_CONTENT works with both Photos and Files/Downloads, including
    // QR images received via Quick Share, without a storage permission.
    private final ActivityResultLauncher<String> imagePickerLauncher =
            registerForActivityResult(
                    new ActivityResultContracts.GetContent(),
                    uri -> {
                        if (uri != null) {
                            readQrFromImage(uri);
                        }
                    }
            );

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_qr_code_scanner);

        callerActivity = getIntent().getStringExtra("parentActivity");
        cameraButton = findViewById(R.id.qrScanCameraButton);
        galleryButton = findViewById(R.id.qrScanGalleryButton);
        progressBar = findViewById(R.id.qrScanProgressBar);

        cameraButton.setOnClickListener(view -> startCameraScan());
        galleryButton.setOnClickListener(view -> imagePickerLauncher.launch("image/*"));
        // Both navigation controls return to the existing Attendee Home
        // rather than launching another copy of it.
        View.OnClickListener returnToHome = view -> {
            setResult(RESULT_CANCELED);
            finish();
        };
        findViewById(R.id.qrScanLogo).setOnClickListener(returnToHome);
        findViewById(R.id.qrScanCancelButton).setOnClickListener(returnToHome);
    }

    private void startCameraScan() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
                == PackageManager.PERMISSION_GRANTED) {
            initQRCodeScanner();
        } else {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA);
        }
    }

    /** Starts the existing ZXing camera scanner. */
    private void initQRCodeScanner() {
        ScanOptions options = new ScanOptions();
        options.setDesiredBarcodeFormats(ScanOptions.QR_CODE);
        options.setPrompt(getString(R.string.qr_scan_camera_prompt));
        barcodeLauncher.launch(options);
    }

    /** Decode off the UI thread because gallery images can be large. */
    private void readQrFromImage(Uri uri) {
        setDecoding(true);
        new Thread(() -> {
            String decoded = null;
            int errorMessage = R.string.qr_image_open_failed;
            try {
                Bitmap bitmap = loadSampledBitmap(uri);
                if (bitmap != null) {
                    try {
                        decoded = QRCodeImageDecoder.decode(bitmap);
                        errorMessage = R.string.qr_image_no_code;
                    } catch (NotFoundException notFound) {
                        errorMessage = R.string.qr_image_no_code;
                    } finally {
                        bitmap.recycle();
                    }
                }
            } catch (IOException | SecurityException | IllegalArgumentException error) {
                // A provider may refuse access to a file or return invalid image data.
            }

            final String result = decoded;
            final int message = errorMessage;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                setDecoding(false);
                if (result == null) {
                    Toast.makeText(this, message, Toast.LENGTH_LONG).show();
                } else {
                    // An invalid image keeps this choice screen open for another try.
                    returnQrResult(result);
                }
            });
        }).start();
    }

    /** Read a bounded-size bitmap so high-resolution gallery photos don't cause OOM. */
    private Bitmap loadSampledBitmap(Uri uri) throws IOException {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        try (InputStream input = getContentResolver().openInputStream(uri)) {
            if (input == null) {
                return null;
            }
            BitmapFactory.decodeStream(input, null, bounds);
        }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            return null;
        }

        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inSampleSize = 1;
        while (bounds.outWidth / options.inSampleSize > 2048
                || bounds.outHeight / options.inSampleSize > 2048) {
            options.inSampleSize *= 2;
        }
        try (InputStream input = getContentResolver().openInputStream(uri)) {
            return input == null ? null : BitmapFactory.decodeStream(input, null, options);
        }
    }

    private void setDecoding(boolean decoding) {
        cameraButton.setEnabled(!decoding);
        galleryButton.setEnabled(!decoding);
        progressBar.setVisibility(decoding ? View.VISIBLE : View.GONE);
    }

    /** Share the same QR payload validation and result contract for both sources. */
    private boolean returnQrResult(String contents) {
        Intent resultIntent = new Intent();

        if (Objects.equals(callerActivity, "Main")) {
            resultIntent.putExtra("AdminKey", contents);
        } else {
            int separatorIndex = contents.indexOf('.');
            if (separatorIndex <= 0 || separatorIndex == contents.length() - 1) {
                Toast.makeText(this, R.string.qr_invalid_code, Toast.LENGTH_LONG).show();
                return false;
            }

            String action = contents.substring(0, separatorIndex);
            String eventId = contents.substring(separatorIndex + 1);
            if (!"CheckIn".equals(action) && !"Promotion".equals(action)) {
                Toast.makeText(this, R.string.qr_invalid_code, Toast.LENGTH_LONG).show();
                return false;
            }
            resultIntent.putExtra("action", action);
            resultIntent.putExtra("eventId", eventId);
        }

        setResult(RESULT_OK, resultIntent);
        finish();
        return true;
    }
}
