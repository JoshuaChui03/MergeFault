const {createHash} = require("node:crypto");
const {FieldValue} = require("firebase-admin/firestore");
const logger = require("firebase-functions/logger");
const {removeInvalidToken} = require("./pushRegistrations");
const {isInvalidRegistration} = require("./notificationPolicy");

/**
 * Saves one inbox record for each recipient independently of push delivery.
 * Only pushRecipients (defaulting to recipients) receive FCM attempts.
 * A deterministic ID for Firestore triggers prevents duplicate inbox entries
 * if an event is retried. No token is required for the inbox to work.
 *
 * @param {Object} options Delivery services and recipients
 * @return {Promise<Object>} Number of records and accepted FCM sends
 */
async function deliverNotification(options) {
  const {db, messaging, recipients, title, body, eventId, audience,
    deliveryKey} = options;
  // Organizers keep the existing default: all history recipients get a push.
  // Attendee announcements can pass a smaller push-eligible UID set.
  const pushEligible = new Set(options.pushRecipients === undefined ?
    recipients : options.pushRecipients);
  const registrations = db.collection("pushRegistrations");
  const deliveries = [];
  let saved = 0;

  for (const uid of new Set(recipients)) {
    const collection = db.collection("notifications").doc(uid)
        .collection("allnotifications");
    const id = deliveryKey ? createHash("sha256")
        .update(`${deliveryKey}:${uid}`).digest("hex") : null;
    const record = id ? collection.doc(id) : collection.doc();
    const data = {
      title, message: body, eventId,
      audience, isRead: false,
      createdAt: FieldValue.serverTimestamp(),
    };

    try {
      if (id) {
        await record.create(data);
      } else {
        await record.set(data);
      }
    } catch (error) {
      // A replayed trigger must not create or push a duplicate notification.
      if (id && (error.code === 6 || error.code === "already-exists")) {
        continue;
      }
      throw error;
    }
    saved++;

    // Always save the inbox record, but skip token lookup for push opt-outs.
    if (!pushEligible.has(uid)) continue;

    const registration = await registrations.doc(uid).get();
    const token = registration.exists && registration.get("fcmToken");
    if (typeof token === "string" && token.length > 0) {
      deliveries.push({uid, token});
    }
  }

  let accepted = 0;
  let failed = 0;
  for (let i = 0; i < deliveries.length; i += 500) {
    const batch = deliveries.slice(i, i + 500);
    let response;
    try {
      response = await messaging.sendEachForMulticast({
        tokens: batch.map((item) => item.token),
        notification: {title, body},
        data: {eventId, audience},
      });
    } catch (error) {
      // A temporary FCM outage should not discard the saved in-app inbox.
      failed += batch.length;
      logger.error("FCM multicast request failed", {error: error.message});
      continue;
    }
    accepted += response.successCount;
    failed += response.failureCount;
    await Promise.all(response.responses.map(async (result, index) => {
      if (!result.success && isInvalidRegistration(result.error)) {
        await removeInvalidToken(db, batch[index].uid, batch[index].token);
      } else if (!result.success) {
        logger.warn("FCM direct delivery failed", {
          recipient: batch[index].uid,
          errorCode: result.error && result.error.code,
        });
      }
    }));
  }
  return {saved, accepted, failed};
}

module.exports = {deliverNotification};
