/**
 * Any current event member receives an in-app announcement, independent of
 * push-alert settings. The caller queries current event memberships.
 * @param {Object} member Event attendee membership document
 * @return {boolean} Whether the member receives an inbox record
 */
function receivesAttendeeHistory(member) {
  return Boolean(member);
}

/**
 * A push requires an attendee profile and both push-alert preferences.
 * @param {Object} member Current event membership document
 * @param {Object} profile Attendee profile document
 * @return {boolean} Whether to attempt a device push
 */
function eligibleAttendee(member, profile) {
  return Boolean(receivesAttendeeHistory(member) && profile &&
      profile.notifChecked === true && member.notifyEnabled !== false);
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

module.exports = {receivesAttendeeHistory, eligibleAttendee,
  isInvalidRegistration};
