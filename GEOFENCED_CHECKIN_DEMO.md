# On-site QR check-in (emulator-only portfolio demo)

## What changed

An organizer can enable **Require On-Site Check-In (150 m)** on an event. The app looks up the selected Google Place's coordinates before saving a geofenced event, then stores those coordinates in the event document. Android sends a recent, accurate GPS fix when a registered attendee presses **Check In**. A Firebase callable function verifies the attendee's position against the event center before incrementing `CheckedInCount`.

- **Inside the circle (distance ≤ 150 m):** accepted for registered attendees.
- **Outside:** rejected with a message showing distance and radius; no membership update.
- **Inaccurate or old GPS (accuracy > 100 m or age > 2 minutes):** rejected.
- **Location not available or event missing its center:** rejected for restricted events.
- **Requirement off:** no location permission is required for check-in, and no check-in location is stored.

The organizer's selected venue location is resolved from Places on the device. The backend checks the geofence and fixes the radius at 150 m. **The event document stores its center, but not `CheckInRadiusMeters`**: the radius is a backend constant, and the organizer map uses a matching 150 m display constant. Older documents' radius field is removed as they are edited or published; untouched legacy documents are not bulk-migrated. This is suitable for a demo but **not tamper-proof**: a modified Android client or a spoofed GPS fix can submit false coordinates. Continuous location monitoring is not used.

## Existing events and QR reuse

**Older events with `GeoLocOn=true` do not have `CheckInLatitude` and `CheckInLongitude`.** Their check-in must fail until the organizer opens Edit Event and saves again; that triggers a Places lookup and stores the center. Don't switch geofencing off merely to bypass the migration. New QR-reuse events copy the center from their geofenced draft, but do not store a radius.

A geofenced event cannot be created or edited if Places fails to return valid coordinates. Check your configured Google Places key and access to Place Details (New) if a lookup fails.

## Manual two-emulator demonstration

1. Run the local Auth, Firestore, Storage and Functions emulators and start the Organizer and Attendee Pixel 7 AVDs. Keep the emulator backend configuration enabled.
2. On Organizer create a **future-dated** event with **Require On-Site Check-In** enabled. Select a real venue with Google Places; the app must obtain the venue center. Publish the event and register an attendee using its promotional QR code.
3. On the attendee emulator use Extended Controls → Location and place the device at a point **at least 1 km away** from the event. Or use `adb -s emulator-5556 emu geo fix <longitude> <latitude>` (note that **longitude comes first**). Open the event's check-in QR and attempt check-in: expect an **outside-radius** error and unchanged count.
4. On Organizer open the event's **Check-In Map** to see a translucent 150 m circle around the event's saved venue center and the attendee check-in markers. The circle appears only when `GeoLocOn` is enabled and valid stored center coordinates exist. Move the attendee emulator's location to the selected venue and wait for an updated GPS fix. Retry check-in; expect success and an updated organizer attendee list. Inspect `events/{eventId}/CheckInLatitude`, `CheckInLongitude` in Firestore Emulator UI; new events should not have a `CheckInRadiusMeters` field.
5. Retry with Android location permission denied or Precise Location switched off; check-in should not succeed. Also test a separate event with the restriction off: check-in should not require GPS and the organizer map should show no geofence circle. On Android, valid location timestamps may be at most 2 minutes old or at most 30 seconds ahead, matching the backend.

## Regression tests

From the **repo root**:

```bash
node --test functions/geofence.test.js
firebase emulators:exec --project demo-mergefault-geofence \
  --config firebase.local.json --only firestore \
  'node --test functions/geofence.integration.test.js'
```

The integration test *skips itself* unless `FIRESTORE_EMULATOR_HOST` is set. To ensure it ran, check for non-skipped results rather than treating a skipped run as a pass. If the suite is already running, use its Firestore emulator instead of starting a second instance.

Build Android and run the focused overlay/timestamp tests on **one selected emulator**:

```bash
./MergeFault/gradlew -p MergeFault :app:compileDebugJavaWithJavac
ANDROID_SERIAL=emulator-5554 ./MergeFault/gradlew -p MergeFault connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=com.example.mergefault.GeofenceDisplayAndTimestampTest
```

Then run the full Android instrumentation suite when ready. The focused test checks that the circle is centered on the saved venue coordinates, is 150 m in radius, is absent for unrestricted/unconfigured events, and that Android allows location readings no older than 120 seconds and no more than 30 seconds in the future.

> No production Firebase deploy is required or recommended for this local demo.
