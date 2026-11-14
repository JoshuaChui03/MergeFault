const {onCall, HttpsError} = require("firebase-functions/v2/https");
const logger = require("firebase-functions/logger");

const {getFirestore} = require("firebase-admin/firestore");
const {getStorage} = require("firebase-admin/storage");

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
 * Deletes an attendee profile and the event memberships owned by that profile.
 *
 * Normal callers may delete only their own attendee profile. The debug admin
 * override is accepted only by the local Emulator Suite so the portfolio demo
 * can still exercise the legacy admin tooling without creating a production
 * admin role.
 */
exports.deleteAttendee = onCall(async (request) => {
  const uid = requireAuthenticatedUid(request);
  const attendeeId = requireString(request.data, "attendeeId");
  const debugAdminOverride =
    request.data && request.data.debugAdminOverride === true;

  const db = getFirestore();
  const attendeeRef = db.collection("attendees").doc(attendeeId);
  const attendeeSnapshot = await attendeeRef.get();

  if (!attendeeSnapshot.exists) {
    return {deleted: false};
  }

  const attendeeData = attendeeSnapshot.data();

  if (debugAdminOverride) {
    if (!process.env.FIRESTORE_EMULATOR_HOST) {
      throw new HttpsError(
          "permission-denied",
          "The admin override is available only in the local emulator.",
      );
    }
  } else if (!attendeeData || attendeeData.OwnerUid !== uid) {
    throw new HttpsError(
        "permission-denied",
        "You do not own this attendee profile.",
    );
  }

  // Prevent new attendee commands from succeeding while deletion is underway.
  await attendeeRef.update({DeletionPending: true});

  const signedInEvents = Array.isArray(attendeeData.signedInEvents) ?
    attendeeData.signedInEvents.filter((eventId) =>
      typeof eventId === "string" && eventId.length > 0,
    ) :
    [];

  await Promise.all(signedInEvents.map((eventId) =>
    db.collection("events")
        .doc(eventId)
        .collection("attendees")
        .doc(attendeeId)
        .delete(),
  ));

  await deleteStorageObjectIfPresent(
      getStorage().bucket(),
      `attendeeProfileImages/${attendeeId}.jpg`,
  );

  await attendeeRef.delete();

  logger.info("Attendee deletion command completed", {
    attendeeId,
    uid,
    debugAdminOverride,
    membershipCount: signedInEvents.length,
  });

  return {deleted: true};
});
