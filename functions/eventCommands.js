const {onCall, HttpsError} = require("firebase-functions/v2/https");
const logger = require("firebase-functions/logger");

const {FieldValue, getFirestore} = require("firebase-admin/firestore");
const {getStorage} = require("firebase-admin/storage");
const {getMessaging} = require("firebase-admin/messaging");

/**
 * Returns the authenticated Firebase UID for a callable request.
 *
 * @param {Object} request
 * @return {string}
 */
function requireAuthenticatedUid(request) {
  if (!request.auth || !request.auth.uid) {
    throw new HttpsError(
        "unauthenticated",
        "You must be signed in to perform this action.",
    );
  }

  return request.auth.uid;
}

/**
 * Returns a required non-empty string from callable request data.
 *
 * @param {Object} data
 * @param {string} fieldName
 * @return {string}
 */
function requireString(data, fieldName) {
  const value = data && data[fieldName];

  if (typeof value !== "string" || value.trim().length === 0) {
    throw new HttpsError(
        "invalid-argument",
        `${fieldName} must be a non-empty string.`,
    );
  }

  return value.trim();
}

/**
 * Ensures a document belongs to the authenticated user.
 *
 * @param {Object} data
 * @param {string} uid
 * @param {string} description
 */
function requireOwner(data, uid, description) {
  if (!data || data.OwnerUid !== uid) {
    throw new HttpsError(
        "permission-denied",
        `You do not own this ${description}.`,
    );
  }
}

/**
 * Ensures an event is published.
 *
 * @param {Object} eventData
 */
function requirePublishedEvent(eventData) {
  if (!eventData || eventData.Status !== "published") {
    throw new HttpsError(
        "failed-precondition",
        "This event is not currently published.",
    );
  }
}

/**
 * Ensures an event can currently accept attendee actions.
 *
 * @param {Object} eventData
 */
function requireActivePublishedEvent(eventData) {
  requirePublishedEvent(eventData);

  const dateTime = eventData.DateTime;
  const eventTime = dateTime && typeof dateTime.toMillis === "function" ?
    dateTime.toMillis() : null;

  if (eventTime === null) {
    throw new HttpsError(
        "failed-precondition",
        "This event does not have a valid date.",
    );
  }

  if (eventTime <= Date.now()) {
    throw new HttpsError(
        "failed-precondition",
        "This event has already expired.",
    );
  }
}

/**
 * Signs the authenticated attendee up for an event.
 */
exports.signUpForEvent = onCall(async (request) => {
  const uid = requireAuthenticatedUid(request);
  const eventId = requireString(request.data, "eventId");
  const attendeeId = requireString(request.data, "attendeeId");

  const db = getFirestore();
  const eventRef = db.collection("events").doc(eventId);
  const attendeeRef = db.collection("attendees").doc(attendeeId);
  const membershipRef = eventRef.collection("attendees").doc(attendeeId);

  const result = await db.runTransaction(async (transaction) => {
    const eventSnapshot = await transaction.get(eventRef);
    const attendeeSnapshot = await transaction.get(attendeeRef);
    const membershipSnapshot = await transaction.get(membershipRef);

    if (!eventSnapshot.exists) {
      throw new HttpsError("not-found", "Event does not exist.");
    }

    if (!attendeeSnapshot.exists) {
      throw new HttpsError("not-found", "Attendee profile does not exist.");
    }

    const eventData = eventSnapshot.data();
    const attendeeData = attendeeSnapshot.data();

    requireOwner(attendeeData, uid, "attendee profile");

    if (attendeeData.DeletionPending === true) {
      throw new HttpsError(
          "failed-precondition",
          "This attendee profile is being deleted.",
      );
    }

    requireActivePublishedEvent(eventData);

    if (membershipSnapshot.exists) {
      return {signedUp: false};
    }

    transaction.set(membershipRef, {
      OwnerUid: uid,
      AttendeeName: attendeeData.AttendeeName || null,
      AttendeeProfile: attendeeData.AttendeeProfile || null,
      CheckedIn: false,
      CheckedInCount: 0,
    });

    transaction.update(attendeeRef, {
      signedInEvents: FieldValue.arrayUnion(eventId),
    });

    return {signedUp: true};
  });

  logger.info("Attendee sign-up command completed", {
    eventId,
    attendeeId,
    uid,
    signedUp: result.signedUp,
  });

  return result;
});

/**
 * Withdraws the authenticated attendee from an event.
 */
exports.withdrawFromEvent = onCall(async (request) => {
  const uid = requireAuthenticatedUid(request);
  const eventId = requireString(request.data, "eventId");
  const attendeeId = requireString(request.data, "attendeeId");

  const db = getFirestore();
  const membershipRef = db
      .collection("events")
      .doc(eventId)
      .collection("attendees")
      .doc(attendeeId);

  const membershipSnapshot = await membershipRef.get();

  if (!membershipSnapshot.exists) {
    return {withdrawn: false};
  }

  requireOwner(membershipSnapshot.data(), uid, "event membership");

  await membershipRef.delete();

  logger.info("Attendee withdrawal command completed", {
    eventId,
    attendeeId,
    uid,
  });

  return {withdrawn: true};
});

/**
 * Records a check-in for the authenticated attendee.
 */
exports.checkInToEvent = onCall(async (request) => {
  const uid = requireAuthenticatedUid(request);
  const eventId = requireString(request.data, "eventId");
  const attendeeId = requireString(request.data, "attendeeId");
  const locationInfo = requireString(request.data, "locationInfo");

  if (locationInfo.length > 250) {
    throw new HttpsError(
        "invalid-argument",
        "locationInfo is too long.",
    );
  }

  const db = getFirestore();
  const eventRef = db.collection("events").doc(eventId);
  const membershipRef = eventRef.collection("attendees").doc(attendeeId);

  const checkedIn = await db.runTransaction(async (transaction) => {
    const eventSnapshot = await transaction.get(eventRef);
    const membershipSnapshot = await transaction.get(membershipRef);

    if (!eventSnapshot.exists) {
      throw new HttpsError("not-found", "Event does not exist.");
    }

    requireActivePublishedEvent(eventSnapshot.data());

    if (!membershipSnapshot.exists) {
      return false;
    }

    const membershipData = membershipSnapshot.data();
    requireOwner(membershipData, uid, "event membership");

    const currentCount = Number.isFinite(membershipData.CheckedInCount) ?
      membershipData.CheckedInCount : 0;

    transaction.update(membershipRef, {
      CheckedIn: true,
      CheckedInCount: currentCount + 1,
      CheckInLocation: locationInfo,
    });

    return true;
  });

  logger.info("Attendee check-in command completed", {
    eventId,
    attendeeId,
    uid,
    checkedIn,
  });

  return {checkedIn};
});

/**
 * Sends an organizer-authored notification to attendees of an owned event.
 */
exports.sendEventNotification = onCall(async (request) => {
  const uid = requireAuthenticatedUid(request);
  const eventId = requireString(request.data, "eventId");
  const message = requireString(request.data, "message");

  if (message.length > 500) {
    throw new HttpsError(
        "invalid-argument",
        "message must be 500 characters or fewer.",
    );
  }

  const eventSnapshot = await getFirestore()
      .collection("events")
      .doc(eventId)
      .get();

  if (!eventSnapshot.exists) {
    throw new HttpsError("not-found", "Event does not exist.");
  }

  const eventData = eventSnapshot.data();
  requireOwner(eventData, uid, "event");
  requirePublishedEvent(eventData);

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

  logger.info("Attendee event notification sent", {
    eventId,
    uid,
    topic: eventId,
    messageId,
  });

  return {sent: true};
});

/**
 * Deletes every document in a subcollection in batches small enough to stay
 * below Firestore's per-batch write limit.
 *
 * @param {FirebaseFirestore.Firestore} db
 * @param {FirebaseFirestore.CollectionReference} collectionRef
 */
async function deleteCollectionDocuments(db, collectionRef) {
  const batchSize = 400;

  let snapshot = await collectionRef.limit(batchSize).get();

  while (!snapshot.empty) {
    const batch = db.batch();
    snapshot.docs.forEach((document) => batch.delete(document.ref));
    await batch.commit();

    snapshot = await collectionRef.limit(batchSize).get();
  }
}

/**
 * Deletes a Storage object while treating an already-missing object as clean.
 *
 * @param {Object} bucket
 * @param {string} objectPath
 */
async function deleteStorageObjectIfPresent(bucket, objectPath) {
  try {
    await bucket.file(objectPath).delete();
  } catch (error) {
    if (error && (error.code === 404 || error.code === "404")) {
      return;
    }

    throw error;
  }
}

/**
 * Deletes an event and all of its application-owned data.
 *
 * Normal callers must own the event. The debug admin override exists only for
 * the local Emulator Suite so the portfolio's debug-only admin tooling can
 * still demonstrate deleting arbitrary events without creating a production
 * admin role.
 */
exports.deleteEvent = onCall(async (request) => {
  const uid = requireAuthenticatedUid(request);
  const eventId = requireString(request.data, "eventId");
  const debugAdminOverride =
    request.data && request.data.debugAdminOverride === true;

  const db = getFirestore();
  const eventRef = db.collection("events").doc(eventId);
  const eventSnapshot = await eventRef.get();

  if (!eventSnapshot.exists) {
    return {deleted: false};
  }

  if (debugAdminOverride) {
    if (!process.env.FIRESTORE_EMULATOR_HOST) {
      throw new HttpsError(
          "permission-denied",
          "The admin override is available only in the local emulator.",
      );
    }
  } else {
    requireOwner(eventSnapshot.data(), uid, "event");
  }

  // Stop new attendee commands from succeeding while cleanup is underway.
  await eventRef.update({Status: "deleting"});

  await Promise.all([
    deleteCollectionDocuments(
        db,
        eventRef.collection("attendees"),
    ),
    deleteCollectionDocuments(
        db,
        eventRef.collection("notificationRequests"),
    ),
  ]);

  const bucket = getStorage().bucket();

  await Promise.all([
    deleteStorageObjectIfPresent(
        bucket,
        `eventPosters/${eventId}.jpg`,
    ),
    deleteStorageObjectIfPresent(
        bucket,
        `QRCodes/CheckIn/${eventId}.png`,
    ),
    deleteStorageObjectIfPresent(
        bucket,
        `QRCodes/Promotion/${eventId}.png`,
    ),
  ]);

  await eventRef.delete();

  logger.info("Event deletion command completed", {
    eventId,
    uid,
    debugAdminOverride,
  });

  return {deleted: true};
});
