package com.example.mergefault.data;

import com.example.mergefault.BuildConfig;
import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.functions.FirebaseFunctions;

import java.util.Collections;

/**
 * Emulator-only demo administrator login. Keeps the same anonymous Firebase
 * identity, so leaving admin mode does not abandon UID-owned attendee data.
 * The callable backend validates the password and grants a Firebase Auth claim.
 */
public class DemoAdminRepository {
    // All admin unlocks wait until a restored session's stale role has been
    // revoked. This also avoids a race between startup cleanup and login.
    private static volatile Task<Void> startupRevocation = Tasks.forResult(null);

    /** Best-effort cleanup when a debug app process is restarted. */
    public static synchronized void revokeStaleAdminOnProcessStart() {
        if (!BuildConfig.DEBUG ||
                FirebaseAuth.getInstance().getCurrentUser() == null) {
            return;
        }
        startupRevocation = new DemoAdminRepository().lock();
    }

    private final AuthRepository authRepository = new AuthRepository();
    private final FirebaseFunctions functions = FirebaseFunctions.getInstance();
    private final FirebaseAuth auth = FirebaseAuth.getInstance();

    public Task<Void> unlock(String password) {
        if (!BuildConfig.DEBUG) {
            return Tasks.forException(new SecurityException(
                    "Demo admin access is not available in release builds"));
        }
        return startupRevocation.onSuccessTask(unused ->
                authRepository.getOrCreateUserId()
                        .onSuccessTask(uid -> functions
                                .getHttpsCallable("activateDemoAdmin")
                                .call(Collections.singletonMap(
                                        "password", password)))
                        .onSuccessTask(result -> refreshAndVerify(true)));
    }

    public Task<Void> lock() {
        if (!BuildConfig.DEBUG) {
            return Tasks.forException(new SecurityException(
                    "Demo admin access is not available in release builds"));
        }
        return authRepository.getOrCreateUserId()
                .onSuccessTask(uid -> functions
                        .getHttpsCallable("deactivateDemoAdmin")
                        .call())
                .onSuccessTask(result -> refreshAndVerify(false));
    }

    private Task<Void> refreshAndVerify(boolean expectedAdmin) {
        FirebaseUser user = auth.getCurrentUser();
        if (user == null) {
            return Tasks.forException(new IllegalStateException(
                    "Firebase authentication is not available"));
        }
        // Firebase rules see new claims only after a fresh ID token is issued.
        return user.getIdToken(true).continueWith(task -> {
            if (!task.isSuccessful()) {
                Exception error = task.getException();
                if (error != null) {
                    throw error;
                }
                throw new IllegalStateException("Failed to refresh Auth token");
            }
            Object expiry = task.getResult().getClaims()
                    .get("demoAdminExpiresAt");
            boolean active = Boolean.TRUE.equals(
                    task.getResult().getClaims().get("demoAdmin")) &&
                    expiry instanceof Number &&
                    ((Number) expiry).longValue() > System.currentTimeMillis();
            boolean cleared = !task.getResult().getClaims()
                    .containsKey("demoAdmin") && expiry == null;
            if (expectedAdmin ? !active : !cleared) {
                throw new SecurityException("Demo admin claim was not updated");
            }
            return (Void) null;
        });
    }
}
