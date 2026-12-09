# MergeFault

MergeFault is an Android event-management application built with Java and Firebase. Organizers can create events, generate and share QR codes, and monitor attendance, while attendees can browse events, register, and check in using their phones.

Originally developed as **Lotus Events** for a University of Alberta CMPUT 301 team project, it was later refined for portfolio demonstrations with improved validation, geofenced check-in, and automated tests.

## Portfolio Demo

The portfolio uses edited recordings of Android emulators connected to a shared local Firebase backend. Visitors can watch short feature demos or full walkthroughs. The app is **not publicly hosted**.

## Features

- Event creation, editing, publishing, and deletion
- Venue search with Google Places, event posters, and attendee limits
- Separate promotional QR codes for registration and QR codes for check-in
- QR scanning through the camera or photo gallery
- Event browsing, attendee registration, and withdrawal
- Capacity limits and duplicate-registration prevention
- Optional on-site check-in within **150 metres** of the event venue
- Organizer attendance lists, check-in counts, and Google Maps visualization
- Event announcements, registration/check-in notifications, and attendee notification preferences
- QR code sharing and reuse for eligible deleted events
- Local administrator tools for managing events, profiles, and images

## How MergeFault Works

MergeFault connects organizers and attendees through a shared Firebase backend.

```text
Organizer creates and publishes an event
                  |
                  v
Attendees discover events or scan QR codes
                  |
                  v
Attendees register and manage their participation
                  |
                  v
Organizers send announcements and monitor registrations
                  |
                  v
Attendees check in using QR codes
                  |
                  v
Firebase validates registration and optional location restrictions before recording attendance
```

For restricted events, Firebase checks the reported device location before updating attendance. The organizer can view the 150 m boundary and recorded check-in locations on a map. This is **not continuous tracking**.

## Technology

| Area | Technology |
| --- | --- |
| Android app | Java, Android SDK, AndroidX |
| Backend | Firebase Cloud Functions (Node.js) |
| Data and files | Cloud Firestore, Firebase Storage |
| Identity and notifications | Firebase Authentication, Cloud Messaging |
| Maps and location | Google Places, Google Maps, Android Location Services |
| QR codes | ZXing |
| Testing | JUnit, Espresso, Firebase Emulator Suite |

## Local Development

Use Android Studio with an Android 14 (API 34) emulator, Node.js 22, and the Firebase CLI. Configure `google-services.json`, Google Maps/Places API keys, and local demo settings.

From the repository root:

```bash
npm --prefix functions install
cp functions/.env.local.example functions/.env.local
```

Start the local backend:

```bash
firebase emulators:start --project androideventcheckin-c455e \
  --config firebase.local.json --only auth,firestore,storage,functions
```

Open `MergeFault/` in Android Studio and run the **debug** build. The admin password gate is for local demos only.

## Testing

Tests cover Android workflows, Firebase security rules, and backend geofencing.

```bash
cd MergeFault
./gradlew connectedDebugAndroidTest
```

Start Firebase with `firebase.instrumentation.json` instead of `firebase.local.json` before running Android tests. See [`security-tests/README.md`](security-tests/README.md) for other tests.

## Team

Originally developed for **CMPUT 301, Winter 2024 — Team 48** by:

- Shivansh
- Joshua
- Howe
- Ingrid
- Junhee
- Ojas

See the [original project wiki](https://github.com/CMPUT301W24T48/mergeFault/wiki) and [`references.md`](references.md) for documentation and acknowledgments.

## License

This project is licensed under the **Apache License 2.0**. See [`LICENSE`](LICENSE) for details.
