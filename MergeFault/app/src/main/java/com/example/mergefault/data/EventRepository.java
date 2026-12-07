package com.example.mergefault.data;

import android.net.Uri;
import com.example.mergefault.Event;
import com.google.android.gms.tasks.Task;
import com.google.firebase.firestore.*;
import com.google.firebase.functions.FirebaseFunctions;

import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;

public class EventRepository {

    /**
     * Handle for a realtime event listener.
     *
     * Keeping this abstraction in the repository prevents Activities from
     * depending directly on Firestore's ListenerRegistration type.
     */
    public interface Subscription {
        void remove();
    }

    private final FirebaseFirestore db;
    public static final String STATUS_DRAFT = "draft";
    public static final String STATUS_PUBLISHED = "published";

    private final CollectionReference eventsRef;
    private final AuthRepository authRepository;
    private final FirebaseFunctions functions;

    public EventRepository() {
        db = FirebaseFirestore.getInstance();
        eventsRef = db.collection("events");
        authRepository = new AuthRepository();
        functions = FirebaseFunctions.getInstance();
    }

    /**
     * Listens for all events.
     *
     * This broad collection listener is retained for the legacy admin tooling
     * only. Production attendee and organizer flows use constrained queries
     * that can be authorized by Firestore security rules.
     *
     * @param listener callback that receives mapped Event objects
     * @return registration that can be removed when the caller is destroyed
     */
    public Subscription listenToAllEventsForAdmin(EventsListener listener) {
        return listenToQuery(eventsRef, listener);
    }

    /**
     * Listens only to events owned by the currently authenticated Firebase user.
     *
     * The OwnerUid predicate is part of the Firestore query itself so future
     * security rules do not need to allow a broad read that is filtered only on
     * the client.
     */
    public Subscription listenToOwnedEvents(EventsListener listener) {
        AtomicBoolean active = new AtomicBoolean(true);
        ListenerRegistration[] registration = new ListenerRegistration[1];

        authRepository
                .getOrCreateUserId()
                .addOnSuccessListener(ownerUid -> {
                    if (!active.get()) {
                        return;
                    }

                    registration[0] = attachQueryListener(
                            eventsRef.whereEqualTo("OwnerUid", ownerUid),
                            listener
                    );
                })
                .addOnFailureListener(error -> {
                    if (active.get()) {
                        listener.onError(error);
                    }
                });

        return () -> {
            active.set(false);

            if (registration[0] != null) {
                registration[0].remove();
            }
        };
    }

    /**
     * Listens for events that are explicitly published and safe for attendee
     * discovery.
     *
     * The publication predicate is enforced by Firestore rather than filtering
     * a broad collection snapshot on the client.
     */
    public Subscription listenToPublishedEvents(EventsListener listener) {
        // A fresh installation may still be signing in anonymously when the
        // browsing screen opens. Production rules reject unauthenticated
        // queries, so wait for Firebase Auth before attaching the listener.
        AtomicBoolean active = new AtomicBoolean(true);
        ListenerRegistration[] registration = new ListenerRegistration[1];

        authRepository
                .getOrCreateUserId()
                .addOnSuccessListener(unused -> {
                    if (!active.get()) {
                        return;
                    }

                    registration[0] = attachQueryListener(
                            eventsRef.whereEqualTo("Status", STATUS_PUBLISHED),
                            listener
                    );
                })
                .addOnFailureListener(error -> {
                    if (active.get()) {
                        listener.onError(error);
                    }
                });

        return () -> {
            active.set(false);

            if (registration[0] != null) {
                registration[0].remove();
            }
        };
    }

    private Subscription listenToQuery(
            Query query,
            EventsListener listener
    ) {
        ListenerRegistration registration =
                attachQueryListener(query, listener);

        return registration::remove;
    }

    private ListenerRegistration attachQueryListener(
            Query query,
            EventsListener listener
    ) {
        return query.addSnapshotListener((snapshot, error) -> {
            if (error != null) {
                listener.onError(error);
                return;
            }

            List<Event> events = new ArrayList<>();

            if (snapshot != null) {
                for (DocumentSnapshot document : snapshot.getDocuments()) {
                    events.add(getEventFromDocument(document));
                }
            }

            listener.onEventsChanged(events);
        });
    }

    /**
     * Marks an owned draft event as ready for attendee discovery through the
     * trusted callable backend.
     */
    public Task<Void> publishEvent(String eventId) {
        Map<String, Object> data = new HashMap<>();
        data.put("eventId", eventId);

        return callVoidCommand(
                "publishEvent",
                data,
                "Event publish command failed"
        );
    }

    /**
     * Creates an unpublished draft event through the trusted callable backend.
     * The poster itself is still uploaded directly to Firebase Storage, then its
     * download URL is attached with updateEventPoster().
     *
     * @param event event data entered by the organizer
     * @return a Task containing the generated event ID
     */
    public Task<String> createDraftEvent(Event event) {
        Map<String, Object> data = new HashMap<>();
        data.put("location", event.getLocation());
        data.put("placeId", event.getPlaceId());
        data.put("dateTimeMillis", event.getDateTime().getTimeInMillis());
        data.put("attendeeLimit", event.getAttendeeLimit());
        data.put("eventName", event.getEventName());
        data.put("description", event.getDescription());
        data.put("geoLocOn", event.getGeoLocOn());
        data.put("checkInLatitude", event.getCheckInLatitude());
        data.put("checkInLongitude", event.getCheckInLongitude());

        return authRepository
                .getOrCreateUserId()
                .onSuccessTask(unused ->
                        functions
                                .getHttpsCallable("createDraftEvent")
                                .call(data)
                                .continueWith(task -> {
                                    if (!task.isSuccessful()) {
                                        Exception error = task.getException();

                                        if (error != null) {
                                            throw error;
                                        }

                                        throw new IllegalStateException(
                                                "Event creation command failed"
                                        );
                                    }

                                    Object rawResult = task.getResult().getData();

                                    if (!(rawResult instanceof Map<?, ?>)) {
                                        throw new IllegalStateException(
                                                "Event creation returned invalid data"
                                        );
                                    }

                                    Object eventId =
                                            ((Map<?, ?>) rawResult).get("eventId");

                                    if (!(eventId instanceof String) ||
                                            ((String) eventId).isEmpty()) {
                                        throw new IllegalStateException(
                                                "Event creation returned no event ID"
                                        );
                                    }

                                    return (String) eventId;
                                })
                );
    }

    /**
     * Stores the Firebase Storage download URL for an owned draft event through
     * the callable backend.
     */
    public Task<Void> updateEventPoster(
            String eventId,
            Uri eventPosterUrl
    ) {
        Map<String, Object> data = new HashMap<>();
        data.put("eventId", eventId);
        data.put("eventPosterUrl", eventPosterUrl.toString());

        return callVoidCommand(
                "updateEventPoster",
                data,
                "Event poster update command failed"
        );
    }

    /**
     * Updates editable fields of an owned event through the trusted callable
     * backend. Ownership, publication state, document ID, and legacy organizer
     * identity cannot be changed through this command.
     */
    public Task<Void> updateEvent(Event event) {
        Map<String, Object> data = new HashMap<>();
        data.put("eventId", event.getEventID());
        data.put("location", event.getLocation());
        data.put("placeId", event.getPlaceId());
        data.put("dateTimeMillis", event.getDateTime().getTimeInMillis());
        data.put("attendeeLimit", event.getAttendeeLimit());
        data.put("eventName", event.getEventName());
        data.put("description", event.getDescription());
        data.put("geoLocOn", event.getGeoLocOn());
        data.put("checkInLatitude", event.getCheckInLatitude());
        data.put("checkInLongitude", event.getCheckInLongitude());

        if (event.getEventPoster() != null) {
            data.put("eventPosterUrl", event.getEventPoster().toString());
        }

        return callVoidCommand(
                "updateEvent",
                data,
                "Event update command failed"
        );
    }

    /**
     * Returns QR-code event IDs that are safe to reserve for reuse.
     *
     * The backend performs the Storage listing and Firestore existence checks so
     * the Android client does not need broad Storage-list permission.
     */
    public Task<List<String>> listReusableQrIds(String draftEventId) {
        Map<String, Object> data = new HashMap<>();
        data.put("draftEventId", draftEventId);

        return authRepository
                .getOrCreateUserId()
                .onSuccessTask(unused ->
                        functions
                                .getHttpsCallable("listReusableQrIds")
                                .call(data)
                                .continueWith(task -> {
                                    if (!task.isSuccessful()) {
                                        Exception error = task.getException();

                                        if (error != null) {
                                            throw error;
                                        }

                                        throw new IllegalStateException(
                                                "Reusable QR lookup failed"
                                        );
                                    }

                                    Object rawResult = task.getResult().getData();

                                    if (!(rawResult instanceof Map<?, ?>)) {
                                        throw new IllegalStateException(
                                                "Reusable QR lookup returned invalid data"
                                        );
                                    }

                                    Object rawEventIds =
                                            ((Map<?, ?>) rawResult).get("eventIds");

                                    if (!(rawEventIds instanceof List<?>)) {
                                        throw new IllegalStateException(
                                                "Reusable QR lookup returned no event IDs"
                                        );
                                    }

                                    List<String> eventIds = new ArrayList<>();

                                    for (Object rawEventId : (List<?>) rawEventIds) {
                                        if (rawEventId instanceof String) {
                                            eventIds.add((String) rawEventId);
                                        }
                                    }

                                    return eventIds;
                                })
                );
    }

    /**
     * Reserves an existing QR-code event ID for an owned draft.
     *
     * The backend creates an owned reuse_pending event document before Android
     * uploads the poster under the reused ID. This gives future Storage rules a
     * concrete OwnerUid document to authorize against.
     */
    public Task<Void> prepareQrReuse(
            String draftEventId,
            String reusedEventId
    ) {
        Map<String, Object> data = new HashMap<>();
        data.put("draftEventId", draftEventId);
        data.put("reusedEventId", reusedEventId);

        return callVoidCommand(
                "prepareQrReuse",
                data,
                "QR reuse preparation failed"
        );
    }

    /**
     * Publishes a prepared reused-QR event and removes the temporary source
     * draft through the trusted backend.
     */
    public Task<Void> finalizeQrReuse(
            String draftEventId,
            String reusedEventId,
            Uri eventPosterUrl
    ) {
        Map<String, Object> data = new HashMap<>();
        data.put("draftEventId", draftEventId);
        data.put("reusedEventId", reusedEventId);
        data.put("eventPosterUrl", eventPosterUrl.toString());

        return callVoidCommand(
                "finalizeQrReuse",
                data,
                "QR reuse finalization failed"
        );
    }

    /**
     * Removes a reuse_pending reservation and any partially uploaded poster.
     * The original draft remains available for another attempt.
     */
    public Task<Void> cancelQrReuse(
            String draftEventId,
            String reusedEventId
    ) {
        Map<String, Object> data = new HashMap<>();
        data.put("draftEventId", draftEventId);
        data.put("reusedEventId", reusedEventId);

        return callVoidCommand(
                "cancelQrReuse",
                data,
                "QR reuse cancellation failed"
        );
    }

    /**
     * Deletes an owned unfinished draft and its uploaded poster through the
     * trusted callable backend.
     */
    public Task<Void> deleteDraftEvent(String eventId) {
        Map<String, Object> data = new HashMap<>();
        data.put("eventId", eventId);

        return callVoidCommand(
                "deleteDraftEvent",
                data,
                "Draft deletion command failed"
        );
    }

    /**
     * Callback used by callers that listen for event changes.
     */
    public interface EventsListener {
        void onEventsChanged(List<Event> events);

        void onError(Exception error);
    }

    /**
     * Maps a Firestore event document to the application's Event model.
     */
    private Event getEventFromDocument(DocumentSnapshot document) {
        Event event = new Event();
        event.setEventName(document.getString("EventName"));
        event.setLocation(document.getString("Location"));
        event.setPlaceId(document.getString("PlaceID"));

        Long attendeeLimit = document.getLong("AttendeeLimit");
        if (attendeeLimit != null) {
            event.setAttendeeLimit(attendeeLimit.intValue());
        } else {
            event.setAttendeeLimit(null);
        }

        String eventPoster = document.getString("EventPoster");
        if (eventPoster != null) {
            event.setEventPoster(Uri.parse(eventPoster));
        } else {
            event.setEventPoster(null);
        }

        event.setDescription(document.getString("Description"));
        event.setGeoLocOn(document.getBoolean("GeoLocOn"));
        event.setCheckInLatitude(document.getDouble("CheckInLatitude"));
        event.setCheckInLongitude(document.getDouble("CheckInLongitude"));
        event.setEventID(document.getId());

        Date dateTime = document.getDate("DateTime");
        if (dateTime != null) {
            Calendar date = Calendar.getInstance();
            date.setTime(dateTime);
            event.setDateTime(date);
        }

        return event;
    }

    /**
     * Loads a single event by its Firestore document ID.
     *
     * @param eventId Firestore document ID of the event
     * @return a Task containing the mapped Event, or null when it no longer exists
     */
    public Task<Event> getEvent(String eventId) {
        return eventsRef
                .document(eventId)
                .get()
                .continueWith(task -> {
                    if (!task.isSuccessful()) {
                        Exception error = task.getException();

                        if (error != null) {
                            throw error;
                        }
                    }

                    DocumentSnapshot document = task.getResult();

                    if (document == null || !document.exists()) {
                        return null;
                    }

                    return getEventFromDocument(document);
                });
    }

    /**
     * Checks whether an attendee is currently signed up for an event.
     *
     * @param eventId Firestore document ID of the event
     * @return a Task containing true when the attendee document exists under the event
     */
    public Task<Boolean> isAttendeeSignedUp(String eventId) {
        return authRepository.getOrCreateUserId().onSuccessTask(uid ->
                eventsRef
                .document(eventId)
                .collection("attendees")
                .document(uid)
                .get()
                .continueWith(task -> {
                    if (!task.isSuccessful()) {
                        Exception error = task.getException();

                        if (error != null) {
                            throw error;
                        }
                    }

                    DocumentSnapshot attendeeDocument = task.getResult();
                    return attendeeDocument != null && attendeeDocument.exists();
                }));
    }

    /**
     * Result of attempting to sign an attendee up for an event.
     */
    public enum SignUpResult {
        SIGNED_UP,
        ALREADY_SIGNED_UP
    }

    /**
     * Signs the authenticated attendee up through the trusted callable backend.
     *
     * @param eventId Firestore document ID of the event
     * @return a Task describing whether a new signup was created
     */
    public Task<SignUpResult> signUpAttendee(String eventId) {
        Map<String, Object> data = new HashMap<>();
        data.put("eventId", eventId);

        return authRepository
                .getOrCreateUserId()
                .onSuccessTask(unused ->
                        functions
                                .getHttpsCallable("signUpForEvent")
                                .call(data)
                                .continueWith(task -> {
                                    if (!task.isSuccessful()) {
                                        Exception error = task.getException();

                                        if (error != null) {
                                            throw error;
                                        }

                                        throw new IllegalStateException(
                                                "Sign-up command failed"
                                        );
                                    }

                                    Object rawResult =
                                            task.getResult().getData();

                                    if (!(rawResult instanceof Map<?, ?>)) {
                                        throw new IllegalStateException(
                                                "Sign-up command returned invalid data"
                                        );
                                    }

                                    Object signedUp =
                                            ((Map<?, ?>) rawResult)
                                                    .get("signedUp");

                                    return Boolean.TRUE.equals(signedUp)
                                            ? SignUpResult.SIGNED_UP
                                            : SignUpResult.ALREADY_SIGNED_UP;
                                })
                );
    }

    /**
     * Withdraws the authenticated attendee through the trusted callable backend.
     *
     * @param eventId Firestore document ID of the event
     * @return a Task that completes when both writes have committed
     */
    public Task<Void> withdrawAttendee(String eventId) {
        Map<String, Object> data = new HashMap<>();
        data.put("eventId", eventId);

        return authRepository
                .getOrCreateUserId()
                .onSuccessTask(unused ->
                        functions
                                .getHttpsCallable("withdrawFromEvent")
                                .call(data)
                                .continueWith(task -> {
                                    if (!task.isSuccessful()) {
                                        Exception error = task.getException();

                                        if (error != null) {
                                            throw error;
                                        }

                                        throw new IllegalStateException(
                                                "Withdrawal command failed"
                                        );
                                    }

                                    return null;
                                })
                );
    }

    /**
     * Records an attendee check-in through the trusted callable backend.
     *
     * @param eventId Firestore document ID of the event
     * @param location recent GPS fix for on-site check-in; null when unrestricted
     * @return a Task containing false when the attendee is not signed up
     */
    public Task<Boolean> checkInAttendee(
            String eventId,
            android.location.Location location
    ) {
        Map<String, Object> data = new HashMap<>();
        data.put("eventId", eventId);
        // Omit the position entirely for events not requiring on-site check-in.
        if (location != null) {
            data.put("latitude", location.getLatitude());
            data.put("longitude", location.getLongitude());
            data.put("accuracyMeters", location.hasAccuracy()
                    ? (double) location.getAccuracy() : null);
            data.put("locationTimeMillis", location.getTime());
        }

        return authRepository
                .getOrCreateUserId()
                .onSuccessTask(unused ->
                        functions
                                .getHttpsCallable("checkInToEvent")
                                .call(data)
                                .continueWith(task -> {
                                    if (!task.isSuccessful()) {
                                        Exception error = task.getException();

                                        if (error != null) {
                                            throw error;
                                        }

                                        throw new IllegalStateException(
                                                "Check-in command failed"
                                        );
                                    }

                                    Object rawResult =
                                            task.getResult().getData();

                                    if (!(rawResult instanceof Map<?, ?>)) {
                                        throw new IllegalStateException(
                                                "Check-in command returned invalid data"
                                        );
                                    }

                                    Object checkedIn =
                                            ((Map<?, ?>) rawResult)
                                                    .get("checkedIn");

                                    return Boolean.TRUE.equals(checkedIn);
                                })
                );
    }

    /** Load the preference from the current UID's event membership. */
    public Task<Boolean> getEventNotificationPreference(String eventId) {
        return authRepository.getOrCreateUserId().onSuccessTask(uid ->
                eventsRef.document(eventId).collection("attendees")
                        .document(uid).get().continueWith(task -> {
                            if (!task.isSuccessful()) {
                                throw task.getException();
                            }
                            DocumentSnapshot doc =
                                    task.getResult();
                            if (doc == null || !doc.exists()) {
                                throw new IllegalStateException(
                                        "No active event membership");
                            }
                            return !Boolean.FALSE.equals(
                                    doc.getBoolean("notifyEnabled"));
                        }));
    }

    /** Only the backend may update an event membership preference. */
    public Task<Void> setEventNotificationPreference(
            String eventId, boolean enabled) {
        Map<String, Object> data = new HashMap<>();
        data.put("eventId", eventId);
        data.put("enabled", enabled);
        return callVoidCommand("setEventNotificationPreference", data,
                "Could not update event notification preference");
    }

    /**
     * Sends an organizer-authored event notification through the trusted
     * callable backend.
     *
     * The backend verifies that the authenticated Firebase user owns the
     * event before sending directly to eligible registered devices.
     *
     * @param eventId Firestore document ID of the event
     * @param message notification body entered by the organizer
     * @return task that completes after the backend sends the notification
     */
    public Task<Void> sendEventNotification(
            String eventId,
            String message
    ) {
        Map<String, Object> data = new HashMap<>();
        data.put("eventId", eventId);
        data.put("message", message);

        return authRepository
                .getOrCreateUserId()
                .onSuccessTask(unused ->
                        functions
                                .getHttpsCallable("sendEventNotification")
                                .call(data)
                                .continueWith(task -> {
                                    if (!task.isSuccessful()) {
                                        Exception error = task.getException();

                                        if (error != null) {
                                            throw error;
                                        }

                                        throw new IllegalStateException(
                                                "Notification command failed"
                                        );
                                    }

                                    return null;
                                })
                );
    }

    private Task<Void> callVoidCommand(
            String functionName,
            Map<String, Object> data,
            String failureMessage
    ) {
        return authRepository
                .getOrCreateUserId()
                .onSuccessTask(unused ->
                        functions
                                .getHttpsCallable(functionName)
                                .call(data)
                                .continueWith(task -> {
                                    if (!task.isSuccessful()) {
                                        Exception error = task.getException();

                                        if (error != null) {
                                            throw error;
                                        }

                                        throw new IllegalStateException(
                                                failureMessage
                                        );
                                    }

                                    return null;
                                })
                );
    }

    /**
     * Deletes an organizer-owned event through the trusted callable backend.
     *
     * The backend verifies OwnerUid, prevents new attendee actions while
     * cleanup runs, removes event-specific data, and preserves a complete QR
     * pair in the owner's reusable QR pool. Membership deletion triggers clean
     * each attendee's private signedInEvents reference separately.
     *
     * @param eventId Firestore document ID of the event to delete
     * @return a Task that completes after backend deletion succeeds
     */
    public Task<Void> deleteEvent(String eventId) {
        return callDeleteEvent(eventId, false);
    }

    /**
     * Local-emulator-only deletion path for the debug admin demo.
     *
     * The backend rejects this override outside the Firestore emulator, so the
     * production release cannot use it to bypass event ownership.
     */
    public Task<Void> deleteEventForAdminDebug(String eventId) {
        return callDeleteEvent(eventId, true);
    }

    private Task<Void> callDeleteEvent(
            String eventId,
            boolean debugAdminOverride
    ) {
        Map<String, Object> data = new HashMap<>();
        data.put("eventId", eventId);
        data.put("debugAdminOverride", debugAdminOverride);

        return authRepository
                .getOrCreateUserId()
                .onSuccessTask(unused ->
                        functions
                                .getHttpsCallable("deleteEvent")
                                .call(data)
                                .continueWith(task -> {
                                    if (!task.isSuccessful()) {
                                        Exception error = task.getException();

                                        if (error != null) {
                                            throw error;
                                        }

                                        throw new IllegalStateException(
                                                "Event deletion command failed"
                                        );
                                    }

                                    return null;
                                })
                );
    }

}
