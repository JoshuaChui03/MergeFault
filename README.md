# Lotus Events

An android application that allows for seamless event signup, check-in and creation. The system relies on QR codes to help check-in to events, to look for certain events through promotional QR codes and even create Administrator functionality. This project is part of the University of Alberta CMPUT 301 course built by students of Team 48 for the Winter 2024 term.

## Running the portfolio demo locally

MergeFault is showcased with the **Firebase Emulator Suite**, not as a hosted
Android release. The debug Android app connects to Auth, Firestore, Storage,
and Cloud Functions running on your machine (`10.0.2.2` from the Android
emulator). Start all four services from the repository root:

```sh
firebase emulators:start --project androideventcheckin-c455e \
  --config firebase.local.json --only auth,firestore,storage,functions
```

The local rules (`firestore.demo.rules` and `storage.demo.rules`) preserve
normal user ownership restrictions. **Debug admin operations require a Firebase
Authentication custom claim** (`demoAdmin: true`) instead of trusting the screen
that makes the request. The admin button prompts for a simple **local demo
password**; a Cloud Function verifies that password against `functions/.env.local`
and grants the claim to the *existing anonymous UID*. Leaving the admin home
screen revokes the claim. Neither login nor logout replaces the attendee UID.

Create the local-only password file once, before starting emulators:

```sh
cp functions/.env.local.example functions/.env.local
```

The example password is `demo1234`; you can change it inside `.env.local`.
The file is ignored by Git. Restart the Functions emulator after changing it.
`AdminTest` uses `demo1234` too; if you change the demo password, update its
fixture or supply a matching test value before running that suite.
Enter that password after tapping **Admin** in the debug app. No email sign-in
or separate Firebase account is required.

**Emulator-only safety:** the login callable checks that both the Firebase Auth
and Firestore emulators are running. It refuses to grant claims in production,
even if the function is accidentally deployed. The Cloud Functions deletion
admin overrides now require the same role, as do broad profile/event queries
and cross-owner image removal. This password is intentionally convenient, not
production-grade authorization: it has no rate limit, and local emulator data
is disposable. Never deploy `*.demo.rules` or `*.test.rules` to Firebase.

The old fully permissive `*.test.rules` are retained **only for instrumented
Android tests** that seed and delete arbitrary fixtures. Run those tests with
`firebase.instrumentation.json` instead of `firebase.local.json`:

```sh
firebase emulators:start --project androideventcheckin-c455e \
  --config firebase.instrumentation.json --only auth,firestore,storage,functions
```

Strict reference rules (`MergeFault/firestore.rules` and
`MergeFault/storage.rules`) remain in the repository for automated security
checks and to document what a hosted version would need. They are **not wired
into the default Firebase deploy configuration**. The production Firebase
project was previously deployed with restrictive rules; these local demo
changes do not modify those already deployed rules.

To run the two local rules test suites (with existing emulators stopped):

```sh
firebase emulators:exec --project demo-mergefault-rules \
  --config firebase.security-test.json --only firestore,storage \
  "npm --prefix security-tests test"

firebase emulators:exec --project demo-mergefault-rules \
  --config firebase.security-test.json --only firestore,storage \
  "npm --prefix security-tests run test:demo"
```

Both tests run entirely locally. They verify that ordinary signed-in users
cannot access administrator lists and deletions without the `demoAdmin` claim.
For demos, use disposable emulator data and do not distribute the debug APK.

### Documentation
- <a name ="Documentation" href = "https://github.com/CMPUT301W24T48/mergeFault/wiki">Check out our Wiki for all our documentation.</a>
## Tech Stack

<div>
  <img src="https://github.com/devicons/devicon/blob/master/icons/java/java-original-wordmark.svg" title="Java" alt="Java" width="70" height="70"/>&nbsp;
  <img src="https://github.com/devicons/devicon/blob/master/icons/androidstudio/androidstudio-plain-wordmark.svg" title="AndroidStudio" alt="AndroidStudio" width="70" height="70"/>&nbsp;
  <img src="https://github.com/devicons/devicon/blob/master/icons/firebase/firebase-plain-wordmark.svg" title="FireBase"  alt="FireBase" width="70" height="70"/>&nbsp;

</div>

## Built By
<a name="Built-By"></a>
<table>
  <tr>
     <th>CCID</th>
     <th> GITHUB</th>
  </tr>
  <tr>
    <td>sdutt1</td>
    <td>Shivansh</td>
  </tr>
  <tr>
    <td>cchui</td>
    <td>Joshua</td>
  </tr>
  <tr>
    <td>hhzhu1</td>
    <td>Howe</td>
  </tr>
  <tr>
    <td>idadams</td>
    <td>Ingrid</td>
  </tr>
  <tr>
    <td>junhee</td>
    <td>Junhee</td>
  </tr>
  <tr>
    <td>oanand</td>
    <td>Ojas</td>
  </tr>
  
</table>

<!-- ACKNOWLEDGMENTS -->
## Acknowledgments
See `references.md` for all our references
