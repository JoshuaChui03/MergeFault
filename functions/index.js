const {setGlobalOptions} = require("firebase-functions/v2");
const {
  onDocumentCreated,
  onDocumentUpdated,
} = require("firebase-functions/v2/firestore");
const logger = require("firebase-functions/logger");

const {initializeApp} = require("firebase-admin/app");
const {getFirestore} = require("firebase-admin/firestore");
const {getMessaging} = require("firebase-admin/messaging");

initializeApp();

setGlobalOptions({
  maxInstances: 10,
});

exports.notifyOrganizerOnSignup = onDocumentCreated(
    "events/{eventId}/attendees/{attendeeId}",
    async (event) => {
      const eventId = event.params.eventId;
      const attendeeId = event.params.attendeeId;

      try {
        const eventSnapshot = await getFirestore()
            .collection("events")
            .doc(eventId)
            .get();

        if (!eventSnapshot.exists) {
          logger.warn("Event does not exist", {
            eventId,
            attendeeId,
          });
          return;
        }

        const eventData = eventSnapshot.data();

        const eventName =
              eventData.EventName ||
              eventData.eventName ||
              eventData.name ||
              "Lotus Events";

        const topic = `${eventId}_organizer`;

        const message = {
          topic,
          notification: {
            title: eventName,
            body: "You have a new sign-up for your event!",
          },
        };

        const messageId = await getMessaging().send(message);

        logger.info("Organizer sign-up notification sent", {
          eventId,
          attendeeId,
          topic,
          messageId,
        });
      } catch (error) {
        logger.error("Failed to send organizer sign-up notification", {
          eventId,
          attendeeId,
          error: error.message,
        });

        throw error;
      }
    },
);

exports.notifyOrganizerOnCheckIn = onDocumentUpdated(
    "events/{eventId}/attendees/{attendeeId}",
    async (event) => {
      const eventId = event.params.eventId;
      const attendeeId = event.params.attendeeId;

      const before = event.data.before.data();
      const after = event.data.after.data();

      const previousCount = before.CheckedInCount || 0;
      const currentCount = after.CheckedInCount || 0;

      // Ignore unrelated attendee updates.
      if (currentCount <= previousCount) {
        return;
      }

      try {
        const eventSnapshot = await getFirestore()
            .collection("events")
            .doc(eventId)
            .get();

        if (!eventSnapshot.exists) {
          logger.warn("Event does not exist", {
            eventId,
            attendeeId,
          });
          return;
        }

        const eventData = eventSnapshot.data();

        const eventName =
              eventData.EventName ||
              eventData.eventName ||
              eventData.name ||
              "Lotus Events";

        const topic = `${eventId}_organizer`;

        const message = {
          topic,
          notification: {
            title: eventName,
            body: "An attendee has checked in to your event!",
          },
        };

        const messageId = await getMessaging().send(message);

        logger.info("Organizer check-in notification sent", {
          eventId,
          attendeeId,
          topic,
          messageId,
          previousCount,
          currentCount,
        });
      } catch (error) {
        logger.error("Failed to send organizer check-in notification", {
          eventId,
          attendeeId,
          error: error.message,
        });

        throw error;
      }
    },
);

exports.notifyAttendeesFromOrganizerRequest = onDocumentCreated(
    "events/{eventId}/notificationRequests/{requestId}",
    async (event) => {
      const eventId = event.params.eventId;
      const requestId = event.params.requestId;

      const requestData = event.data.data();
      const message =
            typeof requestData.message === "string" ?
                requestData.message.trim() :
                "";

      if (!message) {
        logger.warn("Notification request has no message", {
          eventId,
          requestId,
        });
        return;
      }

      if (message.length > 500) {
        logger.warn("Notification request message is too long", {
          eventId,
          requestId,
        });
        return;
      }

      try {
        const eventSnapshot = await getFirestore()
            .collection("events")
            .doc(eventId)
            .get();

        if (!eventSnapshot.exists) {
          logger.warn("Event does not exist", {
            eventId,
            requestId,
          });
          return;
        }

        const eventData = eventSnapshot.data();

        const eventName =
                eventData.EventName ||
                eventData.eventName ||
                eventData.name ||
                "Lotus Events";

        const notification = {
          topic: eventId,
          notification: {
            title: eventName,
            body: message,
          },
        };

        const messageId = await getMessaging().send(notification);

        logger.info("Attendee notification sent", {
          eventId,
          requestId,
          topic: eventId,
          messageId,
        });
      } catch (error) {
        logger.error("Failed to send attendee notification", {
          eventId,
          requestId,
          error: error.message,
        });

        throw error;
      }
    },
);
