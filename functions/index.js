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
const attendeeCommands = require("./attendeeCommands");
const demoAdmin = require("./demoAdmin");
const pushRegistrations = require("./pushRegistrations");
const {deliverNotification} = require("./notificationDelivery");
const {matchesInstance} = require("./notificationPolicy");

exports.createDraftEvent = eventCommands.createDraftEvent;
exports.updateEventPoster = eventCommands.updateEventPoster;
exports.updateEvent = eventCommands.updateEvent;
exports.publishEvent = eventCommands.publishEvent;
exports.deleteDraftEvent = eventCommands.deleteDraftEvent;
exports.listReusableQrIds = eventCommands.listReusableQrIds;
exports.prepareQrReuse = eventCommands.prepareQrReuse;
exports.finalizeQrReuse = eventCommands.finalizeQrReuse;
exports.cancelQrReuse = eventCommands.cancelQrReuse;
exports.signUpForEvent = eventCommands.signUpForEvent;
exports.withdrawFromEvent = eventCommands.withdrawFromEvent;
exports.checkInToEvent = eventCommands.checkInToEvent;
exports.deleteEvent = eventCommands.deleteEvent;
exports.sendEventNotification = eventCommands.sendEventNotification;
exports.setEventNotificationPreference =
    eventCommands.setEventNotificationPreference;
exports.deleteAttendee = attendeeCommands.deleteAttendee;

// In production, these callables fail closed.
// Only the local emulator can grant demo admin claims.
exports.activateDemoAdmin = demoAdmin.activateDemoAdmin;
exports.deactivateDemoAdmin = demoAdmin.deactivateDemoAdmin;

// Only authenticated users may register their own device token.
exports.registerPushToken = pushRegistrations.registerPushToken;

exports.notifyOrganizerOnSignup = onDocumentCreated(
    "events/{eventId}/attendees/{attendeeId}",
    async (event) => {
      const eventId = event.params.eventId;
      const attendeeId = event.params.attendeeId;

      try {
        const db = getFirestore();
        const eventSnapshot = await db.collection("events")
            .doc(eventId).get();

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

        if (eventData.Status !== "published" ||
            !matchesInstance(eventData.EventInstanceId,
                event.data.data().EventInstanceId)) {
          return;
        }
        const ownerUid = eventData.OwnerUid;
        if (!ownerUid) return;
        const result = await deliverNotification({
          db, messaging: getMessaging(), recipients: [ownerUid],
          title: eventName,
          body: "You have a new sign-up for your event!",
          eventId, eventInstanceId: eventData.EventInstanceId,
          audience: "organizer", deliveryKey: `signup:${event.id}`,
        });
        logger.info("Organizer sign-up notification processed", {
          eventId, attendeeId, ...result,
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

        if (eventData.Status !== "published" ||
            !matchesInstance(eventData.EventInstanceId,
                after.EventInstanceId)) {
          return;
        }
        const ownerUid = eventData.OwnerUid;
        if (!ownerUid) return;
        const result = await deliverNotification({
          db: getFirestore(), messaging: getMessaging(),
          recipients: [ownerUid], title: eventName,
          body: "An attendee has checked in to your event!",
          eventId, eventInstanceId: eventData.EventInstanceId,
          audience: "organizer", deliveryKey: `checkin:${event.id}`,
        });
        logger.info("Organizer check-in notification processed", {
          eventId, attendeeId, previousCount, currentCount, ...result,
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
      const db = getFirestore();
      const attendeeRef = db.collection("attendees").doc(attendeeId);
      const membershipRef = db.collection("events").doc(eventId)
          .collection("attendees").doc(attendeeId);

      try {
        await db.runTransaction(async (tx) => {
          const currentMembership = await tx.get(membershipRef);
          if (currentMembership.exists) {
            // Delayed delete trigger from an earlier reused event instance.
            return;
          }
          const attendeeProfile = await tx.get(attendeeRef);
          if (!attendeeProfile.exists) return;
          tx.update(attendeeRef, {
            signedInEvents: FieldValue.arrayRemove(eventId),
          });
        });
        logger.info("Reconciled removed event membership", {
          eventId, attendeeId,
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
