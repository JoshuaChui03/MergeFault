const {before, beforeEach, after, test} = require('node:test');
const {readFileSync} = require('node:fs');
const {resolve} = require('node:path');
const {
  initializeTestEnvironment,
  assertSucceeds,
  assertFails,
} = require('@firebase/rules-unit-testing');
const {doc, setDoc} = require('firebase/firestore');
const {ref, uploadBytes, getMetadata, deleteObject} = require('firebase/storage');

const projectId = 'demo-mergefault-rules';
const ownerUid = 'event-owner';
const otherUid = 'another-user';
const posterPath = 'eventPosters/public-event.jpg';
const privatePosterPath = 'eventPosters/draft-event.jpg';
const checkInPath = 'QRCodes/CheckIn/public-event.png';
const promotionPath = 'QRCodes/Promotion/public-event.png';
const profilePath = `attendeeProfileImages/${ownerUid}.jpg`;
let env;

before(async () => {
  env = await initializeTestEnvironment({
    projectId,
    firestore: {
      host: '127.0.0.1',
      port: 8080,
      rules: readFileSync(
          resolve(__dirname, '../MergeFault/firestore.rules'), 'utf8'),
    },
    storage: {
      host: '127.0.0.1',
      port: 9199,
      rules: readFileSync(
          resolve(__dirname, '../MergeFault/storage.rules'), 'utf8'),
    },
  });
});

beforeEach(async () => {
  await env.clearFirestore();
  await env.clearStorage();
  await env.withSecurityRulesDisabled(async (context) => {
    const db = context.firestore();
    await setDoc(doc(db, 'events', 'public-event'), {
      OwnerUid: ownerUid,
      Status: 'published',
    });
    await setDoc(doc(db, 'events', 'draft-event'), {
      OwnerUid: ownerUid,
      Status: 'unpublished',
    });
    await setDoc(doc(db, 'attendees', ownerUid), {
      AttendeeName: 'Owner',
    });
    const storage = context.storage();
    for (const path of [posterPath, privatePosterPath, checkInPath,
      promotionPath, profilePath]) {
      await uploadBytes(ref(storage, path), new Uint8Array([1, 2, 3]));
    }
  });
});

after(async () => {
  if (env) await env.cleanup();
});

function signedIn(uid) {
  return env.authenticatedContext(uid).storage();
}

function anonymous() {
  return env.unauthenticatedContext().storage();
}

test('signed-in users can read published event posters', async () => {
  await assertSucceeds(getMetadata(ref(signedIn(otherUid), posterPath)));
});

test('anonymous users cannot read published event posters', async () => {
  await assertFails(getMetadata(ref(anonymous(), posterPath)));
});

test('only an event owner can read an unpublished poster', async () => {
  await assertSucceeds(getMetadata(ref(signedIn(ownerUid), privatePosterPath)));
  await assertFails(getMetadata(ref(signedIn(otherUid), privatePosterPath)));
});

test('only an event owner can upload or delete a poster', async () => {
  await assertSucceeds(uploadBytes(ref(signedIn(ownerUid), posterPath),
      new Uint8Array([4, 5])));
  await assertFails(uploadBytes(ref(signedIn(otherUid), posterPath),
      new Uint8Array([4, 5])));
  await assertFails(deleteObject(ref(signedIn(otherUid), posterPath)));
});

test('check-in QR codes are private to the event owner', async () => {
  await assertSucceeds(getMetadata(ref(signedIn(ownerUid), checkInPath)));
  await assertFails(getMetadata(ref(signedIn(otherUid), checkInPath)));
  await assertFails(getMetadata(ref(anonymous(), checkInPath)));
});

test('promotion QR codes can only be modified by the event owner', async () => {
  await assertSucceeds(uploadBytes(ref(signedIn(ownerUid), promotionPath),
      new Uint8Array([7, 8])));
  await assertFails(deleteObject(ref(signedIn(otherUid), promotionPath)));
});

test('profile images are private to their attendee owners', async () => {
  await assertSucceeds(getMetadata(ref(signedIn(ownerUid), profilePath)));
  await assertFails(getMetadata(ref(signedIn(otherUid), profilePath)));
  await assertFails(getMetadata(ref(anonymous(), profilePath)));
});

test('only the profile owner can replace a profile image', async () => {
  await assertSucceeds(uploadBytes(ref(signedIn(ownerUid), profilePath),
      new Uint8Array([8, 9])));
  await assertFails(uploadBytes(ref(signedIn(otherUid), profilePath),
      new Uint8Array([8, 9])));
});

test('profile image upload requires a corresponding UID profile', async () => {
  const missingUid = 'missing-user';
  const missing = ref(signedIn(missingUid),
      `attendeeProfileImages/${missingUid}.jpg`);
  await assertFails(uploadBytes(missing, new Uint8Array([9])));
});

test('unrecognized Storage paths are denied by default', async () => {
  await assertFails(uploadBytes(ref(signedIn(ownerUid), 'misc/untrusted.jpg'),
      new Uint8Array([1])));
  await assertFails(getMetadata(ref(signedIn(ownerUid), 'misc/untrusted.jpg')));
});
