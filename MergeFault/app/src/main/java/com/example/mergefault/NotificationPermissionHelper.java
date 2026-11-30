package com.example.mergefault;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;

/**
 * Android system permission is separate from Firestore notification preferences.
 * A disabled system permission prevents push alerts, not in-app inbox history.
 */
public final class NotificationPermissionHelper {
    private NotificationPermissionHelper() {
    }

    /** Android 13+ requires POST_NOTIFICATIONS at runtime. */
    public static boolean needsPermissionRequest(Context context) {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && ContextCompat.checkSelfPermission(context,
                        Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED;
    }

    /** Also detects app notifications disabled in system Settings on older devices. */
    public static boolean canDisplayNotifications(Context context) {
        return !needsPermissionRequest(context)
                && NotificationManagerCompat.from(context).areNotificationsEnabled();
    }

    /** Explain why a signed-up attendee or organizer may not see push alerts. */
    public static void showDisabledToast(Context context) {
        Toast.makeText(context,
                "Android alerts are off; updates are still saved in the app",
                Toast.LENGTH_LONG).show();
    }

    /** Only the user can change the Android system notification permission. */
    public static void showSettingsDialog(Activity activity) {
        new AlertDialog.Builder(activity)
                .setTitle("Android notifications are off")
                .setMessage("In-app notification history still works. "
                        + "To see system alerts, enable notifications for MergeFault "
                        + "in Android Settings.")
                .setPositiveButton("Open Settings", (dialog, which) -> {
                    Intent intent;
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        intent = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS);
                        intent.putExtra(Settings.EXTRA_APP_PACKAGE,
                                activity.getPackageName());
                    } else {
                        intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
                        intent.setData(Uri.parse("package:" + activity.getPackageName()));
                    }
                    activity.startActivity(intent);
                })
                .setNegativeButton("Not now", null)
                .show();
    }
}
