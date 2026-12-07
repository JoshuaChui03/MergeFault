const {onCall, HttpsError} = require("firebase-functions/v2/https");
const {deliverNotification} = require("./notificationDelivery");
const {receivesAttendeeHistory, eligibleAttendee} =
  require("./notificationPolicy");
const logger = require("firebase-functions/logger");
const {
  CHECK_IN_RADIUS_METERS, MAX_ACCURACY_METERS,
  MAX_LOCATION_AGE_MILLIS, FUTURE_LOCATION_TOLERANCE_MILLIS,
  isValidCoordinates, distanceMeters,
} = require("./geofence");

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
 * Returns a required boolean from callable request data.
 *
 * @param {Object} data
 * @param {string} fieldName
 * @return {boolean}
 */
function requireBoolean(data, fieldName) {
  const value = data && data[fieldName];

  if (typeof value !== "boolean") {
    throw new HttpsError(
        "invalid-argument",
        `${fieldName} must be a boolean.`,
    );
  }

  return value;
}

/**
 * Returns a required finite number from callable request data.
 *
 * @param {Object} data
 * @param {string} fieldName
 * @return {number}
 */
function requireNumber(data, fieldName) {
  const value = data && data[fieldName];

  if (typeof value !== "number" || !Number.isFinite(value)) {
    throw new HttpsError(
        "invalid-argument",
        `${fieldName} must be a finite number.`,
    );
  }

  return value;
}

/**
 * Validates an optional attendee limit.
 *
 * @param {*} value
 * @return {?number}
 */
function validateAttendeeLimit(value) {
  if (value === null || typeof value === "undefined") {
    return null;
  }

  if (!Number.isInteger(value) || value <= 0) {
    throw new HttpsError(
        "invalid-argument",
        "attendeeLimit must be a positive integer or null.",
    );
  }

  return value;
}

/**
 * Validates the common editable event fields sent by Android.
 *
 * @param {Object} data
 * @return {Object}
 */
function parseEditableEventData(data) {
  const eventName = requireString(data, "eventName");
  const location = requireString(data, "location");
  const placeId = requireString(data, "placeId");
  const description = requireString(data, "description");
  const dateTimeMillis = requireNumber(data, "dateTimeMillis");
  const geoLocOn = requireBoolean(data, "geoLocOn");
  const attendeeLimit = validateAttendeeLimit(data.attendeeLimit);
  // Coordinates are resolved from Google Places by the organizer client.
  // Never enable a location restriction without a valid venue center.
  let latitude = null;
  let longitude = null;
  if (geoLocOn) {
    latitude = requireNumber(data, "checkInLatitude");
    longitude = requireNumber(data, "checkInLongitude");
    if (!isValidCoordinates(latitude, longitude)) {
      throw new HttpsError("invalid-argument", "Invalid event coordinates.");
    }
  }

  if (eventName.length > 120) {
    throw new HttpsError(
        "invalid-argument",
        "eventName must be 120 characters or fewer.",
    );
  }

  if (location.length > 500 || placeId.length > 500) {
    throw new HttpsError(
        "invalid-argument",
        "Event location data is too long.",
    );
  }

  if (description.length > 4000) {
    throw new HttpsError(
        "invalid-argument",
        "description must be 4000 characters or fewer.",
    );
  }

  return {
    EventName: eventName,
    Location: location,
    PlaceID: placeId,
    Description: description,
    DateTime: new Date(dateTimeMillis),
    GeoLocOn: geoLocOn,
    CheckInLatitude: latitude,
    CheckInLongitude: longitude,
    AttendeeLimit: attendeeLimit,
  };
}

/**
 * Creates an owned unpublished draft event.
 */
exports.createDraftEvent = onCall(async (request) => {
  const uid = requireAuthenticatedUid(request);
  const eventData = parseEditableEventData(request.data);

  const eventRef = getFirestore().collection("events").doc();

  await eventRef.set({
    ...eventData,
    OwnerUid: uid,
    EventPoster: null,
    EventID: eventRef.id,
    Status: "draft",
  });

  logger.info("Event draft created", {
    eventId: eventRef.id,
    uid,
  });

  return {eventId: eventRef.id};
});

/**
 * Attaches the uploaded poster URL to an owned draft event.
 */
exports.updateEventPoster = onCall(async (request) => {
  const uid = requireAuthenticatedUid(request);
  const eventId = requireString(request.data, "eventId");
  const eventPosterUrl = requireString(request.data, "eventPosterUrl");

  if (eventPosterUrl.length > 4096) {
    throw new HttpsError(
        "invalid-argument",
        "eventPosterUrl is too long.",
    );
  }

  const eventRef = getFirestore().collection("events").doc(eventId);
  const eventSnapshot = await eventRef.get();

  if (!eventSnapshot.exists) {
    throw new HttpsError("not-found", "Event does not exist.");
  }

  const eventData = eventSnapshot.data();
  requireOwner(eventData, uid, "event");

  if (eventData.Status !== "draft") {
    throw new HttpsError(
        "failed-precondition",
        "Only a draft event can attach its initial poster this way.",
    );
  }

  await eventRef.update({EventPoster: eventPosterUrl});

  return {updated: true};
});

/**
 * Updates editable fields on an event owned by the authenticated organizer.
 */
exports.updateEvent = onCall(async (request) => {
  const uid = requireAuthenticatedUid(request);
  const eventId = requireString(request.data, "eventId");
  const editableData = parseEditableEventData(request.data);
  const eventPosterUrl = request.data && request.data.eventPosterUrl;

  if (typeof eventPosterUrl !== "undefined") {
    if (typeof eventPosterUrl !== "string" ||
        eventPosterUrl.trim().length === 0 ||
        eventPosterUrl.length > 4096) {
      throw new HttpsError(
          "invalid-argument",
          "eventPosterUrl must be a valid non-empty string.",
      );
    }

    editableData.EventPoster = eventPosterUrl.trim();
  }

  const db = getFirestore();
  const eventRef = db.collection("events").doc(eventId);
  await db.runTransaction(async (transaction) => {
    const eventSnapshot = await transaction.get(eventRef);
    if (!eventSnapshot.exists) {
      throw new HttpsError("not-found", "Event does not exist.");
    }

    const eventData = eventSnapshot.data();
    requireOwner(eventData, uid, "event");

    if (eventData.Status !== "draft" && eventData.Status !== "published") {
      throw new HttpsError(
          "failed-precondition",
          "This event cannot currently be edited.",
      );
    }

    // Do not allow reducing capacity below the current enrollment.
    // Read before writing, in the same transaction as the event update.
    if (editableData.AttendeeLimit !== null) {
      const members = await transaction.get(eventRef.collection("attendees"));
      if (members.size > editableData.AttendeeLimit) {
        throw new HttpsError(
            "failed-precondition",
            "The attendee limit cannot be below current registration count.",
        );
      }
    }

    // The radius is a backend constant, not event data. Remove a legacy
    // value when an older event is edited.
    transaction.update(eventRef, {
      ...editableData,
      CheckInRadiusMeters: FieldValue.delete(),
    });
  });

  logger.info("Event updated", {
    eventId,
    uid,
  });

  return {updated: true};
});

/**
 * Publishes an owned draft after its initial poster has been attached.
 */
exports.publishEvent = onCall(async (request) => {
  const uid = requireAuthenticatedUid(request);
  const eventId = requireString(request.data, "eventId");

  const eventRef = getFirestore().collection("events").doc(eventId);
  const eventSnapshot = await eventRef.get();

  if (!eventSnapshot.exists) {
    throw new HttpsError("not-found", "Event does not exist.");
  }

  const eventData = eventSnapshot.data();
  requireOwner(eventData, uid, "event");

  if (eventData.Status !== "draft") {
    throw new HttpsError(
        "failed-precondition",
        "Only a draft event can be published.",
    );
  }

  if (typeof eventData.EventPoster !== "string" ||
      eventData.EventPoster.length === 0) {
    throw new HttpsError(
        "failed-precondition",
        "The event poster must be uploaded before publishing.",
    );
  }

  // Older drafts may still have the redundant pre-refinement radius field.
  await eventRef.update({
    Status: "published",
    CheckInRadiusMeters: FieldValue.delete(),
  });

  logger.info("Event published", {
    eventId,
    uid,
  });

  return {published: true};
});

/**
 * Deletes an owned unfinished draft and its poster.
 */
exports.deleteDraftEvent = onCall(async (request) => {
  const uid = requireAuthenticatedUid(request);
  const eventId = requireString(request.data, "eventId");

  const db = getFirestore();
  const eventRef = db.collection("events").doc(eventId);
  const eventSnapshot = await eventRef.get();

  if (!eventSnapshot.exists) {
    return {deleted: false};
  }

  const eventData = eventSnapshot.data();
  requireOwner(eventData, uid, "event");

  if (eventData.Status !== "draft") {
    throw new HttpsError(
        "failed-precondition",
        "Only an unfinished draft can be discarded this way.",
    );
  }

  await deleteStorageObjectIfPresent(
      getStorage().bucket(),
      `eventPosters/${eventId}.jpg`,
  );

  await eventRef.delete();

  logger.info("Event draft deleted", {
    eventId,
    uid,
  });

  return {deleted: true};
});

/**
 * Lists reusable QR-code IDs owned by the authenticated organizer.
 *
 * Reusable QR pairs are registered when an event is deleted. Keeping a small
 * ownership document avoids exposing broad Storage listing to Android and
 * prevents one organizer from claiming another organizer's orphaned QR pair.
 */
exports.listReusableQrIds = onCall(async (request) => {
  const uid = requireAuthenticatedUid(request);
  const draftEventId = requireString(request.data, "draftEventId");

  const db = getFirestore();
  const bucket = getStorage().bucket();
  const draftSnapshot = await db.collection("events").doc(draftEventId).get();

  if (!draftSnapshot.exists) {
    throw new HttpsError("not-found", "Draft event does not exist.");
  }

  const draftData = draftSnapshot.data();
  requireOwner(draftData, uid, "draft event");

  if (draftData.Status !== "draft") {
    throw new HttpsError(
        "failed-precondition",
        "Only an unfinished draft can reuse QR codes.",
    );
  }

  const reusableSnapshot = await db
      .collection("reusableQrCodes")
      .where("OwnerUid", "==", uid)
      .get();

  const reusableIds = [];

  await Promise.all(reusableSnapshot.docs.map(async (document) => {
    const data = document.data();
    const available = data.Status === "available";
    const callerReservation = data.Status === "reserved" &&
      data.ReservedByDraftId === draftEventId;

    if (!available && !callerReservation) {
      return;
    }

    const eventId = document.id;
    const [checkInExistsResult, promotionExistsResult] = await Promise.all([
      bucket.file(`QRCodes/CheckIn/${eventId}.png`).exists(),
      bucket.file(`QRCodes/Promotion/${eventId}.png`).exists(),
    ]);

    if (checkInExistsResult[0] && promotionExistsResult[0]) {
      reusableIds.push(eventId);
    }
  }));

  reusableIds.sort();
  return {eventIds: reusableIds};
});

/**
 * Reserves an owned reusable QR ID before Android uploads the replacement
 * poster. The reuse_pending event creates the ownership document that future
 * Storage rules can authorize against.
 */
exports.prepareQrReuse = onCall(async (request) => {
  const uid = requireAuthenticatedUid(request);
  const draftEventId = requireString(request.data, "draftEventId");
  const reusedEventId = requireString(request.data, "reusedEventId");

  if (draftEventId === reusedEventId) {
    throw new HttpsError(
        "invalid-argument",
        "The reused QR ID must differ from the draft event ID.",
    );
  }

  const db = getFirestore();
  const bucket = getStorage().bucket();
  const [checkInExistsResult, promotionExistsResult] = await Promise.all([
    bucket.file(`QRCodes/CheckIn/${reusedEventId}.png`).exists(),
    bucket.file(`QRCodes/Promotion/${reusedEventId}.png`).exists(),
  ]);

  if (!checkInExistsResult[0] || !promotionExistsResult[0]) {
    throw new HttpsError(
        "failed-precondition",
        "The selected QR-code pair is no longer available for reuse.",
    );
  }

  const draftRef = db.collection("events").doc(draftEventId);
  const reusedRef = db.collection("events").doc(reusedEventId);
  const reusableRef = db.collection("reusableQrCodes").doc(reusedEventId);

  await db.runTransaction(async (transaction) => {
    const [draftSnapshot, reusedSnapshot, reusableSnapshot] =
      await Promise.all([
        transaction.get(draftRef),
        transaction.get(reusedRef),
        transaction.get(reusableRef),
      ]);

    if (!draftSnapshot.exists) {
      throw new HttpsError("not-found", "Draft event does not exist.");
    }

    if (!reusableSnapshot.exists) {
      throw new HttpsError(
          "failed-precondition",
          "This QR-code pair is not registered for reuse.",
      );
    }

    const draftData = draftSnapshot.data();
    const reusableData = reusableSnapshot.data();

    requireOwner(draftData, uid, "draft event");
    requireOwner(reusableData, uid, "reusable QR-code pair");

    if (draftData.Status !== "draft") {
      throw new HttpsError(
          "failed-precondition",
          "Only an unfinished draft can reuse QR codes.",
      );
    }

    const reusableAvailable = reusableData.Status === "available";
    const sameRegistryReservation = reusableData.Status === "reserved" &&
      reusableData.ReservedByDraftId === draftEventId;

    if (!reusableAvailable && !sameRegistryReservation) {
      throw new HttpsError(
          "already-exists",
          "That QR-code pair is already reserved.",
      );
    }

    if (reusedSnapshot.exists) {
      const reusedData = reusedSnapshot.data();
      const sameEventReservation = reusedData.Status === "reuse_pending" &&
        reusedData.OwnerUid === uid &&
        reusedData.ReuseSourceDraftId === draftEventId;

      if (!sameEventReservation) {
        throw new HttpsError(
            "already-exists",
            "That QR-code ID is already in use by an event.",
        );
      }
      // Clean up a legacy reservation on retry as well.
      transaction.update(reusedRef, {
        CheckInRadiusMeters: FieldValue.delete(),
      });
    } else {
      transaction.set(reusedRef, {
        Location: draftData.Location || "",
        PlaceID: draftData.PlaceID || "",
        DateTime: draftData.DateTime || null,
        AttendeeLimit: typeof draftData.AttendeeLimit === "number" ?
          draftData.AttendeeLimit : null,
        EventName: draftData.EventName || "",
        Description: draftData.Description || "",
        GeoLocOn: draftData.GeoLocOn === true,
        CheckInLatitude: Number.isFinite(draftData.CheckInLatitude) ?
          draftData.CheckInLatitude : null,
        CheckInLongitude: Number.isFinite(draftData.CheckInLongitude) ?
          draftData.CheckInLongitude : null,
        OwnerUid: uid,
        EventPoster: null,
        EventID: reusedEventId,
        Status: "reuse_pending",
        ReuseSourceDraftId: draftEventId,
      });
    }

    transaction.set(reusableRef, {
      OwnerUid: uid,
      Status: "reserved",
      ReservedByDraftId: draftEventId,
      UpdatedAt: FieldValue.serverTimestamp(),
    }, {merge: true});
  });

  logger.info("QR reuse reserved", {
    draftEventId,
    reusedEventId,
    uid,
  });

  return {prepared: true};
});

/**
 * Publishes a prepared QR-reuse event after Android uploads its poster.
 */
exports.finalizeQrReuse = onCall(async (request) => {
  const uid = requireAuthenticatedUid(request);
  const draftEventId = requireString(request.data, "draftEventId");
  const reusedEventId = requireString(request.data, "reusedEventId");
  const eventPosterUrl = requireString(request.data, "eventPosterUrl");

  if (eventPosterUrl.length > 4096) {
    throw new HttpsError(
        "invalid-argument",
        "eventPosterUrl is too long.",
    );
  }

  const db = getFirestore();
  const draftRef = db.collection("events").doc(draftEventId);
  const reusedRef = db.collection("events").doc(reusedEventId);
  const reusableRef = db.collection("reusableQrCodes").doc(reusedEventId);

  await db.runTransaction(async (transaction) => {
    const [draftSnapshot, reusedSnapshot, reusableSnapshot] =
      await Promise.all([
        transaction.get(draftRef),
        transaction.get(reusedRef),
        transaction.get(reusableRef),
      ]);

    if (!draftSnapshot.exists) {
      throw new HttpsError("not-found", "Draft event does not exist.");
    }

    if (!reusedSnapshot.exists || !reusableSnapshot.exists) {
      throw new HttpsError(
          "not-found",
          "QR reuse reservation does not exist.",
      );
    }

    const draftData = draftSnapshot.data();
    const reusedData = reusedSnapshot.data();
    const reusableData = reusableSnapshot.data();

    requireOwner(draftData, uid, "draft event");
    requireOwner(reusedData, uid, "QR reuse reservation");
    requireOwner(reusableData, uid, "reusable QR-code pair");

    if (draftData.Status !== "draft" ||
        reusedData.Status !== "reuse_pending" ||
        reusedData.ReuseSourceDraftId !== draftEventId ||
        reusableData.Status !== "reserved" ||
        reusableData.ReservedByDraftId !== draftEventId) {
      throw new HttpsError(
          "failed-precondition",
          "The QR reuse reservation is no longer valid.",
      );
    }

    transaction.update(reusedRef, {
      EventPoster: eventPosterUrl,
      Status: "published",
      ReuseSourceDraftId: FieldValue.delete(),
      CheckInRadiusMeters: FieldValue.delete(),
    });
    transaction.delete(draftRef);
    transaction.delete(reusableRef);
  });

  try {
    await deleteStorageObjectIfPresent(
        getStorage().bucket(),
        `eventPosters/${draftEventId}.jpg`,
    );
  } catch (error) {
    logger.warn("Published reused event but draft poster cleanup failed", {
      draftEventId,
      reusedEventId,
      error: error.message,
    });
  }

  logger.info("QR reuse finalized", {
    draftEventId,
    reusedEventId,
    uid,
  });

  return {published: true};
});

/**
 * Cancels an unfinished QR reuse reservation while preserving the source draft
 * and returning the QR pair to the reusable pool.
 */
exports.cancelQrReuse = onCall(async (request) => {
  const uid = requireAuthenticatedUid(request);
  const draftEventId = requireString(request.data, "draftEventId");
  const reusedEventId = requireString(request.data, "reusedEventId");

  const db = getFirestore();
  const reusedRef = db.collection("events").doc(reusedEventId);
  const reusableRef = db.collection("reusableQrCodes").doc(reusedEventId);

  await db.runTransaction(async (transaction) => {
    const [reusedSnapshot, reusableSnapshot] = await Promise.all([
      transaction.get(reusedRef),
      transaction.get(reusableRef),
    ]);

    if (!reusedSnapshot.exists && !reusableSnapshot.exists) {
      return;
    }

    if (reusedSnapshot.exists) {
      const reusedData = reusedSnapshot.data();
      requireOwner(reusedData, uid, "QR reuse reservation");

      if (reusedData.Status !== "reuse_pending" ||
          reusedData.ReuseSourceDraftId !== draftEventId) {
        throw new HttpsError(
            "failed-precondition",
            "This event is not an active QR reuse reservation.",
        );
      }

      transaction.delete(reusedRef);
    }

    if (reusableSnapshot.exists) {
      const reusableData = reusableSnapshot.data();
      requireOwner(reusableData, uid, "reusable QR-code pair");

      if (reusableData.Status === "reserved" &&
          reusableData.ReservedByDraftId !== draftEventId) {
        throw new HttpsError(
            "failed-precondition",
            "This QR-code pair is reserved by another draft.",
        );
      }

      transaction.set(reusableRef, {
        OwnerUid: uid,
        Status: "available",
        ReservedByDraftId: FieldValue.delete(),
        UpdatedAt: FieldValue.serverTimestamp(),
      }, {merge: true});
    }
  });

  await deleteStorageObjectIfPresent(
      getStorage().bucket(),
      `eventPosters/${reusedEventId}.jpg`,
  );

  logger.info("QR reuse reservation cancelled", {
    draftEventId,
    reusedEventId,
    uid,
  });

  return {cancelled: true};
});

/**
 * Signs the authenticated attendee up for an event.
 */
exports.signUpForEvent = onCall(async (request) => {
  const uid = requireAuthenticatedUid(request);
  const eventId = requireString(request.data, "eventId");
  const attendeeId = uid; // Attendee identity is supplied by Firebase Auth.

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

    // Read the actual members rather than trusting an old cached count.
    // This works with events created before capacity enforcement was added.
    const limit = eventData.AttendeeLimit;
    if (Number.isInteger(limit) && limit > 0) {
      const members = await transaction.get(eventRef.collection("attendees"));
      if (members.size >= limit) {
        throw new HttpsError("resource-exhausted", "This event is full.");
      }
    }

    transaction.set(membershipRef, {
      AttendeeName: attendeeData.AttendeeName || null,
      AttendeeProfile: attendeeData.AttendeeProfile || null,
      CheckedIn: false,
      CheckedInCount: 0,
      notifyEnabled: true,
    });

    transaction.update(attendeeRef, {
      signedInEvents: FieldValue.arrayUnion(eventId),
    });

    // All successful sign-ups write this same event document. That
    // serializes competing transactions for the last available place.
    transaction.update(eventRef, {
      MembershipRevision: FieldValue.increment(1),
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
  const attendeeId = uid; // Attendee identity is supplied by Firebase Auth.

  const db = getFirestore();
  const eventRef = db.collection("events").doc(eventId);
  const membershipRef = eventRef.collection("attendees").doc(attendeeId);
  const attendeeRef = db.collection("attendees").doc(attendeeId);

  const withdrawn = await db.runTransaction(async (transaction) => {
    const [eventSnapshot, membershipSnapshot, attendeeSnapshot] =
      await Promise.all([
        transaction.get(eventRef),
        transaction.get(membershipRef),
        transaction.get(attendeeRef),
      ]);

    if (!membershipSnapshot.exists) {
      // Also clean up stale signedInEvents values from older withdrawals.
      if (attendeeSnapshot.exists) {
        transaction.update(attendeeRef, {
          signedInEvents: FieldValue.arrayRemove(eventId),
        });
      }
      return false;
    }

    transaction.delete(membershipRef);
    if (attendeeSnapshot.exists) {
      transaction.update(attendeeRef, {
        signedInEvents: FieldValue.arrayRemove(eventId),
      });
    }
    // Match sign-up's event write so joins and withdrawals are serialized.
    // An event might already have been removed during cleanup.
    if (eventSnapshot.exists) {
      transaction.update(eventRef, {
        MembershipRevision: FieldValue.increment(1),
      });
    }
    return true;
  });

  logger.info("Attendee withdrawal command completed", {
    eventId,
    attendeeId,
    uid,
  });

  return {withdrawn};
});

/**
 * Records a check-in for the authenticated attendee.
 */
exports.checkInToEvent = onCall(async (request) => {
  const uid = requireAuthenticatedUid(request);
  const eventId = requireString(request.data, "eventId");
  const attendeeId = uid; // Attendee identity is supplied by Firebase Auth.
  // If the event requires on-site check-in, validate the structured location
  // inside the same transaction that increments attendance.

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

    const eventData = eventSnapshot.data();
    let locationInfo = null;
    if (eventData.GeoLocOn === true) {
      const eventLatitude = eventData.CheckInLatitude;
      const eventLongitude = eventData.CheckInLongitude;
      if (!isValidCoordinates(eventLatitude, eventLongitude)) {
        throw new HttpsError("failed-precondition",
            "This event needs its venue location configured before check-in.",
            {reason: "event-location-missing"});
      }

      const latitude = request.data && request.data.latitude;
      const longitude = request.data && request.data.longitude;
      if (!isValidCoordinates(latitude, longitude)) {
        throw new HttpsError("invalid-argument",
            "A valid current location is required for on-site check-in.");
      }

      const accuracy = request.data && request.data.accuracyMeters;
      if (typeof accuracy !== "number" || !Number.isFinite(accuracy) ||
          accuracy < 0 || accuracy > MAX_ACCURACY_METERS) {
        throw new HttpsError("failed-precondition",
            "Location accuracy is insufficient. Try again outdoors.",
            {reason: "inaccurate-location"});
      }
      const locationTime = request.data && request.data.locationTimeMillis;
      const age = Date.now() - locationTime;
      if (!Number.isSafeInteger(locationTime) ||
          age > MAX_LOCATION_AGE_MILLIS ||
          age < -FUTURE_LOCATION_TOLERANCE_MILLIS) {
        throw new HttpsError("failed-precondition",
            "Location reading is too old. Try again.",
            {reason: "stale-location"});
      }

      const distance = distanceMeters(latitude, longitude,
          eventLatitude, eventLongitude);
      // The backend owns the radius; a client-supplied radius is ignored.
      if (distance > CHECK_IN_RADIUS_METERS) {
        throw new HttpsError("failed-precondition",
            "You must be near the event venue to check in.",
            {reason: "outside-radius", distanceMeters: Math.round(distance),
              radiusMeters: CHECK_IN_RADIUS_METERS});
      }
      locationInfo = `Latitude: ${latitude}, Longitude: ${longitude}`;
    }

    const membershipData = membershipSnapshot.data();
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
 * An attendee may change only their own current event membership preference.
 */
exports.setEventNotificationPreference = onCall(async (request) => {
  const uid = requireAuthenticatedUid(request);
  const eventId = requireString(request.data, "eventId");
  const enabled = requireBoolean(request.data, "enabled");
  const db = getFirestore();
  const eventRef = db.collection("events").doc(eventId);
  const memberRef = eventRef.collection("attendees").doc(uid);
  await db.runTransaction(async (tx) => {
    const [eventDoc, memberDoc] = await Promise.all([
      tx.get(eventRef), tx.get(memberRef),
    ]);
    if (!eventDoc.exists || !memberDoc.exists) {
      throw new HttpsError("not-found", "Current event membership not found.");
    }
    const eventData = eventDoc.data();
    requirePublishedEvent(eventData);
    tx.update(memberRef, {notifyEnabled: enabled});
  });
  return {enabled};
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

  const db = getFirestore();
  const members = await db.collection("events").doc(eventId)
      .collection("attendees").get();
  // Membership determines who gets an inbox record. Both preferences
  // determine who also gets a system push attempt.
  const recipientIds = members.docs.filter((member) =>
    receivesAttendeeHistory(member.data())).map((member) => member.id);
  const selectedForPush = await Promise.all(members.docs.map(async (member) => {
    if (member.data().notifyEnabled === false) return null;
    const profile = await db.collection("attendees").doc(member.id).get();
    return eligibleAttendee(member.data(),
        profile.exists ? profile.data() : null) ? member.id : null;
  }));
  const pushRecipients = selectedForPush.filter((uid) => uid !== null);

  const result = await deliverNotification({
    db, messaging: getMessaging(), recipients: recipientIds, pushRecipients,
    title: eventName, body: message, eventId,
    audience: "attendee",
  });
  logger.info("Attendee event announcement processed", {
    eventId, uid, ...result,
  });
  return {sent: true, ...result};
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
 * Deletes an event and its event-specific data while preserving a complete QR
 * pair for future reuse.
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
  const reusableRef = db.collection("reusableQrCodes").doc(eventId);
  const eventSnapshot = await eventRef.get();

  if (!eventSnapshot.exists) {
    return {deleted: false};
  }

  const eventData = eventSnapshot.data();

  if (debugAdminOverride) {
    require("./demoAdmin").requireLocalDemoAdmin(request);
  } else {
    requireOwner(eventData, uid, "event");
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
  const [checkInExistsResult, promotionExistsResult] = await Promise.all([
    bucket.file(`QRCodes/CheckIn/${eventId}.png`).exists(),
    bucket.file(`QRCodes/Promotion/${eventId}.png`).exists(),
  ]);
  const hasReusableQrPair =
    checkInExistsResult[0] && promotionExistsResult[0];
  const ownerUid = typeof eventData.OwnerUid === "string" ?
    eventData.OwnerUid : null;

  // Posters are event-specific and are never reused.
  await deleteStorageObjectIfPresent(
      bucket,
      `eventPosters/${eventId}.jpg`,
  );

  if (hasReusableQrPair && ownerUid) {
    await reusableRef.set({
      OwnerUid: ownerUid,
      Status: "available",
      SourceEventName: eventData.EventName || null,
      UpdatedAt: FieldValue.serverTimestamp(),
    });
  } else {
    // An incomplete or unowned legacy QR pair cannot be reused safely.
    await Promise.all([
      deleteStorageObjectIfPresent(
          bucket,
          `QRCodes/CheckIn/${eventId}.png`,
      ),
      deleteStorageObjectIfPresent(
          bucket,
          `QRCodes/Promotion/${eventId}.png`,
      ),
      reusableRef.delete(),
    ]);
  }

  await eventRef.delete();

  logger.info("Event deletion command completed", {
    eventId,
    uid,
    debugAdminOverride,
    qrPreservedForReuse: hasReusableQrPair && Boolean(ownerUid),
  });

  return {
    deleted: true,
    qrPreservedForReuse: hasReusableQrPair && Boolean(ownerUid),
  };
});
