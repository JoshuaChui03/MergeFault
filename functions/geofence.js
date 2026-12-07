// Pure distance calculation for on-site check-in; input is WGS84 lat/lon.
const EARTH_RADIUS_METERS = 6371008.8;
const CHECK_IN_RADIUS_METERS = 150;
const MAX_ACCURACY_METERS = 100;
const MAX_LOCATION_AGE_MILLIS = 120000;
const FUTURE_LOCATION_TOLERANCE_MILLIS = 30000;

/**
 * Checks whether a latitude and longitude are valid WGS84 coordinates.
 * @param {*} latitude Claimed latitude
 * @param {*} longitude Claimed longitude
 * @return {boolean} Whether both fields are finite, valid degrees
 */
function isValidCoordinates(latitude, longitude) {
  return typeof latitude === "number" && Number.isFinite(latitude) &&
    latitude >= -90 && latitude <= 90 &&
    typeof longitude === "number" && Number.isFinite(longitude) &&
    longitude >= -180 && longitude <= 180;
}

/**
 * Calculates the haversine great-circle distance between two GPS fixes.
 * @param {number} latitudeA First latitude
 * @param {number} longitudeA First longitude
 * @param {number} latitudeB Second latitude
 * @param {number} longitudeB Second longitude
 * @return {number} Distance in metres
 */
function distanceMeters(latitudeA, longitudeA, latitudeB, longitudeB) {
  const toRadians = (degree) => degree * Math.PI / 180;
  const dLat = toRadians(latitudeB - latitudeA);
  const dLon = toRadians(longitudeB - longitudeA);
  const a = Math.sin(dLat / 2) ** 2 +
    Math.cos(toRadians(latitudeA)) * Math.cos(toRadians(latitudeB)) *
    Math.sin(dLon / 2) ** 2;
  return 2 * EARTH_RADIUS_METERS * Math.asin(Math.min(1, Math.sqrt(a)));
}

module.exports = {
  CHECK_IN_RADIUS_METERS,
  MAX_ACCURACY_METERS,
  MAX_LOCATION_AGE_MILLIS,
  FUTURE_LOCATION_TOLERANCE_MILLIS,
  isValidCoordinates,
  distanceMeters,
};
