const {test} = require("node:test");
const assert = require("node:assert/strict");
const {parseRegistration, registerToken, removeInvalidToken} =
    require("./pushRegistrations");

test("registration requires Firebase Auth and ignores supplied UID", () => {
  assert.throws(() => parseRegistration({data: {token: "valid-token"}}),
      (error) => error.code === "unauthenticated");
  assert.deepEqual(parseRegistration({
    auth: {uid: "actual-user"},
    data: {uid: "forged-user", token: "valid-token"},
  }), {uid: "actual-user", token: "valid-token"});
});

test("rejects malformed FCM registration tokens", () => {
  for (const token of ["", "spaces are not valid", 123, "x".repeat(4097)]) {
    assert.throws(() => parseRegistration({
      auth: {uid: "owner"}, data: {token},
    }), (error) => error.code === "invalid-argument");
  }
});

test("registration upserts token and timestamp under Auth UID", async () => {
  const saved = [];
  const removed = [];
  const existing = [];
  const doc = (uid) => ({id: uid});
  const registrations = {
    doc,
    where: (field, op, token) => {
      assert.deepEqual([field, op], ["fcmToken", "=="]);
      return {token};
    },
  };
  const db = {
    collection: (name) => {
      assert.equal(name, "pushRegistrations");
      return registrations;
    },
    runTransaction: async (callback) => callback({
      get: async () => ({docs: existing}),
      delete: (ref) => removed.push(ref),
      set: (ref, value) => saved.push({ref, value}),
    }),
  };
  const timestamp = () => "server-timestamp";
  const request = (token) => ({
    auth: {uid: "user-1"}, data: {token},
  });
  assert.deepEqual(await registerToken(request("first"), db, timestamp),
      {registered: true});
  existing.push({id: "old-user", ref: doc("old-user")});
  await registerToken(request("rotated"), db, timestamp);
  assert.deepEqual(saved, [
    {ref: doc("user-1"), value: {
      fcmToken: "first", updatedAt: "server-timestamp",
    }},
    {ref: doc("user-1"), value: {
      fcmToken: "rotated", updatedAt: "server-timestamp",
    }},
  ]);
  assert.deepEqual(removed, [doc("old-user")]);
});

test("invalid-token cleanup never deletes a newer token", async () => {
  const deleted = [];
  let storedToken = "new-token";
  const ref = {id: "user-1"};
  const db = {
    collection: (name) => {
      assert.equal(name, "pushRegistrations");
      return {doc: (uid) => {
        assert.equal(uid, "user-1");
        return ref;
      }};
    },
    runTransaction: async (callback) => callback({
      get: async () => ({exists: true, get: () => storedToken}),
      delete: (document) => deleted.push(document),
    }),
  };
  assert.equal(await removeInvalidToken(db, "user-1", "old-token"), false);
  assert.equal(deleted.length, 0);
  storedToken = "old-token";
  assert.equal(await removeInvalidToken(db, "user-1", "old-token"), true);
  assert.deepEqual(deleted, [ref]);
});
