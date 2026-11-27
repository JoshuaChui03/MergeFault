/**
 * Rejects membership records from previous generations of reused QR codes.
 * @param {?string} eventInstanceId Current logical event identifier
 * @param {?string} memberInstanceId Membership's logical event identifier
 * @return {boolean} Whether the generations agree
 */
function matchesInstance(eventInstanceId, memberInstanceId) {
  return (eventInstanceId || null) === (memberInstanceId || null);
}

/**
 * Filters membership and profile preferences before sending.
 * @param {Object} member Event attendee membership document
 * @param {Object} profile Attendee profile document
 * @param {?string} eventInstanceId Event generation identifier
 * @return {boolean} Whether the attendee accepts announcements
 */
function eligibleAttendee(member, profile, eventInstanceId) {
  return Boolean(member && profile && profile.notifChecked === true &&
      member.notifyEnabled !== false &&
      matchesInstance(eventInstanceId, member.EventInstanceId));
}

/**
 * Only permanent token errors permit removing a push registration.
 * @param {Object} error Firebase Messaging error
 * @return {boolean} Whether the registration is permanently invalid
 */
function isInvalidRegistration(error) {
  return Boolean(error && [
    "messaging/registration-token-not-registered",
    "messaging/invalid-registration-token",
  ].includes(error.code));
}

module.exports = {matchesInstance, eligibleAttendee, isInvalidRegistration};
