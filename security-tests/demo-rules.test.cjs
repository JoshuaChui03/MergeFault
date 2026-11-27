const {before, beforeEach, after, test} = require('node:test');
const {readFileSync} = require('node:fs');
const {resolve} = require('node:path');
const {
  initializeTestEnvironment,
  assertSucceeds,
  assertFails,
} = require('@firebase/rules-unit-testing');
const {
  doc, collection, getDoc, getDocs, setDoc, updateDoc, query, where,
} = require('firebase/firestore');
const {ref, uploadBytes, getMetadata, deleteObject} = require('firebase/storage');

// Admin exceptions now require a custom claim issued by the local password
// callable. The rules tests inject mock custom claims to check authorization.
const ownerUid = 'owner';
const otherUid = 'visitor';
const adminUid = 'admin-user';
let env;

before(async () => {
  env = await initializeTestEnvironment({
    projectId: 'demo-mergefault-rules',
    firestore: {
      host: '127.0.0.1',
      port: 8080,
      rules: readFileSync(resolve(__dirname,
          '../MergeFault/firestore.demo.rules'), 'utf8'),
    },
    storage: {
      host: '127.0.0.1',
      port: 9199,
      rules: readFileSync(resolve(__dirname,
          '../MergeFault/storage.demo.rules'), 'utf8'),
    },
  });
});

beforeEach(async () => {
  await env.clearFirestore();
  await env.clearStorage();
  await env.withSecurityRulesDisabled(async (context) => {
    const db = context.firestore();
    await setDoc(doc(db, 'events', 'draft-event'), {
      OwnerUid: ownerUid,
      Status: 'draft',
      EventPoster: 'https://example.test/draft.jpg',
      EventName: 'Original event',
    });
    await setDoc(doc(db, 'events', 'published-event'), {
      OwnerUid: ownerUid,
      Status: 'published',
      EventPoster: 'https://example.test/published.jpg',
    });
    await setDoc(doc(db, 'attendees', ownerUid), {
      AttendeeName: 'Owner',
      AttendeeProfile: 'https://example.test/profile.jpg',
    });
    await setDoc(doc(db, 'attendees', otherUid), {
      AttendeeName: 'Visitor',
    });
    await setDoc(doc(db, 'events', 'draft-event', 'attendees', ownerUid), {
      AttendeeName: 'Owner',
    });
    const storage = context.storage();
    for (const path of [
      'eventPosters/draft-event.jpg',
      `attendeeProfileImages/${ownerUid}.jpg`,
      'QRCodes/CheckIn/draft-event.png',
    ]) {
      await uploadBytes(ref(storage, path), new Uint8Array([1, 2, 3]));
    }
  });
});

after(async () => {
  if (env) await env.cleanup();
});

function demoClaims() {
  return {demoAdmin: true, demoAdminExpiresAt: Date.now() + 600000};
}

function dbFor(uid, isAdmin = false) {
  return env.authenticatedContext(uid,
      isAdmin ? demoClaims() : {}).firestore();
}

function storageFor(uid, isAdmin = false) {
  return env.authenticatedContext(uid,
      isAdmin ? demoClaims() : {}).storage();
}

test('only a demoAdmin claim permits global event and profile lists',
    async () => {
      await assertFails(getDocs(collection(dbFor(otherUid), 'events')));
      await assertFails(getDocs(collection(dbFor(otherUid), 'attendees')));
      await assertSucceeds(getDocs(collection(dbFor(adminUid, true), 'events')));
      await assertSucceeds(getDocs(collection(dbFor(adminUid, true), 'attendees')));
      await assertSucceeds(getDocs(query(collection(dbFor(otherUid), 'events'),
          where('Status', '==', 'published'))));
    });

test('unauthenticated clients cannot use the demo admin lists',
    async () => {
      const db = env.unauthenticatedContext().firestore();
      await assertFails(getDocs(collection(db, 'events')));
      await assertFails(getDocs(collection(db, 'attendees')));
    });

test('direct draft reads still require the event owner', async () => {
  await assertFails(getDoc(doc(dbFor(otherUid), 'events', 'draft-event')));
  await assertSucceeds(getDoc(doc(dbFor(ownerUid), 'events', 'draft-event')));
  await assertSucceeds(getDoc(doc(dbFor(otherUid),
      'events', 'published-event')));
  await assertSucceeds(getDoc(doc(dbFor(adminUid, true),
      'events', 'draft-event')));
});

test('debug admin can clear event poster but not change event details',
    async () => {
      const db = dbFor(adminUid, true);
      const event = doc(db, 'events', 'draft-event');
      await assertFails(updateDoc(doc(dbFor(otherUid), 'events',
          'draft-event'), {EventPoster: null}));
      await assertFails(updateDoc(event, {Status: 'published'}));
      await assertFails(setDoc(doc(db, 'events', 'fake-event'), {
        OwnerUid: otherUid,
        Status: 'published',
      }));
      await assertSucceeds(updateDoc(event, {EventPoster: null}));
    });

test('debug admin can clear image link but not change another profile',
    async () => {
      const profile = doc(dbFor(adminUid, true), 'attendees', ownerUid);
      await assertFails(updateDoc(doc(dbFor(otherUid), 'attendees',
          ownerUid), {AttendeeProfile: null}));
      await assertFails(updateDoc(profile, {AttendeeName: 'Imposter'}));
      await assertSucceeds(updateDoc(profile, {AttendeeProfile: null}));
      await assertFails(updateDoc(profile, {DeletionPending: true}));
    });

test('ordinary UID-based profile creation still works', async () => {
  await assertSucceeds(setDoc(doc(dbFor('new-user'), 'attendees', 'new-user'), {
    AttendeeName: 'New',
  }));
  await assertFails(setDoc(doc(dbFor(otherUid), 'attendees', 'forged-id'), {
    AttendeeName: 'Not mine',
  }));
});

test('debug rules still protect event memberships and notification history',
    async () => {
      await assertFails(getDocs(collection(dbFor(otherUid),
          'events', 'draft-event', 'attendees')));
      await assertFails(updateDoc(doc(dbFor(otherUid),
          'events', 'draft-event', 'attendees', ownerUid), {
        CheckedIn: true,
      }));
      await assertFails(getDocs(collection(dbFor(otherUid),
          'notifications', ownerUid, 'allnotifications')));
    });

test('debug admin can read and delete other users poster and profile image',
    async () => {
      const storage = storageFor(adminUid, true);
      for (const path of ['eventPosters/draft-event.jpg',
        `attendeeProfileImages/${ownerUid}.jpg`]) {
        await assertFails(deleteObject(ref(storageFor(otherUid), path)));
        await assertSucceeds(getMetadata(ref(storage, path)));
        await assertSucceeds(deleteObject(ref(storage, path)));
      }
    });

test('image upload and overwrite still require actual ownership',
    async () => {
      const otherStorage = storageFor(otherUid);
      await assertFails(uploadBytes(ref(otherStorage,
          'eventPosters/draft-event.jpg'), new Uint8Array([4])));
      await assertFails(uploadBytes(ref(otherStorage,
          `attendeeProfileImages/${ownerUid}.jpg`), new Uint8Array([4])));
      await assertSucceeds(uploadBytes(ref(storageFor(ownerUid),
          'eventPosters/draft-event.jpg'), new Uint8Array([5])));
    });

test('QR files stay owner-only, even in the debug demo', async () => {
  const path = 'QRCodes/CheckIn/draft-event.png';
  await assertFails(getMetadata(ref(storageFor(otherUid), path)));
  await assertFails(deleteObject(ref(storageFor(otherUid), path)));
  await assertSucceeds(getMetadata(ref(storageFor(ownerUid), path)));
});

test("admin claim cannot rewrite other users' memberships or QR codes",
    async () => {
      const adminDb = dbFor(adminUid, true);
      await assertFails(updateDoc(doc(adminDb, 'events', 'draft-event',
          'attendees', ownerUid), {CheckedIn: true}));
      await assertFails(deleteObject(ref(storageFor(adminUid, true),
          'QRCodes/CheckIn/draft-event.png')));
    });

test('unknown Storage paths stay forbidden', async () => {
  await assertFails(uploadBytes(ref(storageFor(otherUid),
      'other/unknown.jpg'), new Uint8Array([6])));
});


test('expired admin sessions lose Firestore and Storage access', async () => {
  const expired = {demoAdmin: true, demoAdminExpiresAt: Date.now() - 10000};
  const firestore = env.authenticatedContext(adminUid, expired).firestore();
  const storage = env.authenticatedContext(adminUid, expired).storage();
  await assertFails(getDocs(collection(firestore, 'attendees')));
  await assertFails(getDoc(doc(firestore, 'events', 'draft-event')));
  await assertFails(getMetadata(ref(storage, 'eventPosters/draft-event.jpg')));
});

test('boolean-only legacy claims do not grant admin permissions', async () => {
  const legacy = {demoAdmin: true};
  const firestore = env.authenticatedContext(adminUid, legacy).firestore();
  const storage = env.authenticatedContext(adminUid, legacy).storage();
  await assertFails(getDocs(collection(firestore, 'attendees')));
  await assertFails(getMetadata(ref(storage, 'eventPosters/draft-event.jpg')));
});


test('demo admin cannot read or overwrite private push registrations',
    async () => {
      const own = doc(dbFor(ownerUid), 'pushRegistrations', ownerUid);
      const admin = doc(dbFor(adminUid, true), 'pushRegistrations', ownerUid);
      await assertFails(getDoc(own));
      await assertFails(setDoc(own, {fcmToken: 'forged-token'}));
      await assertFails(getDoc(admin));
      await assertFails(setDoc(admin, {fcmToken: 'forged-token'}));
      await assertFails(getDocs(collection(dbFor(adminUid, true),
          'pushRegistrations')));
    });


test('demo admin cannot forge notifications or edit read content', async () => {
  const path = ['notifications', otherUid, 'allnotifications', 'server-item'];
  await env.withSecurityRulesDisabled(async (context) => {
    await setDoc(doc(context.firestore(), ...path), {
      title: 'News', message: 'Original', isRead: false,
    });
  });
  await assertFails(setDoc(doc(dbFor(adminUid, true),
      'notifications', otherUid, 'allnotifications', 'new'), {
    title: 'Fake', message: 'Forged', isRead: false,
  }));
  await assertFails(updateDoc(doc(dbFor(otherUid), ...path),
      {message: 'Changed'}));
  await assertSucceeds(updateDoc(doc(dbFor(otherUid), ...path),
      {isRead: true}));
});
