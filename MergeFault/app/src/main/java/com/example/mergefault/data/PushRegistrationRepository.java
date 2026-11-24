package com.example.mergefault.data;

import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.functions.FirebaseFunctions;
import com.google.firebase.messaging.FirebaseMessaging;

import java.util.Collections;

/**
 * Uploads the FCM token to a UID-owned, server-managed registration document.
 * Event-topic subscriptions remain in MessagingRepository during migration.
 */
public class PushRegistrationRepository {
    private final AuthRepository authRepository = new AuthRepository();
    private final FirebaseMessaging messaging = FirebaseMessaging.getInstance();
    private final FirebaseFunctions functions = FirebaseFunctions.getInstance();

    /** Register the installation's current token after Auth is established. */
    public Task<Void> registerCurrentToken() {
        return messaging.getToken().onSuccessTask(this::registerToken);
    }

    /** Register a newly issued token using the current authenticated UID. */
    public Task<Void> registerToken(String token) {
        if (token == null || token.isEmpty()) {
            return Tasks.forException(new IllegalArgumentException(
                    "FCM registration token must not be empty"));
        }
        return authRepository.getOrCreateUserId()
                .onSuccessTask(uid -> functions
                        .getHttpsCallable("registerPushToken")
                        .call(Collections.singletonMap("token", token)))
                .continueWith(task -> {
                    if (!task.isSuccessful()) {
                        Exception error = task.getException();
                        if (error != null) {
                            throw error;
                        }
                        throw new IllegalStateException(
                                "Failed to register FCM token");
                    }
                    return (Void) null;
                });
    }
}
