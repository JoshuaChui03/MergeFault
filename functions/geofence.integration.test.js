const {test} = require("node:test");
const assert = require("node:assert/strict");
const {randomUUID} = require("node:crypto");

// These tests intentionally cannot run without the local Firestore emulator.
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

async function withEvent(geoLocOn, coordinates, callback) {
  const id = randomUUID();
  const eventId = `geofence-${id}`;
  const uid = `attendee-${id}`;
  const eventRef = db.collection("events").doc(eventId);
  const memberRef = eventRef.collection("attendees").doc(uid);
  await eventRef.set({
    OwnerUid: `owner-${id}`,
    Status: "published",
    EventName: "Geofence Test",
    DateTime: Timestamp.fromMillis(Date.now() + 3600000),
    GeoLocOn: geoLocOn,
    ...coordinates,
  });
  await memberRef.set({CheckedIn: false, CheckedInCount: 0});
  try {
    await callback({eventId, uid, eventRef, memberRef});
  } finally {
    await memberRef.delete();
    await eventRef.delete();
  }
}

function payload(eventId, latitude = 51.05, longitude = -114.07) {
  return {eventId, latitude, longitude, accuracyMeters: 8,
    locationTimeMillis: Date.now()};
}

function checkIn(uid, data) {
  return commands.checkInToEvent.run({auth: {uid}, data});
}

const center = {CheckInLatitude: 51.05, CheckInLongitude: -114.07};

test("nearby member is checked in and count increases", {
  skip: !emulatorAvailable,
}, async () => {
  await withEvent(true, center, async ({eventId, uid, memberRef}) => {
    assert.deepEqual(await checkIn(uid, payload(eventId)), {checkedIn: true});
    assert.deepEqual(await checkIn(uid, payload(eventId)), {checkedIn: true});
    const member = (await memberRef.get()).data();
    assert.equal(member.CheckedInCount, 2);
    assert.equal(member.CheckedIn, true);
    assert.match(member.CheckInLocation, /^Latitude: /);
  });
});

test("outside radius fails without modifying membership", {
  skip: !emulatorAvailable,
}, async () => {
  await withEvent(true, center, async ({eventId, uid, memberRef}) => {
    await assert.rejects(checkIn(uid, payload(eventId, 51.06, -114.07)),
        (err) => err.code === "failed-precondition" &&
          (err.details && err.details.reason) === "outside-radius" &&
          (err.details && err.details.distanceMeters) > 150);
    assert.equal((await memberRef.get()).data().CheckedInCount, 0);
    assert.equal((await memberRef.get()).data().CheckedIn, false);
  });
});

test("old geolocation-enabled events without center fail closed", {
  skip: !emulatorAvailable,
}, async () => {
  await withEvent(true, {}, async ({eventId, uid, memberRef}) => {
    await assert.rejects(checkIn(uid, payload(eventId)),
        (err) => (err.details && err.details.reason) ===
          "event-location-missing");
    assert.equal((await memberRef.get()).data().CheckedInCount, 0);
  });
});

test("imprecise, stale and invalid locations do not check in", {
  skip: !emulatorAvailable,
}, async () => {
  await withEvent(true, center, async ({eventId, uid, memberRef}) => {
    for (const data of [
      {...payload(eventId), accuracyMeters: 125},
      {...payload(eventId), locationTimeMillis: Date.now() - 150000},
      {...payload(eventId), longitude: 190},
      {eventId},
    ]) {
      await assert.rejects(checkIn(uid, data));
    }
    assert.equal((await memberRef.get()).data().CheckedInCount, 0);
  });
});

test("unrestricted events check in without any device coordinates", {
  skip: !emulatorAvailable,
}, async () => {
  await withEvent(false, {}, async ({eventId, uid, memberRef}) => {
    assert.deepEqual(await checkIn(uid, {eventId}), {checkedIn: true});
    assert.equal((await memberRef.get()).data().CheckedInCount, 1);
  });
});

test("an unregistered user cannot check in even inside the radius", {
  skip: !emulatorAvailable,
}, async () => {
  await withEvent(true, center, async ({eventId, memberRef}) => {
    const noMember = `other-${randomUUID()}`;
    assert.deepEqual(await checkIn(noMember, payload(eventId)),
        {checkedIn: false});
    assert.equal((await memberRef.get()).data().CheckedInCount, 0);
  });
});

test("geofenced event cannot be created without Google Place coordinates", {
  skip: !emulatorAvailable,
}, async () => {
  const ownerUid = `owner-${randomUUID()}`;
  await assert.rejects(commands.createDraftEvent.run({
    auth: {uid: ownerUid},
    data: {eventName: "Location-required", location: "Venue",
      placeId: "place-id", description: "Demo",
      dateTimeMillis: Date.now() + 3600000, geoLocOn: true,
      attendeeLimit: null},
  }), (err) => err.code === "invalid-argument");
});

// The radius is a deployment-time backend rule, not an editable event field.
test("draft omits stored radius and editing removes the old field", {
  skip: !emulatorAvailable,
}, async () => {
  const uid = `owner-${randomUUID()}`;
  const data = {
    eventName: "Geofenced Draft", location: "Test Venue", placeId: "test-place",
    description: "For integration testing",
    dateTimeMillis: Date.now() + 3600000,
    attendeeLimit: null,
    geoLocOn: true,
    checkInLatitude: center.CheckInLatitude,
    checkInLongitude: center.CheckInLongitude,
  };
  const {eventId} = await commands.createDraftEvent.run({auth: {uid}, data});
  const eventRef = db.collection("events").doc(eventId);
  try {
    let stored = (await eventRef.get()).data();
    assert.equal(stored.GeoLocOn, true);
    assert.equal(stored.CheckInLatitude, center.CheckInLatitude);
    assert.equal(Object.hasOwn(stored, "CheckInRadiusMeters"), false);

    // Simulate a document saved by the old version of the geofencing patch.
    await eventRef.update({CheckInRadiusMeters: 150});
    await commands.updateEvent.run({
      auth: {uid},
      data: {...data, eventId},
    });
    stored = (await eventRef.get()).data();
    assert.equal(Object.hasOwn(stored, "CheckInRadiusMeters"), false);
    assert.equal(stored.CheckInLatitude, center.CheckInLatitude);
  } finally {
    await eventRef.delete();
  }
});
