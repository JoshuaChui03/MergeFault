# Firebase security rules tests

The default tests validate the **strict reference** `MergeFault/firestore.rules`
and `MergeFault/storage.rules`. The demo tests validate the emulator-only
`*.demo.rules`, including its deliberately broad debug administrator exceptions.
None of these tests connect to production Firebase.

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

To validate demo-only admin permissions, stop any existing emulators and run:

```sh
firebase emulators:exec --project demo-mergefault-rules \
  --config firebase.security-test.json --only firestore,storage \
  "npm --prefix security-tests run test:demo"
```

**Never deploy `*.demo.rules` or `*.test.rules`.** All authenticated emulator
clients can exercise the debug admin exceptions; they are not a production role.

The suites cover event visibility, protected writes, attendee ownership,
UID-scoped notification history (read, create, and cross-user denials), and
Storage access for posters, QR codes, and profile images. The demo suite
additionally checks event/profile list permissions and scoped image resets used
by the local admin screens.

Notifications now live under `notifications/{firebaseUid}/allnotifications/{id}`.
Old token-keyed notification history is deliberately not exposed and is not
migrated by these tests. Android instrumentation tests that write arbitrary
fixtures use `firebase.instrumentation.json` and its permissive rules. The
interactive portfolio demo instead uses `firebase.local.json` with the
`*.demo.rules`.
