const {test} = require("node:test");
const assert = require("node:assert/strict");
const {eligibleAttendee, matchesInstance, isInvalidRegistration} =
  require("./notificationPolicy");

test("attendee eligibility requires global and event permission", () => {
  const member = {notifyEnabled: true, EventInstanceId: "A"};
  assert.equal(eligibleAttendee(member, {notifChecked: true}, "A"), true);
  assert.equal(eligibleAttendee(member, {notifChecked: false}, "A"), false);
  assert.equal(eligibleAttendee({...member, notifyEnabled: false},
      {notifChecked: true}, "A"), false);
  assert.equal(eligibleAttendee(member, null, "A"), false);
});

test("memberships from a reused event instance cannot receive sends", () => {
  assert.equal(matchesInstance("new", "old"), false);
  assert.equal(eligibleAttendee({notifyEnabled: true,
    EventInstanceId: "old"}, {notifChecked: true}, "new"), false);
  assert.equal(matchesInstance(null, null), true); // legacy data
});

test("permanent invalid token errors cause registration deletion", () => {
  assert.equal(isInvalidRegistration({code:
    "messaging/registration-token-not-registered"}), true);
  assert.equal(isInvalidRegistration({code:
    "messaging/invalid-registration-token"}), true);
  assert.equal(isInvalidRegistration({code: "messaging/unavailable"}),
      false);
});
