package com.example.mergefault.data;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;

import org.junit.Before;
import org.junit.Test;

/** Checks topic routing without connecting to Firebase Cloud Messaging. */
public class MessagingRepositoryTest {

    private FakeTopicClient fakeClient;
    private MessagingRepository repository;

    @Before
    public void setUp() {
        fakeClient = new FakeTopicClient();
        repository = new MessagingRepository(fakeClient);
    }

    @Test
    public void attendeeSubscriptionUsesEventId() {
        Task<Void> result = repository.subscribeToAttendeeEvent("event123");

        assertEquals("subscribe", fakeClient.lastOperation);
        assertEquals("event123", fakeClient.lastTopic);
        assertSame(fakeClient.result, result);
    }

    @Test
    public void attendeeUnsubscriptionUsesEventId() {
        Task<Void> result = repository.unsubscribeFromAttendeeEvent("event123");

        assertEquals("unsubscribe", fakeClient.lastOperation);
        assertEquals("event123", fakeClient.lastTopic);
        assertSame(fakeClient.result, result);
    }

    @Test
    public void organizerSubscriptionUsesOrganizerSuffix() {
        Task<Void> result = repository.subscribeToOrganizerEvent("event123");

        assertEquals("subscribe", fakeClient.lastOperation);
        assertEquals("event123_organizer", fakeClient.lastTopic);
        assertSame(fakeClient.result, result);
    }

    private static class FakeTopicClient implements MessagingRepository.TopicClient {
        private final Task<Void> result = Tasks.forResult(null);
        private String lastOperation;
        private String lastTopic;

        @Override
        public Task<Void> subscribeToTopic(String topic) {
            lastOperation = "subscribe";
            lastTopic = topic;
            return result;
        }

        @Override
        public Task<Void> unsubscribeFromTopic(String topic) {
            lastOperation = "unsubscribe";
            lastTopic = topic;
            return result;
        }
    }
}
