package com.example.mergefault.data;

import android.net.Uri;

import com.example.mergefault.Event;
import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.firestore.CollectionReference;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.Query;
import com.google.firebase.firestore.QueryDocumentSnapshot;
import com.google.firebase.firestore.WriteBatch;
import com.google.firebase.firestore.QuerySnapshot;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.functions.FirebaseFunctions;
import com.google.firebase.storage.FirebaseStorage;
import com.google.firebase.storage.StorageException;
import com.google.firebase.storage.StorageReference;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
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
    private final FirebaseStorage storage;
    private final AuthRepository authRepository;
    private final FirebaseFunctions functions;

    public EventRepository() {
        db = FirebaseFirestore.getInstance();
        eventsRef = db.collection("events");
        storage = FirebaseStorage.getInstance();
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
        return listenToQuery(
                eventsRef.whereEqualTo("Status", STATUS_PUBLISHED),
                listener
        );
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
     * Marks a draft event as ready for attendee discovery.
     */
    public Task<Void> publishEvent(String eventId) {
        return eventsRef
                .document(eventId)
                .update("Status", STATUS_PUBLISHED);
    }

    /**
     * Creates an unpublished draft event using a generated Firestore ID.
     * The poster URL is filled in separately after the image upload completes.
     *
     * @param event event data entered by the organizer
     * @return a Task containing the generated event ID
     */
    public Task<String> createDraftEvent(Event event) {
        DocumentReference eventRef = eventsRef.document();
        String eventId = eventRef.getId();

        return authRepository
                .getOrCreateUserId()
                .onSuccessTask(ownerUid -> {
                    Map<String, Object> data = new HashMap<>();
                    data.put("Location", event.getLocation());
                    data.put("PlaceID", event.getPlaceId());
                    data.put("DateTime", event.getDateTime().getTime());
                    data.put("AttendeeLimit", event.getAttendeeLimit());
                    data.put("EventName", event.getEventName());
                    data.put("Description", event.getDescription());
                    data.put("GeoLocOn", event.getGeoLocOn());
                    data.put("OrganizerID", event.getOrganizerId());
                    data.put("OwnerUid", ownerUid);
                    data.put("EventPoster", null);
                    data.put("EventID", eventId);
                    data.put("Status", STATUS_DRAFT);

                    return eventRef
                            .set(data)
                            .continueWith(task -> {
                                if (!task.isSuccessful()) {
                                    Exception error = task.getException();

                                    if (error != null) {
                                        throw error;
                                    }

                                    throw new IllegalStateException(
                                            "Failed to create draft event"
                                    );
                                }

                                return eventId;
                            });
                });
    }

    /**
     * Stores the Firebase Storage download URL for an event poster.
     */
    public Task<Void> updateEventPoster(
            String eventId,
            Uri eventPosterUrl
    ) {
        return eventsRef
                .document(eventId)
                .update(
                        "EventPoster",
                        eventPosterUrl.toString()
                );
    }

    /**
     * Updates the editable fields of an existing event in one Firestore write.
     *
     * The event's publication status and document ID are intentionally left
     * unchanged.
     */
    public Task<Void> updateEvent(Event event) {
        Map<String, Object> data =
                new HashMap<>();

        data.put(
                "Location",
                event.getLocation()
        );

        data.put(
                "PlaceID",
                event.getPlaceId()
        );

        data.put(
                "DateTime",
                event.getDateTime().getTime()
        );

        data.put(
                "AttendeeLimit",
                event.getAttendeeLimit()
        );

        data.put(
                "EventName",
                event.getEventName()
        );

        data.put(
                "Description",
                event.getDescription()
        );

        data.put(
                "GeoLocOn",
                event.getGeoLocOn()
        );

        data.put(
                "OrganizerID",
                event.getOrganizerId()
        );

        if (event.getEventPoster() != null) {
            data.put(
                    "EventPoster",
                    event.getEventPoster().toString()
            );
        }

        return eventsRef
                .document(event.getEventID())
                .update(data);
    }

    /**
     * Replaces a draft event with a published event that reuses an existing QR
     * code ID. The replacement write and draft deletion are committed atomically.
     *
     * @param draftEventId Firestore document ID of the temporary draft event
     * @param reusedEveontId Firestore document ID encoded in the QR code being reused
     * @param eventPosterUrl download URL of the poster uploaded for the reused event ID
     * @return a Task that completes when the replacement and draft deletion commit
     */
    public Task<Void> replaceDraftWithReusedQr(
            String draftEventId,
            String reusedEventId,
            Uri eventPosterUrl
    ) {
        DocumentReference draftEventRef =
                eventsRef.document(draftEventId);

        DocumentReference reusedEventRef =
                eventsRef.document(reusedEventId);

        return draftEventRef
                .get()
                .onSuccessTask(document -> {
                    if (!document.exists()) {
                        return Tasks.forException(
                                new IllegalStateException(
                                        "Draft event no longer exists"
                                )
                        );
                    }

                    Map<String, Object> data = new HashMap<>();
                    data.put("EventPoster", eventPosterUrl.toString());
                    data.put("Location", document.get("Location"));
                    data.put("PlaceID", document.get("PlaceID"));
                    data.put("DateTime", document.get("DateTime"));
                    data.put("AttendeeLimit", document.get("AttendeeLimit"));
                    data.put("EventName", document.get("EventName"));
                    data.put("Description", document.get("Description"));
                    data.put("GeoLocOn", document.get("GeoLocOn"));
                    data.put("OrganizerID", document.get("OrganizerID"));
                    data.put("OwnerUid", document.get("OwnerUid"));
                    data.put("EventID", reusedEventId);
                    data.put("Status", STATUS_PUBLISHED);

                    WriteBatch batch = db.batch();
                    batch.set(reusedEventRef, data);
                    batch.delete(draftEventRef);
                    return batch.commit();
                });
    }

    /**
     * Deletes a draft event document that has not been published yet.
     */
    public Task<Void> deleteDraftEvent(String eventId) {
        return eventsRef.document(eventId).delete();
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
        event.setOrganizerId(document.getString("OrganizerID"));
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
     * @param attendeeId Firestore document ID of the attendee
     * @return a Task containing true when the attendee document exists under the event
     */
    public Task<Boolean> isAttendeeSignedUp(
            String eventId,
            String attendeeId
    ) {
        return eventsRef
                .document(eventId)
                .collection("attendees")
                .document(attendeeId)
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
                });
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
     * @param attendeeId Firestore document ID of the attendee
     * @return a Task describing whether a new signup was created
     */
    public Task<SignUpResult> signUpAttendee(
            String eventId,
            String attendeeId
    ) {
        Map<String, Object> data = new HashMap<>();
        data.put("eventId", eventId);
        data.put("attendeeId", attendeeId);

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
     * @param attendeeId Firestore document ID of the attendee
     * @return a Task that completes when both writes have committed
     */
    public Task<Void> withdrawAttendee(
            String eventId,
            String attendeeId
    ) {
        Map<String, Object> data = new HashMap<>();
        data.put("eventId", eventId);
        data.put("attendeeId", attendeeId);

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
     * @param attendeeId Firestore document ID of the attendee
     * @param locationInfo text representation of the attendee's check-in location
     * @return a Task containing false when the attendee is not signed up
     */
    public Task<Boolean> checkInAttendee(
            String eventId,
            String attendeeId,
            String locationInfo
    ) {
        Map<String, Object> data = new HashMap<>();
        data.put("eventId", eventId);
        data.put("attendeeId", attendeeId);
        data.put("locationInfo", locationInfo);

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

    /**
     * Creates a request for the backend to send an event notification to
     * attendees.
     *
     * The Cloud Function listening to this subcollection loads the event name
     * and sends the actual FCM notification.
     *
     * @param eventId Firestore document ID of the event
     * @param message notification body entered by the organizer
     * @return task containing the newly created request document
     */
    public Task<DocumentReference> createNotificationRequest(
            String eventId,
            String message
    ) {
        return authRepository
                .getOrCreateUserId()
                .onSuccessTask(ownerUid -> {
                    Map<String, Object> data = new HashMap<>();
                    data.put("message", message);
                    data.put("OwnerUid", ownerUid);

                    return eventsRef
                            .document(eventId)
                            .collection("notificationRequests")
                            .add(data);
                });
    }

    /**
     * Deletes an event and the application data associated with it.
     *
     * This includes attendee documents under the event, notification requests,
     * the event poster, both QR codes, and finally the event document itself.
     *
     * Attendee profile documents are intentionally not mutated here. They are
     * private user-owned records, so an organizer must not edit another user's
     * signedInEvents list during event cleanup.
     *
     * @param eventId Firestore document ID of the event to delete
     * @return a Task that completes when the full deletion has finished
     */
    public Task<Void> deleteEvent(String eventId) {
        DocumentReference eventRef =
                eventsRef.document(eventId);

        CollectionReference eventAttendeesRef =
                eventRef.collection("attendees");

        CollectionReference notificationRequestsRef =
                eventRef.collection("notificationRequests");

        Task<QuerySnapshot> eventAttendeesTask =
                eventAttendeesRef.get();

        Task<QuerySnapshot> notificationRequestsTask =
                notificationRequestsRef.get();

        return Tasks.whenAll(
                        eventAttendeesTask,
                        notificationRequestsTask
                )
                .onSuccessTask(unused -> {
                    List<Task<?>> deletionTasks = new ArrayList<>();

                    for (QueryDocumentSnapshot attendee :
                            eventAttendeesTask.getResult()) {
                        deletionTasks.add(
                                attendee.getReference().delete()
                        );
                    }

                    for (QueryDocumentSnapshot request :
                            notificationRequestsTask.getResult()) {
                        deletionTasks.add(
                                request.getReference().delete()
                        );
                    }

                    deletionTasks.add(
                            deleteStorageFileIfPresent(
                                    storage.getReference()
                                            .child(
                                                    "eventPosters/" +
                                                    eventId +
                                                    ".jpg"
                                            )
                            )
                    );

                    deletionTasks.add(
                            deleteStorageFileIfPresent(
                                    storage.getReference()
                                            .child("QRCodes")
                                            .child(
                                                    "CheckIn/" +
                                                    eventId +
                                                    ".png"
                                            )
                            )
                    );

                    deletionTasks.add(
                            deleteStorageFileIfPresent(
                                    storage.getReference()
                                            .child("QRCodes")
                                            .child(
                                                    "Promotion/" +
                                                    eventId +
                                                    ".png"
                                            )
                            )
                    );

                    return Tasks.whenAll(deletionTasks);
                })
                .onSuccessTask(unused -> eventRef.delete());
    }

    /**
     * Deletes a Firebase Storage object while treating an already-missing
     * object as successfully deleted.
     */
    private Task<Void> deleteStorageFileIfPresent(
            StorageReference reference
    ) {
        return reference.delete()
                .continueWithTask(task -> {
                    if (task.isSuccessful()) {
                        return Tasks.forResult(null);
                    }

                    Exception exception = task.getException();

                    if (exception instanceof StorageException) {
                        StorageException storageException =
                                (StorageException) exception;

                        if (storageException.getErrorCode() ==
                                StorageException.ERROR_OBJECT_NOT_FOUND) {
                            return Tasks.forResult(null);
                        }
                    }

                    if (exception != null) {
                        return Tasks.forException(exception);
                    }

                    return Tasks.forException(
                            new IllegalStateException(
                                    "Failed to delete storage object"
                            )
                    );
                });
    }
}
