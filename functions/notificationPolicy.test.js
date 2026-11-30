const {test} = require("node:test");
const assert = require("node:assert/strict");
const {receivesAttendeeHistory, eligibleAttendee,
  isInvalidRegistration} = require("./notificationPolicy");

test("every current attendee receives history even with push disabled", () => {
  assert.equal(receivesAttendeeHistory({notifyEnabled: false}), true);
  assert.equal(receivesAttendeeHistory({notifyEnabled: true}), true);
  assert.equal(receivesAttendeeHistory(null), false);
});

test("attendee push eligibility requires global and event permission", () => {
  const member = {notifyEnabled: true};
  assert.equal(eligibleAttendee(member, {notifChecked: true}), true);
  assert.equal(eligibleAttendee(member, {notifChecked: false}), false);
  assert.equal(eligibleAttendee({...member, notifyEnabled: false},
      {notifChecked: true}), false);
  assert.equal(eligibleAttendee(member, null), false);
  assert.equal(eligibleAttendee(null, {notifChecked: true}), false);
});

test("permanent invalid token errors cause registration deletion", () => {
  assert.equal(isInvalidRegistration({code:
    "messaging/registration-token-not-registered"}), true);
  assert.equal(isInvalidRegistration({code:
    "messaging/invalid-registration-token"}), true);
  assert.equal(isInvalidRegistration({code: "messaging/unavailable"}),
      false);
});
