package com.example.mergefault;

import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Bundle;
import android.util.Log;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import com.example.mergefault.data.AttendeeRepository;
import com.google.android.gms.maps.CameraUpdateFactory;
import com.google.android.gms.maps.GoogleMap;
import com.google.android.gms.maps.OnMapReadyCallback;
import com.google.android.gms.maps.SupportMapFragment;
import com.google.android.gms.maps.model.BitmapDescriptorFactory;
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

    private String placeId;
    private String eventId;
    private String organizerId;
    private GoogleMap googleMap;
    private PlacesClient placesClient;
    private AttendeeRepository attendeeRepository;
    private final List<LatLng> checkedInLocations = new ArrayList<>();

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_map);

        attendeeRepository = new AttendeeRepository();
        placesClient = Places.createClient(this);

        Intent intent = getIntent();
        placeId = intent.getStringExtra("placeID");
        eventId = intent.getStringExtra("EventId");
        organizerId = intent.getStringExtra("OrganizerID");

        SupportMapFragment mapFragment =
                (SupportMapFragment) getSupportFragmentManager()
                        .findFragmentById(R.id.map);

        if (mapFragment == null) {
            Log.e("MapActivity", "SupportMapFragment is null");
        } else {
            mapFragment.getMapAsync(this);
        }

        loadCheckedInLocations();

        OnBackPressedCallback onBackPressedCallback =
                new OnBackPressedCallback(true) {
                    @Override
                    public void handleOnBackPressed() {
                        Intent backIntent = new Intent(
                                MapActivity.this,
                                OrganizerEventOptions.class
                        );
                        backIntent.putExtra("EventId", eventId);
                        backIntent.putExtra("OrganizerID", organizerId);
                        startActivity(backIntent);
                        finish();
                    }
                };

        getOnBackPressedDispatcher().addCallback(this, onBackPressedCallback);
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
     * Callback method for when the map is ready to be used.
     *
     * @param googleMap The GoogleMap object representing the map.
     */
    @Override
    public void onMapReady(GoogleMap googleMap) {
        this.googleMap = googleMap;
        addCheckedInMarkersToMap();

        List<Field> placeFields = Arrays.asList(
                Field.LOCATION,
                Field.DISPLAY_NAME
        );

        FetchPlaceRequest request =
                FetchPlaceRequest.newInstance(placeId, placeFields);

        placesClient.fetchPlace(request)
                .addOnSuccessListener(response -> {
                    Place place = response.getPlace();
                    LatLng location = place.getLocation();

                    if (location == null) {
                        return;
                    }

                    Bitmap originalBitmap = BitmapFactory.decodeResource(
                            getResources(),
                            R.drawable.event_location
                    );

                    Bitmap resizedBitmap = Bitmap.createScaledBitmap(
                            originalBitmap,
                            150,
                            150,
                            false
                    );

                    MarkerOptions markerOptions = new MarkerOptions()
                            .position(location)
                            .title(place.getDisplayName())
                            .icon(BitmapDescriptorFactory.fromBitmap(resizedBitmap));

                    googleMap.addMarker(markerOptions);
                    googleMap.moveCamera(
                            CameraUpdateFactory.newLatLngZoom(location, 15f)
                    );
                })
                .addOnFailureListener(exception ->
                        Log.e(
                                "MapActivity",
                                "Place not found",
                                exception
                        )
                );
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
