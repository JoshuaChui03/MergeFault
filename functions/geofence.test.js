const {test} = require("node:test");
const assert = require("node:assert/strict");
const {
  CHECK_IN_RADIUS_METERS,
  MAX_ACCURACY_METERS,
  MAX_LOCATION_AGE_MILLIS,
  FUTURE_LOCATION_TOLERANCE_MILLIS,
  isValidCoordinates, distanceMeters,
} = require("./geofence");

test("distance is zero for matching coordinates", () => {
  assert.equal(distanceMeters(51.0486, -114.0708, 51.0486, -114.0708), 0);
});

test("haversine is symmetric and works across the dateline", () => {
  const a = distanceMeters(0, 179.99, 0, -179.99);
  const b = distanceMeters(0, -179.99, 0, 179.99);
  assert.ok(Math.abs(a - b) < 0.00001);
  assert.ok(a > 2000 && a < 2500);
});

test("150-meter boundary has inside and outside points", () => {
  const center = {lat: 51.0, lon: -114.0};
  const inside = distanceMeters(center.lat, center.lon,
      center.lat + (140 / 111195), center.lon);
  const outside = distanceMeters(center.lat, center.lon,
      center.lat + (160 / 111195), center.lon);
  assert.ok(inside < CHECK_IN_RADIUS_METERS);
  assert.ok(outside > CHECK_IN_RADIUS_METERS);
});

test("coordinates must be finite WGS84 values", () => {
  assert.equal(isValidCoordinates(90, -180), true);
  for (const [lat, lon] of [[91, 0], [0, -181], [NaN, 0],
    [undefined, 0], [null, 0], [0, Infinity]]) {
    assert.equal(isValidCoordinates(lat, lon), false);
  }
});

test("accuracy and freshness limits are declared centrally", () => {
  assert.equal(MAX_ACCURACY_METERS, 100);
  assert.equal(MAX_LOCATION_AGE_MILLIS, 120000);
  assert.equal(FUTURE_LOCATION_TOLERANCE_MILLIS, 30000);
});
