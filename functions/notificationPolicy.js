/**
 * Filters membership and profile preferences before sending.
 * @param {Object} member Event attendee membership document
 * @param {Object} profile Attendee profile document
 * @return {boolean} Whether the attendee accepts announcements
 */
function eligibleAttendee(member, profile) {
  return Boolean(member && profile && profile.notifChecked === true &&
      member.notifyEnabled !== false);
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

module.exports = {eligibleAttendee, isInvalidRegistration};
