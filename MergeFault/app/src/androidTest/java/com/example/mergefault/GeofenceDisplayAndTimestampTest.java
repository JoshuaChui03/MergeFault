package com.example.mergefault;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.google.android.gms.maps.model.CircleOptions;
import com.google.android.gms.maps.model.LatLng;

import org.junit.Test;
import org.junit.runner.RunWith;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** Checks overlay geometry and the client-side time window without Firebase. */
@RunWith(AndroidJUnit4.class)
public class GeofenceDisplayAndTimestampTest {

    @Test
    public void mapUsesSavedEventCoordinatesAndFixedRadius() {
        Event event = new Event();
        event.setGeoLocOn(true);
        event.setCheckInLatitude(51.0486);
        event.setCheckInLongitude(-114.0708);

        LatLng center = MapActivity.geofenceCenter(event);
        assertNotNull(center);
        CircleOptions overlay = MapActivity.geofenceCircleOptions(center);
        assertEquals(51.0486, overlay.getCenter().latitude, 0.000001);
        assertEquals(-114.0708, overlay.getCenter().longitude, 0.000001);
        assertEquals(150.0, overlay.getRadius(), 0.0);
    }

    @Test
    public void unrestrictedAndUnconfiguredEventsHaveNoCircle() {
        Event event = new Event();
        event.setGeoLocOn(false);
        event.setCheckInLatitude(51.0486);
        event.setCheckInLongitude(-114.0708);
        assertNull(MapActivity.geofenceCenter(event));

        event.setGeoLocOn(true);
        event.setCheckInLatitude(null);
        assertNull(MapActivity.geofenceCenter(event));
        event.setCheckInLatitude(91.0);
        assertNull(MapActivity.geofenceCenter(event));
    }

    @Test
    public void clientAcceptsOnlyBackendTimestampWindow() {
        long now = 1_800_000_000_000L;
        assertTrue(AttendeeCheckInScreenActivity.isLocationTimestampValid(now, now));
        assertTrue(AttendeeCheckInScreenActivity.isLocationTimestampValid(
                now - 120_000L, now));
        assertFalse(AttendeeCheckInScreenActivity.isLocationTimestampValid(
                now - 120_001L, now));
        assertTrue(AttendeeCheckInScreenActivity.isLocationTimestampValid(
                now + 30_000L, now));
        assertFalse(AttendeeCheckInScreenActivity.isLocationTimestampValid(
                now + 30_001L, now));
    }
}
