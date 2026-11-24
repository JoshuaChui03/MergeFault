const {onCall, HttpsError} = require("firebase-functions/v2/https");
const {FieldValue, getFirestore} = require("firebase-admin/firestore");

/**
 * An FCM token identifies an app installation; the authenticated caller
 * identifies the owner. Never accept a UID provided in request.data.
 *
 * @param {Object} request A Firebase callable request
 * @return {{uid: string, token: string}} Validated registration
 */
function parseRegistration(request) {
  const uid = request.auth && request.auth.uid;
  if (typeof uid !== "string" || uid.length === 0) {
    throw new HttpsError("unauthenticated", "Sign in before registering push");
  }

  const token = request.data && request.data.token;
  if (typeof token !== "string" || token.length === 0 ||
      token.length > 4096 || /\s/.test(token)) {
    throw new HttpsError("invalid-argument", "Invalid FCM registration token");
  }
  return {uid, token};
}

/**
 * Save one current FCM token per authenticated UID. Calling this on every app
 * startup also refreshes updatedAt; a rotated token overwrites the old one.
 * If the same token was previously registered under another anonymous UID,
 * remove that stale registration in the same transaction. This matters if the
 * app's Auth identity changes without its FCM installation changing.
 *
 * @param {Object} request Callable request
 * @param {Object} db Firestore Admin SDK instance
 * @param {Function} timestamp Returns a server-generated timestamp sentinel
 * @return {Promise<Object>} Confirmation without leaking the token
 */
async function registerToken(request, db, timestamp) {
  const {uid, token} = parseRegistration(request);
  const registrations = db.collection("pushRegistrations");
  await db.runTransaction(async (transaction) => {
    const existing = await transaction.get(
        registrations.where("fcmToken", "==", token));
    for (const document of existing.docs) {
      if (document.id !== uid) {
        transaction.delete(document.ref);
      }
    }
    transaction.set(registrations.doc(uid), {
      fcmToken: token,
      updatedAt: timestamp(),
    });
  });
  return {registered: true};
}

/**
 * Compare before deleting so a delayed invalid-token report cannot remove a
 * newly refreshed registration. Used by direct delivery in the next patch.
 *
 * @param {Object} db Firestore Admin SDK instance
 * @param {string} uid Registration owner
 * @param {string} failedToken Token reported invalid by FCM
 * @return {Promise<boolean>} Whether a matching record was removed
 */
async function removeInvalidToken(db, uid, failedToken) {
  return db.runTransaction(async (transaction) => {
    const ref = db.collection("pushRegistrations").doc(uid);
    const snapshot = await transaction.get(ref);
    if (!snapshot.exists || snapshot.get("fcmToken") !== failedToken) {
      return false;
    }
    transaction.delete(ref);
    return true;
  });
}

const registerPushToken = onCall(async (request) => {
  return registerToken(request, getFirestore(),
      () => FieldValue.serverTimestamp());
});

module.exports = {
  registerPushToken,
  parseRegistration,
  registerToken,
  removeInvalidToken,
};
