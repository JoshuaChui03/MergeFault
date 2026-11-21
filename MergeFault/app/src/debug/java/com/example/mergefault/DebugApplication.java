package com.example.mergefault;

import android.app.Application;

import com.example.mergefault.data.DemoAdminRepository;

/**
 * Debug-only application that routes Firebase data access to local emulators.
 */
public class DebugApplication extends Application {

    @Override
    public void onCreate() {
        super.onCreate();
        FirebaseEmulatorConfig.configure();
        // A force-close skips the normal admin logout callback. Revoke any
        // restored admin claim before a fresh password unlock is permitted.
        DemoAdminRepository.revokeStaleAdminOnProcessStart();
    }
}
