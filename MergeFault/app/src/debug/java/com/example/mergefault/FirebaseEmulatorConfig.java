package com.example.mergefault;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.FirebaseFirestoreSettings;
import com.google.firebase.firestore.MemoryCacheSettings;
import com.google.firebase.functions.FirebaseFunctions;
import com.google.firebase.storage.FirebaseStorage;

/**
 * Configures debug builds to use Firebase services running on the host machine.
 *
 * Android emulators reach the host machine through 10.0.2.2.
 */
public final class FirebaseEmulatorConfig {

    private static final String EMULATOR_HOST = "10.0.2.2";
    private static final int AUTH_PORT = 9099;
    private static final int FIRESTORE_PORT = 8080;
    private static final int FUNCTIONS_PORT = 5001;
    private static final int STORAGE_PORT = 9199;

    private static boolean configured;

    private FirebaseEmulatorConfig() {
    }

    public static synchronized void configure() {
        if (configured) {
            return;
        }

        FirebaseAuth.getInstance().useEmulator(EMULATOR_HOST, AUTH_PORT);
        FirebaseFunctions.getInstance().useEmulator(
                EMULATOR_HOST,
                FUNCTIONS_PORT
        );
        FirebaseStorage.getInstance().useEmulator(EMULATOR_HOST, STORAGE_PORT);

        FirebaseFirestore firestore = FirebaseFirestore.getInstance();
        firestore.useEmulator(EMULATOR_HOST, FIRESTORE_PORT);

        FirebaseFirestoreSettings settings =
                new FirebaseFirestoreSettings.Builder(
                        firestore.getFirestoreSettings()
                )
                        .setLocalCacheSettings(
                                MemoryCacheSettings.newBuilder().build()
                        )
                        .build();

        firestore.setFirestoreSettings(settings);
        configured = true;
    }
}
