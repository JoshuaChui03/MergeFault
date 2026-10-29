package com.example.mergefault;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.journeyapps.barcodescanner.ScanContract;
import com.journeyapps.barcodescanner.ScanOptions;

import java.util.Objects;

/**
 * Activity for scanning QR codes using the device's camera.
 */
public class QRCodeScannerActivity extends AppCompatActivity {

    private String callerActivity;

    private final ActivityResultLauncher<ScanOptions> barcodeLauncher =
            registerForActivityResult(
                    new ScanContract(),
                    result -> {
                        String contents = result.getContents();

                        if (contents == null) {
                            Toast.makeText(
                                    this,
                                    "Scan cancelled",
                                    Toast.LENGTH_LONG
                            ).show();

                            setResult(RESULT_CANCELED);
                            finish();
                            return;
                        }

                        Intent resultIntent = new Intent();

                        if (Objects.equals(callerActivity, "Main")) {
                            resultIntent.putExtra("AdminKey", contents);
                        } else {
                            int separatorIndex = contents.indexOf(".");

                            if (separatorIndex <= 0
                                    || separatorIndex == contents.length() - 1) {
                                Toast.makeText(
                                        this,
                                        "Invalid QR code",
                                        Toast.LENGTH_LONG
                                ).show();

                                setResult(RESULT_CANCELED);
                                finish();
                                return;
                            }

                            String action =
                                    contents.substring(0, separatorIndex);

                            String eventId =
                                    contents.substring(separatorIndex + 1);

                            resultIntent.putExtra("action", action);
                            resultIntent.putExtra("eventId", eventId);
                        }

                        setResult(RESULT_OK, resultIntent);
                        finish();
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
                                    "Camera permission is required",
                                    Toast.LENGTH_LONG
                            ).show();

                            setResult(RESULT_CANCELED);
                            finish();
                        }
                    }
            );

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        Intent receiverIntent = getIntent();
        callerActivity = receiverIntent.getStringExtra("parentActivity");

        if (ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED) {
            initQRCodeScanner();
        } else {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA);
        }
    }

    /**
     * Initializes the QR code scanner.
     */
    private void initQRCodeScanner() {
        ScanOptions options = new ScanOptions();

        options.setDesiredBarcodeFormats(ScanOptions.QR_CODE);
        options.setPrompt("Scan a QR code");

        barcodeLauncher.launch(options);
    }
}