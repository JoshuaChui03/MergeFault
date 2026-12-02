package com.example.mergefault;

import android.util.Log;
import android.view.View;
import android.widget.ImageView;

import com.example.mergefault.data.NotificationRepository;
import com.google.firebase.firestore.ListenerRegistration;

/** Switches between two bell PNGs while observing the user's unread history. */
public final class NotificationBellHelper {

    private NotificationBellHelper() { }

    public static void bind(ImageView bell) {
        bell.setImageResource(R.drawable.notifbell_plain);
        bell.setContentDescription(bell.getContext().getString(R.string.notifications_title));
        BellListener listener = new BellListener(bell);
        bell.addOnAttachStateChangeListener(listener);
        if (bell.isAttachedToWindow()) {
            listener.onViewAttachedToWindow(bell);
        }
    }

    private static final class BellListener implements View.OnAttachStateChangeListener {
        private final ImageView bell;
        private ListenerRegistration registration;
        private int generation;

        BellListener(ImageView bell) {
            this.bell = bell;
        }

        @Override
        public void onViewAttachedToWindow(View view) {
            int activeGeneration = ++generation;
            new NotificationRepository().listenForUnreadNotifications(unread -> {
                if (activeGeneration != generation || !bell.isAttachedToWindow()) {
                    return;
                }
                bell.setImageResource(unread
                        ? R.drawable.notifbell : R.drawable.notifbell_plain);
                bell.setContentDescription(unread
                        ? bell.getContext().getString(R.string.notifications_unread_description)
                        : bell.getContext().getString(R.string.notifications_title));
            }).addOnSuccessListener(listener -> {
                if (activeGeneration == generation && bell.isAttachedToWindow()) {
                    registration = listener;
                } else {
                    // UID lookup may finish after the screen is closed.
                    listener.remove();
                }
            }).addOnFailureListener(error ->
                    Log.w("Notifications", "Unable to watch unread history", error));
        }

        @Override
        public void onViewDetachedFromWindow(View view) {
            generation++;
            if (registration != null) {
                registration.remove();
                registration = null;
            }
        }
    }
}
