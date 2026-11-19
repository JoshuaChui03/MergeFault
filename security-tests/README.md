# Firebase production security rules tests

These tests run against the **production** `MergeFault/firestore.rules`, not the
permissive `*.test.rules` used by Android integration tests. They do not connect
to the real Firebase project.

From the repository root, install once:

```sh
npm --prefix security-tests install
```

Run the security suites against local Firestore and Storage emulators:

```sh
firebase emulators:exec --project demo-mergefault-rules \
  --config firebase.security-test.json --only firestore,storage \
  "npm --prefix security-tests test"
```

Do not deploy `firebase.security-test.json`. Do not deploy any rules until
both Firestore and Storage access patterns have been tested and reviewed.

The suites cover event visibility, protected writes, attendee ownership,
UID-scoped notification history (read, create, and cross-user denials), and
Storage access for posters, QR codes, and profile images. Event membership
scenarios, real Android query compatibility, and deployment validation are
still to do.

Notifications now live under `notifications/{firebaseUid}/allnotifications/{id}`.
Old token-keyed notification history is deliberately not exposed and is not
migrated by these tests. Android instrumentation tests still use
`firebase.local.json` and its emulator-only permissive rules.
