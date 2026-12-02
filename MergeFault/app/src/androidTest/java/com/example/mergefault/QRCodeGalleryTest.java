package com.example.mergefault;

import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.assertion.ViewAssertions.matches;
import static androidx.test.espresso.matcher.ViewMatchers.isDisplayed;
import static androidx.test.espresso.matcher.ViewMatchers.withId;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.fail;

import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.MultiFormatWriter;
import com.google.zxing.NotFoundException;
import com.google.zxing.common.BitMatrix;

import org.junit.Test;
import org.junit.runner.RunWith;

/** Verifies the gallery scanner entry point and PNG QR decoding. */
@RunWith(AndroidJUnit4.class)
public class QRCodeGalleryTest {

    @Test
    public void scannerOffersCameraAndGalleryChoices() {
        Intent intent = new Intent(
                InstrumentationRegistry.getInstrumentation().getTargetContext(),
                QRCodeScannerActivity.class);
        intent.putExtra("parentActivity", "AttendeeHome");
        try (ActivityScenario<QRCodeScannerActivity> ignored = ActivityScenario.launch(intent)) {
            onView(withId(R.id.qrScanCameraButton)).check(matches(isDisplayed()));
            onView(withId(R.id.qrScanGalleryButton)).check(matches(isDisplayed()));
        }
    }

    @Test
    public void decodesPromotionQrImage() throws Exception {
        Bitmap bitmap = makeQr("Promotion.demo-event-1");
        try {
            assertEquals("Promotion.demo-event-1", QRCodeImageDecoder.decode(bitmap));
        } finally {
            bitmap.recycle();
        }
    }

    @Test
    public void decodesCheckInQrImage() throws Exception {
        Bitmap bitmap = makeQr("CheckIn.demo-event-1");
        try {
            assertEquals("CheckIn.demo-event-1", QRCodeImageDecoder.decode(bitmap));
        } finally {
            bitmap.recycle();
        }
    }

    @Test
    public void rejectsImageWithoutQrCode() throws Exception {
        Bitmap blank = Bitmap.createBitmap(400, 400, Bitmap.Config.ARGB_8888);
        blank.eraseColor(Color.WHITE);
        try {
            QRCodeImageDecoder.decode(blank);
            fail("Expected a blank image to contain no QR code");
        } catch (NotFoundException expected) {
            // An unrelated image should not be interpreted as a QR code.
        } finally {
            blank.recycle();
        }
    }

    private Bitmap makeQr(String contents) throws Exception {
        BitMatrix matrix = new MultiFormatWriter()
                .encode(contents, BarcodeFormat.QR_CODE, 400, 400);
        Bitmap bitmap = Bitmap.createBitmap(400, 400, Bitmap.Config.ARGB_8888);
        for (int y = 0; y < 400; y++) {
            for (int x = 0; x < 400; x++) {
                bitmap.setPixel(x, y, matrix.get(x, y) ? Color.BLACK : Color.WHITE);
            }
        }
        return bitmap;
    }
}
