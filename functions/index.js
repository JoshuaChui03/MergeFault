const {setGlobalOptions} = require("firebase-functions/v2");
const {
  onDocumentCreated,
  onDocumentDeleted,
  onDocumentUpdated,
} = require("firebase-functions/v2/firestore");
const logger = require("firebase-functions/logger");

const {initializeApp} = require("firebase-admin/app");
const {FieldValue, getFirestore} = require("firebase-admin/firestore");
const {getMessaging} = require("firebase-admin/messaging");

initializeApp();

setGlobalOptions({
  maxInstances: 10,
});

const eventCommands = require("./eventCommands");

exports.signUpForEvent = eventCommands.signUpForEvent;
exports.withdrawFromEvent = eventCommands.withdrawFromEvent;
exports.checkInToEvent = eventCommands.checkInToEvent;
exports.deleteEvent = eventCommands.deleteEvent;

exports.notifyOrganizerOnSignup = onDocumentCreated(
    "events/{eventId}/attendees/{attendeeId}",
    async (event) => {
      const eventId = event.params.eventId;
      const attendeeId = event.params.attendeeId;

      try {
        const db = getFirestore();
        const [eventSnapshot, attendeeSnapshot] = await Promise.all([
          db.collection("events").doc(eventId).get(),
          db.collection("attendees").doc(attendeeId).get(),
        ]);

        if (attendeeSnapshot.exists) {
          const attendeeData = attendeeSnapshot.data();

          await event.data.ref.update({
            AttendeeName: attendeeData.AttendeeName || null,
            AttendeeProfile: attendeeData.AttendeeProfile || null,
          });
        } else {
          logger.warn("Attendee profile does not exist", {
            eventId,
            attendeeId,
          });
        }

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

/**
 * Keeps the organizer-visible attendee snapshot synchronized when an attendee
 * edits their private profile. Missing memberships are ignored because an
 * event may have been deleted since signedInEvents was last updated.
 */
exports.syncAttendeeSnapshotsOnProfileUpdate = onDocumentUpdated(
    "attendees/{attendeeId}",
    async (event) => {
      const attendeeId = event.params.attendeeId;
      const before = event.data.before.data();
      const after = event.data.after.data();

      const nameChanged = before.AttendeeName !== after.AttendeeName;
      const profileChanged =
          before.AttendeeProfile !== after.AttendeeProfile;

      if (!nameChanged && !profileChanged) {
        return;
      }

      const signedInEvents = Array.isArray(after.signedInEvents) ?
        after.signedInEvents.filter((eventId) =>
          typeof eventId === "string" && eventId.length > 0,
        ) :
        [];

      if (signedInEvents.length === 0) {
        return;
      }

      const db = getFirestore();
      const attendeeName = after.AttendeeName || null;
      const attendeeProfile = after.AttendeeProfile || null;

      await Promise.all(signedInEvents.map(async (eventId) => {
        const membershipRef = db
            .collection("events")
            .doc(eventId)
            .collection("attendees")
            .doc(attendeeId);

        const membershipSnapshot = await membershipRef.get();

        if (!membershipSnapshot.exists) {
          return;
        }

        await membershipRef.update({
          AttendeeName: attendeeName,
          AttendeeProfile: attendeeProfile,
        });
      }));

      logger.info("Attendee event snapshots synchronized", {
        attendeeId,
        eventCount: signedInEvents.length,
      });
    },
);

/**
 * Removes an event reference from an attendee's private profile whenever their
 * event membership is deleted. This covers both attendee withdrawal and full
 * event deletion without requiring an organizer client to edit attendee data.
 */
exports.cleanupAttendeeAfterMembershipDelete = onDocumentDeleted(
    "events/{eventId}/attendees/{attendeeId}",
    async (event) => {
      const eventId = event.params.eventId;
      const attendeeId = event.params.attendeeId;
      const attendeeRef = getFirestore()
          .collection("attendees")
          .doc(attendeeId);

      try {
        await attendeeRef.update({
          signedInEvents: FieldValue.arrayRemove(eventId),
        });

        logger.info("Removed deleted event from attendee profile", {
          eventId,
          attendeeId,
        });
      } catch (error) {
        // The attendee profile may already have been removed by debug/admin
        // cleanup. In that case there is nothing left to reconcile.
        if (error.code === 5 || error.code === "not-found") {
          return;
        }

        logger.error("Failed to clean attendee event reference", {
          eventId,
          attendeeId,
          error: error.message,
        });

        throw error;
      }
    },
);
