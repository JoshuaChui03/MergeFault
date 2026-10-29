package com.example.mergefault;

import android.app.Application;

import androidx.test.runner.AndroidJUnitRunner;

import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.FirebaseFirestoreSettings;
import com.google.firebase.firestore.MemoryCacheSettings;
import com.google.firebase.storage.FirebaseStorage;

/**
 * Configures instrumentation tests to use the local Firestore emulator.
 *
 * The Android emulator reaches the host machine through 10.0.2.2.
 */
public class FirestoreTestRunner extends AndroidJUnitRunner {

    @Override
    public void callApplicationOnCreate(Application app) {
        super.callApplicationOnCreate(app);

        FirebaseStorage storage = FirebaseStorage.getInstance();
        storage.useEmulator("10.0.2.2", 9199);

        FirebaseFirestore firestore = FirebaseFirestore.getInstance();
        firestore.useEmulator("10.0.2.2", 8080);

        FirebaseFirestoreSettings settings =
                new FirebaseFirestoreSettings.Builder(
                        firestore.getFirestoreSettings()
                )
                        .setLocalCacheSettings(
                                MemoryCacheSettings.newBuilder().build()
                        )
                        .build();

        firestore.setFirestoreSettings(settings);

    }
}