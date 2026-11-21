package com.example.mergefault.data;

import com.google.android.gms.tasks.Task;
import com.google.firebase.messaging.FirebaseMessaging;

/**
 * Manages Firebase Cloud Messaging topic subscriptions for event notifications.
 * Activities decide when to subscribe; only this repository calls the FCM SDK.
 */
public class MessagingRepository {

    interface TopicClient {
        Task<Void> subscribeToTopic(String topic);
        Task<Void> unsubscribeFromTopic(String topic);
    }

    private static final class FirebaseTopicClient implements TopicClient {
        @Override
        public Task<Void> subscribeToTopic(String topic) {
            return FirebaseMessaging.getInstance().subscribeToTopic(topic);
        }

        @Override
        public Task<Void> unsubscribeFromTopic(String topic) {
            return FirebaseMessaging.getInstance().unsubscribeFromTopic(topic);
        }
    }

    private final TopicClient client;

    public MessagingRepository() {
        this(new FirebaseTopicClient());
    }

    // Package-private for unit tests; avoids making real FCM network requests.
    MessagingRepository(TopicClient client) {
        this.client = client;
    }

    /** Subscribe an attendee to notifications for an event. */
    public Task<Void> subscribeToAttendeeEvent(String eventId) {
        return client.subscribeToTopic(eventId);
    }

    /** Unsubscribe an attendee from notifications for an event. */
    public Task<Void> unsubscribeFromAttendeeEvent(String eventId) {
        return client.unsubscribeFromTopic(eventId);
    }

    /** Subscribe an organizer to the event's organizer-only topic. */
    public Task<Void> subscribeToOrganizerEvent(String eventId) {
        return client.subscribeToTopic(eventId + "_organizer");
    }
}
