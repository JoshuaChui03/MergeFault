package com.example.mergefault.data;

import androidx.annotation.Nullable;

import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.auth.AuthResult;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;

/**
 * Provides the application's Firebase Authentication identity.
 *
 * Lotus Events currently uses anonymous authentication so every installation
 * receives a Firebase UID without requiring a sign-up screen. The UID can then
 * be used by Firestore and Storage security rules to establish ownership.
 */
public class AuthRepository {

    private final FirebaseAuth auth;

    public AuthRepository() {
        auth = FirebaseAuth.getInstance();
    }

    /**
     * Returns the existing Firebase UID or creates an anonymous account when
     * this installation has not authenticated yet.
     *
     * @return task containing the authenticated Firebase UID
     */
    public Task<String> getOrCreateUserId() {
        FirebaseUser currentUser = auth.getCurrentUser();

        if (currentUser != null) {
            return Tasks.forResult(currentUser.getUid());
        }

        return auth
                .signInAnonymously()
                .continueWith(task -> {
                    if (!task.isSuccessful()) {
                        Exception error = task.getException();

                        if (error != null) {
                            throw error;
                        }

                        throw new IllegalStateException(
                                "Anonymous authentication failed"
                        );
                    }

                    AuthResult result = task.getResult();
                    FirebaseUser user =
                            result != null ? result.getUser() : null;

                    if (user == null) {
                        throw new IllegalStateException(
                                "Firebase Auth returned no user"
                        );
                    }

                    return user.getUid();
                });
    }

    /**
     * Returns the current authenticated Firebase UID when a session already
     * exists.
     */
    @Nullable
    public String getCurrentUserId() {
        FirebaseUser currentUser = auth.getCurrentUser();
        return currentUser != null ? currentUser.getUid() : null;
    }
}
