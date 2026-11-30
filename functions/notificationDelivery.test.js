const {test} = require("node:test");
const assert = require("node:assert/strict");
const {deliverNotification} = require("./notificationDelivery");

/**
 * In-memory Firestore stand-in for delivery-side unit tests.
 * @param {Map<string, string>} tokens Current token registrations
 * @return {Object} Test database with in-memory history and registrations
 */
function fakeDb(tokens) {
  const history = new Map();
  let sequence = 0;
  const db = {
    history,
    tokens,
    collection(name) {
      if (name === "pushRegistrations") {
        return {
          doc(uid) {
            return {
              uid,
              async get() {
                return {
                  exists: tokens.has(uid),
                  get() {
                    return tokens.get(uid);
                  },
                };
              },
            };
          },
        };
      }
      assert.equal(name, "notifications");
      return {
        doc(uid) {
          return {
            collection(inner) {
              assert.equal(inner, "allnotifications");
              return {
                doc(id) {
                  const key = `${uid}/${id || ++sequence}`;
                  return {
                    async set(data) {
                      history.set(key, data);
                    },
                    async create(data) {
                      if (history.has(key)) {
                        const error = new Error("already exists");
                        error.code = 6;
                        throw error;
                      }
                      history.set(key, data);
                    },
                  };
                },
              };
            },
          };
        },
      };
    },
    async runTransaction(fn) {
      return fn({
        async get(ref) {
          return ref.get();
        },
        delete(ref) {
          tokens.delete(ref.uid);
        },
      });
    },
  };
  return db;
}

test("stores notifications without an FCM token", async () => {
  const db = fakeDb(new Map());
  const messaging = {
    async sendEachForMulticast() {
      assert.fail("No FCM token, no send");
    },
  };
  const result = await deliverNotification({
    db, messaging, recipients: ["user1"], title: "Event",
    body: "Starts soon", eventId: "event1", audience: "attendee",
  });
  assert.equal(result.saved, 1);
  assert.equal(result.accepted, 0);
  assert.equal(db.history.size, 1);
  assert.equal([...db.history.values()][0].isRead, false);
  assert.equal(Object.hasOwn([...db.history.values()][0],
      "eventInstanceId"), false);
});

test("saves history for all while pushing to opted-in users", async () => {
  const db = fakeDb(new Map([
    ["globalOff", "token1"], ["eventOff", "token2"],
    ["bothOn", "token3"],
  ]));
  let pushCalls = 0;
  const messaging = {
    async sendEachForMulticast(payload) {
      pushCalls++;
      assert.deepEqual(payload.tokens, ["token3"]);
      return {successCount: 1, failureCount: 0,
        responses: [{success: true}]};
    },
  };
  const result = await deliverNotification({
    db, messaging, recipients: ["globalOff", "eventOff", "bothOn"],
    pushRecipients: ["bothOn"], title: "Event", body: "Update",
    eventId: "event1", audience: "attendee",
  });
  assert.equal(result.saved, 3);
  assert.equal(result.accepted, 1);
  assert.equal(pushCalls, 1);
  assert.equal(db.history.size, 3);
});

test("no eligible push recipients still saves the inbox", async () => {
  const db = fakeDb(new Map([["user1", "token1"]]));
  const messaging = {
    async sendEachForMulticast() {
      assert.fail("FCM must not be called for a push opt-out");
    },
  };
  const result = await deliverNotification({
    db, messaging, recipients: ["user1"], pushRecipients: [],
    title: "Event", body: "Update", eventId: "event1",
    audience: "attendee",
  });
  assert.equal(result.saved, 1);
  assert.equal(result.accepted, 0);
  assert.equal(db.history.size, 1);
});

test("delivers only supplied users and keeps replays idempotent", async () => {
  const db = fakeDb(new Map([
    ["user1", "token1"], ["user2", "token2"],
  ]));
  let count = 0;
  const messaging = {
    async sendEachForMulticast(payload) {
      count++;
      assert.deepEqual(payload.tokens, ["token1"]);
      assert.deepEqual(payload.data, {eventId: "event1",
        audience: "organizer"});
      return {successCount: 1, failureCount: 0,
        responses: [{success: true}]};
    },
  };
  const options = {
    db, messaging, recipients: ["user1"], title: "Update", body: "Hi",
    eventId: "event1", audience: "organizer", deliveryKey: "signup:abc",
  };
  assert.equal((await deliverNotification(options)).accepted, 1);
  assert.equal((await deliverNotification(options)).accepted, 0);
  assert.equal(count, 1);
  assert.equal(db.history.size, 1);
});

test("invalid token removes only the failed registration", async () => {
  const tokens = new Map([["user1", "expired"]]);
  const db = fakeDb(tokens);
  const messaging = {
    async sendEachForMulticast() {
      return {successCount: 0, failureCount: 1, responses: [{
        success: false, error: {
          code: "messaging/registration-token-not-registered",
        },
      }]};
    },
  };
  const result = await deliverNotification({
    db, messaging, recipients: ["user1"], title: "Update", body: "Hi",
    eventId: "event1", audience: "attendee",
  });
  assert.equal(result.failed, 1);
  assert.equal(tokens.has("user1"), false);
  assert.equal(db.history.size, 1);
});


test("temporary FCM outage keeps server notification history", async () => {
  const db = fakeDb(new Map([["user1", "token1"]]));
  const messaging = {
    async sendEachForMulticast() {
      throw new Error("Service unavailable");
    },
  };
  const result = await deliverNotification({
    db, messaging, recipients: ["user1"], title: "Update", body: "Hi",
    eventId: "event1", audience: "attendee",
  });
  assert.equal(result.saved, 1);
  assert.equal(result.accepted, 0);
  assert.equal(result.failed, 1);
  assert.equal(db.history.size, 1);
});
