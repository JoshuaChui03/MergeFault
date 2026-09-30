package com.example.mergefault.data;

import android.net.Uri;

import com.example.mergefault.Event;
import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.firestore.CollectionReference;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.QueryDocumentSnapshot;
import com.google.firebase.firestore.QuerySnapshot;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.storage.FirebaseStorage;
import com.google.firebase.storage.StorageException;
import com.google.firebase.storage.StorageReference;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;

public class EventRepository {

    private final CollectionReference eventsRef;
    private final CollectionReference attendeesRef;
    private final FirebaseStorage storage;

    public EventRepository() {
        FirebaseFirestore db = FirebaseFirestore.getInstance();
        eventsRef = db.collection("events");
        attendeesRef = db.collection("attendees");
        storage = FirebaseStorage.getInstance();
    }

    /**
     * Listens for real-time changes to the events collection.
     *
     * @param listener callback that receives mapped Event objects
     * @return registration that can be removed when the caller is destroyed
     */
    public ListenerRegistration listenToEvents(EventsListener listener) {
        return eventsRef.addSnapshotListener((snapshot, error) -> {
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

        String attendeeLimit = document.getString("AttendeeLimit");
        if (attendeeLimit != null) {
            event.setAttendeeLimit(Integer.parseInt(attendeeLimit));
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
     * Deletes an event and the application data associated with it.
     *
     * This includes attendee documents under the event, notification requests,
     * attendee signedInEvents references, the event poster, both QR codes, and
     * finally the event document itself.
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

        Task<QuerySnapshot> attendeeProfilesTask =
                attendeesRef
                        .whereArrayContains("signedInEvents", eventId)
                        .get();

        return Tasks.whenAll(
                        eventAttendeesTask,
                        notificationRequestsTask,
                        attendeeProfilesTask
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

                    for (QueryDocumentSnapshot attendee :
                            attendeeProfilesTask.getResult()) {
                        deletionTasks.add(
                                attendee.getReference().update(
                                        "signedInEvents",
                                        FieldValue.arrayRemove(eventId)
                                )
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
