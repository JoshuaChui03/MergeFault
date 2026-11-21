const {createHash, timingSafeEqual} = require("node:crypto");
const {onCall, HttpsError} = require("firebase-functions/v2/https");
const {getAuth} = require("firebase-admin/auth");

// The admin claim must have a server-enforced expiry. Force-closing an app
// prevents its logout callback from running, so a boolean-only claim is unsafe.
const ADMIN_SESSION_MS = 30 * 60 * 1000;

/**
 * @param {Object} token Firebase Authentication token claims
 * @param {number} now Milliseconds since the Unix epoch
 * @return {boolean} Whether the admin authorization is still valid
 */
function hasActiveDemoAdminClaim(token, now = Date.now()) {
  return Boolean(token) && token.demoAdmin === true &&
    Number.isSafeInteger(token.demoAdminExpiresAt) &&
    token.demoAdminExpiresAt > now;
}

// These callables are intentionally inert in production. Keep the demo
// password in functions/.env.local, not in Android or committed source code.
/**
 * Reports whether the callable is running with both required local emulators.
 *
 * @return {boolean}
 */
function isLocalDemoEmulator() {
  return Boolean(process.env.FIREBASE_AUTH_EMULATOR_HOST) &&
    Boolean(process.env.FIRESTORE_EMULATOR_HOST);
}

/**
 * Restricts debug-admin overrides to claim-bearing emulator callers.
 *
 * @param {Object} request Firebase callable request
 */
function requireLocalDemoAdmin(request) {
  if (!isLocalDemoEmulator() || !request.auth ||
      !hasActiveDemoAdminClaim(request.auth.token)) {
    throw new HttpsError("permission-denied",
        "Local emulator administrator access is required.");
  }
}

/**
 * Requires an authenticated user connected to the local Firebase emulators.
 *
 * @param {Object} request Firebase callable request
 * @return {string} Firebase Auth UID
 */
function requireLocalIdentity(request) {
  if (!isLocalDemoEmulator()) {
    throw new HttpsError("permission-denied",
        "Demo administrator login runs only in the local emulators.");
  }
  if (!request.auth || !request.auth.uid) {
    throw new HttpsError("unauthenticated", "Sign in first.");
  }
  return request.auth.uid;
}

/**
 * Compare the supplied passcode with the configured local-only password.
 *
 * @param {string} submitted Entered password
 * @param {string} expected Environment password
 * @return {boolean} Whether the passwords match
 */
function passwordMatches(submitted, expected) {
  if (typeof submitted !== "string" ||
      submitted.length === 0 || submitted.length > 128 ||
      typeof expected !== "string" || expected.length === 0) {
    return false;
  }
  const hash = (value) => createHash("sha256").update(value).digest();
  return timingSafeEqual(hash(submitted), hash(expected));
}

exports.activateDemoAdmin = onCall(async (request) => {
  const uid = requireLocalIdentity(request);
  if (!passwordMatches(request.data && request.data.password,
      process.env.DEMO_ADMIN_PASSWORD)) {
    throw new HttpsError("permission-denied", "Invalid demo admin password.");
  }
  const user = await getAuth().getUser(uid);
  await getAuth().setCustomUserClaims(uid, {
    ...(user.customClaims || {}),
    demoAdmin: true,
    demoAdminExpiresAt: Date.now() + ADMIN_SESSION_MS,
  });
  return {granted: true};
});

exports.deactivateDemoAdmin = onCall(async (request) => {
  const uid = requireLocalIdentity(request);
  const user = await getAuth().getUser(uid);
  const claims = {...(user.customClaims || {})};
  delete claims.demoAdmin;
  delete claims.demoAdminExpiresAt;
  await getAuth().setCustomUserClaims(uid, claims);
  return {granted: false};
});

exports.requireLocalDemoAdmin = requireLocalDemoAdmin;
exports.isLocalDemoEmulator = isLocalDemoEmulator;
exports.passwordMatches = passwordMatches;
exports.hasActiveDemoAdminClaim = hasActiveDemoAdminClaim;
