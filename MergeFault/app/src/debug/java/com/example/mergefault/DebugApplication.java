package com.example.mergefault;

import android.app.Application;

/**
 * Debug-only application that routes Firebase data access to local emulators.
 */
public class DebugApplication extends Application {

    @Override
    public void onCreate() {
        super.onCreate();
        FirebaseEmulatorConfig.configure();
    }
}
