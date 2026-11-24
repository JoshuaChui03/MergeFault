const {before, beforeEach, after, test} = require('node:test');
const assert = require('node:assert/strict');
const {readFileSync} = require('node:fs');
const {resolve} = require('node:path');
const {
  initializeTestEnvironment,
  assertSucceeds,
  assertFails,
} = require('@firebase/rules-unit-testing');
const {
  doc,
  collection,
  getDoc,
  getDocs,
  query,
  where,
  setDoc,
  updateDoc,
  deleteDoc,
} = require('firebase/firestore');

let env;
const ownerUid = 'event-owner';
const otherUid = 'another-user';

before(async () => {
  env = await initializeTestEnvironment({
    projectId: 'demo-mergefault-rules',
    firestore: {
      host: '127.0.0.1',
      port: 8080,
      rules: readFileSync(
          resolve(__dirname, '../MergeFault/firestore.rules'), 'utf8'),
    },
  });
});

beforeEach(async () => {
  await env.clearFirestore();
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
    await setDoc(doc(db, 'attendees', otherUid), {
      AttendeeName: 'Other',
    });
    await setDoc(doc(db, 'events', 'public-event', 'attendees',
        ownerUid), {AttendeeName: 'Owner', CheckedInCount: 0});
    await setDoc(doc(db, 'events', 'public-event', 'attendees',
        otherUid), {AttendeeName: 'Other', CheckedInCount: 1});
  });
});

after(async () => {
  if (env) await env.cleanup();
});

function signedIn(uid) {
  return env.authenticatedContext(uid).firestore();
}

test('signed-in users can read published events', async () => {
  await assertSucceeds(getDoc(doc(signedIn(otherUid), 'events', 'public-event')));
});

test('unauthenticated users cannot read published events', async () => {
  await assertFails(getDoc(doc(env.unauthenticatedContext().firestore(),
      'events', 'public-event')));
});

test('only the owner can read an unpublished event', async () => {
  await assertSucceeds(getDoc(doc(signedIn(ownerUid), 'events', 'draft-event')));
  await assertFails(getDoc(doc(signedIn(otherUid), 'events', 'draft-event')));
});

test('published-event queries must constrain status', async () => {
  const db = signedIn(otherUid);
  await assertSucceeds(getDocs(query(collection(db, 'events'),
      where('Status', '==', 'published'))));
  await assertFails(getDocs(collection(db, 'events')));
});

test('owner can query their events, but other owners cannot list them', async () => {
  await assertSucceeds(getDocs(query(collection(signedIn(ownerUid), 'events'),
      where('OwnerUid', '==', ownerUid))));
  await assertFails(getDocs(query(collection(signedIn(otherUid), 'events'),
      where('OwnerUid', '==', ownerUid))));
});

test('published event queries require authentication', async () => {
  const anonymousDb = env.unauthenticatedContext().firestore();
  await assertFails(getDocs(query(collection(anonymousDb, 'events'),
      where('Status', '==', 'published'))));
});

test('event organizers can list the attendees of their event', async () => {
  await assertSucceeds(getDocs(collection(signedIn(ownerUid),
      'events', 'public-event', 'attendees')));
});

test('attendees can read their own membership but not other profiles',
    async () => {
      const db = signedIn(otherUid);
      await assertSucceeds(getDoc(doc(db, 'events', 'public-event',
          'attendees', otherUid)));
      await assertFails(getDoc(doc(db, 'events', 'public-event',
          'attendees', ownerUid)));
    });

test('participants cannot list the entire event attendee roster',
    async () => {
      await assertFails(getDocs(collection(signedIn(otherUid),
          'events', 'public-event', 'attendees')));
    });

test('clients cannot create or update events', async () => {
  const db = signedIn(ownerUid);
  await assertFails(setDoc(doc(db, 'events', 'new-event'), {
    OwnerUid: ownerUid,
    Status: 'published',
  }));
  await assertFails(updateDoc(doc(db, 'events', 'public-event'), {
    Status: 'unpublished',
  }));
});

test('profile reads are owner-only', async () => {
  await assertSucceeds(getDoc(doc(signedIn(ownerUid),
      'attendees', ownerUid)));
  await assertFails(getDoc(doc(signedIn(otherUid),
      'attendees', ownerUid)));
});

test('profile document ID must match Firebase Auth UID', async () => {
  await assertSucceeds(setDoc(doc(signedIn('new-user'),
      'attendees', 'new-user'), {AttendeeName: 'New profile'}));
  await assertSucceeds(setDoc(doc(signedIn(ownerUid),
      'attendees', ownerUid), {AttendeeName: 'Owner updated'}));
  await assertFails(setDoc(doc(signedIn(otherUid),
      'attendees', ownerUid), {AttendeeName: 'Imposter'}));
  await assertFails(setDoc(doc(signedIn(ownerUid),
      'attendees', 'not-my-uid'), {AttendeeName: 'Imposter'}));
});

test('profile cannot store a redundant OwnerUid field', async () => {
  await assertFails(updateDoc(doc(signedIn(ownerUid),
      'attendees', ownerUid), {OwnerUid: ownerUid}));
});

test('ordinary users cannot list all attendee profiles', async () => {
  await assertFails(getDocs(collection(signedIn(ownerUid), 'attendees')));
});

test('client notification and QR-pool access is denied', async () => {
  const db = signedIn(ownerUid);
  await assertFails(getDoc(doc(db, 'notifications', 'token123')));
  await assertFails(getDoc(doc(db, 'reusableQrCodes', 'qr123')));
});

// Notification histories are keyed by Firebase Auth UID, not FCM tokens.
test('owner can append and read their own notification history', async () => {
  const db = signedIn(ownerUid);
  const notification = doc(db, 'notifications', ownerUid,
      'allnotifications', 'new-message');
  await assertSucceeds(setDoc(notification, {
    OwnerUid: ownerUid, title: 'Welcome', message: 'You have a new event',
  }));
  await assertSucceeds(getDoc(notification));
  await assertSucceeds(getDocs(collection(db, 'notifications', ownerUid,
      'allnotifications')));
});

test('other users and anonymous users cannot read notification history',
    async () => {
      const ownDoc = doc(signedIn(ownerUid), 'notifications', ownerUid,
          'allnotifications', 'private-message');
      await assertSucceeds(setDoc(ownDoc, {
        OwnerUid: ownerUid, title: 'Private', message: 'Only for owner',
      }));
      await assertFails(getDoc(doc(signedIn(otherUid), 'notifications',
          ownerUid, 'allnotifications', 'private-message')));
      await assertFails(getDocs(collection(signedIn(otherUid),
          'notifications', ownerUid, 'allnotifications')));
      await assertFails(getDoc(doc(env.unauthenticatedContext().firestore(),
          'notifications', ownerUid, 'allnotifications', 'private-message')));
    });

test('other users cannot forge notification writes into owner history',
    async () => {
      await assertFails(setDoc(doc(signedIn(otherUid), 'notifications',
          ownerUid, 'allnotifications', 'spoof'), {
        OwnerUid: ownerUid, title: 'Spoofed', message: 'No access',
      }));
    });

test('notification history rejects invalid documents, edits and deletes',
    async () => {
      const db = signedIn(ownerUid);
      const item = doc(db, 'notifications', ownerUid,
          'allnotifications', 'valid-message');
      await assertFails(setDoc(doc(db, 'notifications', ownerUid,
          'allnotifications', 'forged-owner'), {
        OwnerUid: otherUid, title: 'Wrong owner', message: 'Denied',
      }));
      await assertFails(setDoc(doc(db, 'notifications', ownerUid,
          'allnotifications', 'unexpected-field'), {
        OwnerUid: ownerUid, title: 'Extras', message: 'Denied', isAdmin: true,
      }));
      await assertFails(setDoc(doc(db, 'notifications', ownerUid,
          'allnotifications', 'oversized-message'), {
        OwnerUid: ownerUid, title: 'Too large', message: 'a'.repeat(4001),
      }));
      await assertSucceeds(setDoc(item, {
        OwnerUid: ownerUid, title: 'Valid', message: 'Saved',
      }));
      await assertFails(updateDoc(item, {message: 'Changed'}));
      await assertFails(deleteDoc(item));
    });


test('push registrations cannot be accessed through client Firestore',
    async () => {
      const own = doc(signedIn(ownerUid), 'pushRegistrations', ownerUid);
      const other = doc(signedIn(otherUid), 'pushRegistrations', ownerUid);
      await assertFails(getDoc(own));
      await assertFails(setDoc(own, {fcmToken: 'forged-token'}));
      await assertFails(getDoc(other));
      await assertFails(getDocs(collection(signedIn(ownerUid),
          'pushRegistrations')));
    });
