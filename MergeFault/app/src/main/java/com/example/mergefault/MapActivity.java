package com.example.mergefault;

import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.os.Bundle;
import android.util.Log;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import com.example.mergefault.data.AttendeeRepository;
import com.example.mergefault.data.EventRepository;
import com.google.android.gms.maps.CameraUpdateFactory;
import com.google.android.gms.maps.GoogleMap;
import com.google.android.gms.maps.OnMapReadyCallback;
import com.google.android.gms.maps.SupportMapFragment;
import com.google.android.gms.maps.model.BitmapDescriptorFactory;
import com.google.android.gms.maps.model.CircleOptions;
import com.google.android.gms.maps.model.LatLng;
import com.google.android.gms.maps.model.MarkerOptions;
import com.google.android.libraries.places.api.Places;
import com.google.android.libraries.places.api.model.Place;
import com.google.android.libraries.places.api.model.Place.Field;
import com.google.android.libraries.places.api.net.FetchPlaceRequest;
import com.google.android.libraries.places.api.net.PlacesClient;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Activity to display an event location and attendee check-in locations on a map.
 */
public class MapActivity extends AppCompatActivity implements OnMapReadyCallback {

    // Keep this in sync with the server-only CHECK_IN_RADIUS_METERS in
    // functions/geofence.js. This display value is never sent to the server.
    static final double ON_SITE_RADIUS_METERS = 150.0;

    private String placeId;
    private String eventId;
    private GoogleMap googleMap;
    private PlacesClient placesClient;
    private AttendeeRepository attendeeRepository;
    private EventRepository eventRepository;
    private final List<LatLng> checkedInLocations = new ArrayList<>();

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_map);

        attendeeRepository = new AttendeeRepository();
        eventRepository = new EventRepository();
        placesClient = Places.createClient(this);

        Intent intent = getIntent();
        placeId = intent.getStringExtra("placeID");
        eventId = intent.getStringExtra("EventId");

        SupportMapFragment mapFragment =
                (SupportMapFragment) getSupportFragmentManager()
                        .findFragmentById(R.id.map);

        if (mapFragment == null) {
            Log.e("MapActivity", "SupportMapFragment is null");
        } else {
            mapFragment.getMapAsync(this);
        }

        loadCheckedInLocations();

        // Android Back returns to the existing Event Options instance.
    }

    /**
     * Loads attendee check-in locations through the attendee repository.
     */
    private void loadCheckedInLocations() {
        attendeeRepository
                .getEventCheckInLocations(eventId)
                .addOnSuccessListener(locations -> {
                    checkedInLocations.clear();

                    for (String location : locations) {
                        LatLng latLng = parseCheckInLocation(location);

                        if (latLng != null) {
                            checkedInLocations.add(latLng);
                        }
                    }

                    addCheckedInMarkersToMap();
                })
                .addOnFailureListener(error ->
                        Log.e(
                                "MapActivity",
                                "Failed to load attendee check-in locations",
                                error
                        )
                );
    }

    /**
     * Converts the stored "Latitude: x, Longitude: y" value into a LatLng.
     */
    private LatLng parseCheckInLocation(String checkedInLocation) {
        if (checkedInLocation == null) {
            return null;
        }

        String[] latLngParts = checkedInLocation.split(",");

        if (latLngParts.length != 2) {
            Log.e("MapActivity", "Invalid checked-in location format");
            return null;
        }

        String[] latitudeParts = latLngParts[0].split(":", 2);
        String[] longitudeParts = latLngParts[1].split(":", 2);

        if (latitudeParts.length != 2 || longitudeParts.length != 2) {
            Log.e("MapActivity", "Invalid checked-in location format");
            return null;
        }

        try {
            double latitude = Double.parseDouble(latitudeParts[1].trim());
            double longitude = Double.parseDouble(longitudeParts[1].trim());
            return new LatLng(latitude, longitude);
        } catch (NumberFormatException error) {
            Log.e(
                    "MapActivity",
                    "Error parsing latitude and longitude",
                    error
            );
            return null;
        }
    }

    /**
     * Adds every loaded attendee check-in marker once the map is available.
     */
    private void addCheckedInMarkersToMap() {
        if (googleMap == null) {
            return;
        }

        for (LatLng checkedInLocation : checkedInLocations) {
            addCheckedInMarkerToMap(checkedInLocation, googleMap);
        }
    }

    /**
     * Returns the saved center that the check-in Cloud Function enforces.
     * Do not draw an imaginary geofence around unrestricted or legacy events.
     */
    static LatLng geofenceCenter(Event event) {
        if (event == null || !Boolean.TRUE.equals(event.getGeoLocOn())) {
            return null;
        }
        Double latitude = event.getCheckInLatitude();
        Double longitude = event.getCheckInLongitude();
        if (latitude == null || longitude == null
                || !Double.isFinite(latitude) || !Double.isFinite(longitude)
                || latitude < -90 || latitude > 90
                || longitude < -180 || longitude > 180) {
            return null;
        }
        return new LatLng(latitude, longitude);
    }

    /** Builds the map overlay at the exact same radius enforced by Firebase. */
    static CircleOptions geofenceCircleOptions(LatLng center) {
        return new CircleOptions()
                .center(center)
                .radius(ON_SITE_RADIUS_METERS)
                .strokeWidth(3f)
                .strokeColor(Color.rgb(43, 125, 80))
                .fillColor(Color.argb(48, 43, 125, 80));
    }

    /**
     * Load the event first so the circle and venue pin use the location stored
     * in Firestore. Places is still used to retrieve the venue's display name.
     */
    @Override
    public void onMapReady(GoogleMap googleMap) {
        this.googleMap = googleMap;
        addCheckedInMarkersToMap();

        eventRepository.getEvent(eventId)
                .addOnSuccessListener(event -> {
                    LatLng center = geofenceCenter(event);
                    if (center != null) {
                        googleMap.addCircle(geofenceCircleOptions(center));
                        googleMap.moveCamera(
                                CameraUpdateFactory.newLatLngZoom(center, 17f));
                    } else if (event != null
                            && Boolean.TRUE.equals(event.getGeoLocOn())) {
                        Log.w("MapActivity", "On-site event has no valid center");
                    }

                    String selectedPlaceId = event != null
                            && event.getPlaceId() != null
                            ? event.getPlaceId() : placeId;
                    String fallbackLabel = event != null
                            ? event.getLocation() : getString(R.string.event_location_map_marker);
                    loadVenueMarker(selectedPlaceId, center, fallbackLabel);
                })
                .addOnFailureListener(error -> {
                    Log.e("MapActivity", "Failed to load event geofence", error);
                    loadVenueMarker(placeId, null,
                            getString(R.string.event_location_map_marker));
                });
    }

    /**
     * Adds the venue icon once Places supplies a display name. For restricted
     * events, the icon stays on the backend's saved center, not an independently
     * fetched coordinate that might have drifted from it.
     */
    private void loadVenueMarker(String selectedPlaceId, LatLng center,
                                 String fallbackLabel) {
        if (selectedPlaceId == null || selectedPlaceId.trim().isEmpty()) {
            if (center != null) {
                addVenueMarker(center, fallbackLabel, true);
            }
            return;
        }

        List<Field> placeFields = Arrays.asList(
                Field.LOCATION,
                Field.DISPLAY_NAME
        );
        FetchPlaceRequest request =
                FetchPlaceRequest.newInstance(selectedPlaceId, placeFields);

        placesClient.fetchPlace(request)
                .addOnSuccessListener(response -> {
                    Place place = response.getPlace();
                    LatLng placeLocation = place.getLocation();
                    LatLng markerCenter = center != null ? center : placeLocation;
                    if (markerCenter != null) {
                        String label = place.getDisplayName() != null
                                ? place.getDisplayName() : fallbackLabel;
                        addVenueMarker(markerCenter, label, center != null);
                    }
                })
                .addOnFailureListener(error -> {
                    Log.e("MapActivity", "Place not found", error);
                    // The venue is still visible when the saved center exists.
                    if (center != null) {
                        addVenueMarker(center, fallbackLabel, true);
                    }
                });
    }

    private void addVenueMarker(LatLng location, String label,
                                boolean geofenced) {
        Bitmap originalBitmap = BitmapFactory.decodeResource(
                getResources(), R.drawable.event_location);
        Bitmap resizedBitmap = Bitmap.createScaledBitmap(
                originalBitmap, 150, 150, false);

        googleMap.addMarker(new MarkerOptions()
                .position(location)
                .title(label)
                .icon(BitmapDescriptorFactory.fromBitmap(resizedBitmap)));
        googleMap.moveCamera(CameraUpdateFactory.newLatLngZoom(
                location, geofenced ? 17f : 15f));
    }

    /**
     * Adds a checked-in attendee marker to the map.
     *
     * @param checkedInLatLng attendee check-in coordinates
     * @param googleMap map receiving the marker
     */
    protected void addCheckedInMarkerToMap(
            LatLng checkedInLatLng,
            GoogleMap googleMap
    ) {
        if (googleMap == null || checkedInLatLng == null) {
            return;
        }

        Bitmap originalBitmap = BitmapFactory.decodeResource(
                getResources(),
                R.drawable.user_location
        );

        Bitmap resizedBitmap = Bitmap.createScaledBitmap(
                originalBitmap,
                100,
                100,
                false
        );

        MarkerOptions checkedInMarkerOptions = new MarkerOptions()
                .position(checkedInLatLng)
                .title("Checked In Location")
                .icon(BitmapDescriptorFactory.fromBitmap(resizedBitmap));

        googleMap.addMarker(checkedInMarkerOptions);
    }
}
