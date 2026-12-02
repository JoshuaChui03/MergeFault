const {test} = require("node:test");
const assert = require("node:assert/strict");
const {randomUUID} = require("node:crypto");

// Deliberately skip without the local Firestore emulator: these tests
// create and delete data and must never touch a production project.
const emulatorAvailable = Boolean(process.env.FIRESTORE_EMULATOR_HOST);
let db;
let Timestamp;
let commands;
if (emulatorAvailable) {
  const {initializeApp} = require("firebase-admin/app");
  const firestore = require("firebase-admin/firestore");
  Timestamp = firestore.Timestamp;
  initializeApp({
    projectId: process.env.GCLOUD_PROJECT || "androideventcheckin-c455e",
  });
  db = firestore.getFirestore();
  commands = require("./eventCommands");
}

async function withEvent(limit, run) {
  const suffix = randomUUID();
  const eventId = `capacity-${suffix}`;
  const ownerUid = `owner-${suffix}`;
  const attendeeIds = [`a-${suffix}`, `b-${suffix}`, `c-${suffix}`];
  const eventRef = db.collection("events").doc(eventId);
  const dateTimeMillis = Date.now() + 2 * 60 * 60 * 1000;
  const editable = {
    eventName: "Capacity demo",
    location: "Test location",
    placeId: "test-place",
    description: "Test event",
    dateTimeMillis,
    geoLocOn: false,
    attendeeLimit: limit,
  };

  await eventRef.set({
    OwnerUid: ownerUid,
    Status: "published",
    EventName: editable.eventName,
    Location: editable.location,
    PlaceID: editable.placeId,
    Description: editable.description,
    DateTime: Timestamp.fromMillis(dateTimeMillis),
    GeoLocOn: false,
    AttendeeLimit: limit,
  });
  await Promise.all(attendeeIds.map((uid) =>
    db.collection("attendees").doc(uid).set({
      AttendeeName: uid,
      signedInEvents: [],
    })));

  try {
    await run({eventRef, eventId, ownerUid, attendeeIds, editable});
  } finally {
    const members = await eventRef.collection("attendees").get();
    await Promise.all(members.docs.map((member) => member.ref.delete()));
    await Promise.all(attendeeIds.map((uid) =>
      db.collection("attendees").doc(uid).delete()));
    await eventRef.delete();
  }
}

async function signUp(eventId, uid) {
  return commands.signUpForEvent.run({
    auth: {uid},
    data: {eventId},
  });
}

async function withdraw(eventId, uid) {
  return commands.withdrawFromEvent.run({
    auth: {uid},
    data: {eventId},
  });
}

test("full events block new attendees, but allow existing members", {
  skip: !emulatorAvailable,
}, async () => {
  await withEvent(1, async ({eventRef, eventId, attendeeIds}) => {
    const [first, second] = attendeeIds;
    assert.deepEqual(await signUp(eventId, first), {signedUp: true});
    assert.deepEqual(await signUp(eventId, first), {signedUp: false});
    await assert.rejects(signUp(eventId, second), (error) =>
      error.code === "resource-exhausted");
    const members = await eventRef.collection("attendees").get();
    assert.equal(members.size, 1);
  });
});

test("withdrawal frees capacity and removes the My Events reference", {
  skip: !emulatorAvailable,
}, async () => {
  await withEvent(1, async ({eventId, attendeeIds}) => {
    const [first, second] = attendeeIds;
    await signUp(eventId, first);
    assert.deepEqual(await withdraw(eventId, first), {withdrawn: true});
    const profile = await db.collection("attendees").doc(first).get();
    assert.deepEqual(profile.data().signedInEvents, []);
    assert.deepEqual(await signUp(eventId, second), {signedUp: true});
  });
});

test("two concurrent signups cannot claim the same last place", {
  skip: !emulatorAvailable,
}, async () => {
  await withEvent(1, async ({eventRef, eventId, attendeeIds}) => {
    const attempts = await Promise.allSettled([
      signUp(eventId, attendeeIds[0]),
      signUp(eventId, attendeeIds[1]),
    ]);
    const successful = attempts.filter((entry) =>
      entry.status === "fulfilled" && entry.value.signedUp === true);
    const blocked = attempts.filter((entry) =>
      entry.status === "rejected" &&
      entry.reason.code === "resource-exhausted");
    assert.equal(successful.length, 1);
    assert.equal(blocked.length, 1);
    assert.equal((await eventRef.collection("attendees").get()).size, 1);
  });
});

test("editing cannot lower the limit below existing enrollment", {
  skip: !emulatorAvailable,
}, async () => {
  await withEvent(3, async ({eventRef, eventId, ownerUid,
    attendeeIds, editable}) => {
    await signUp(eventId, attendeeIds[0]);
    await signUp(eventId, attendeeIds[1]);
    await assert.rejects(commands.updateEvent.run({
      auth: {uid: ownerUid},
      data: {...editable, eventId, attendeeLimit: 1},
    }), (error) => error.code === "failed-precondition");
    assert.equal((await eventRef.get()).data().AttendeeLimit, 3);
    await commands.updateEvent.run({
      auth: {uid: ownerUid},
      data: {...editable, eventId, attendeeLimit: 2},
    });
    assert.equal((await eventRef.get()).data().AttendeeLimit, 2);
  });
});

test("events without an attendee limit remain unlimited", {
  skip: !emulatorAvailable,
}, async () => {
  await withEvent(null, async ({eventRef, eventId, attendeeIds}) => {
    for (const uid of attendeeIds) {
      assert.deepEqual(await signUp(eventId, uid), {signedUp: true});
    }
    assert.equal((await eventRef.collection("attendees").get()).size, 3);
  });
});

test("existing memberships are counted without a migration", {
  skip: !emulatorAvailable,
}, async () => {
  await withEvent(1, async ({eventRef, eventId, attendeeIds}) => {
    // Simulates a membership created before MembershipRevision existed.
    await eventRef.collection("attendees").doc(attendeeIds[0]).set({
      AttendeeName: attendeeIds[0],
      CheckedIn: false,
    });
    await assert.rejects(signUp(eventId, attendeeIds[1]), (error) =>
      error.code === "resource-exhausted");
    assert.equal((await eventRef.collection("attendees").get()).size, 1);
  });
});
