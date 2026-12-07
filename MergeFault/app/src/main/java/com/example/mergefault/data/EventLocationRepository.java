package com.example.mergefault.data;

import android.content.Context;

import com.google.android.gms.maps.model.LatLng;
import com.google.android.gms.tasks.Task;
import com.google.android.libraries.places.api.model.Place;
import com.google.android.libraries.places.api.net.FetchPlaceRequest;
import com.google.android.libraries.places.api.Places;

import java.util.Collections;

/** Resolves the selected Google Place to the event's check-in coordinates. */
public class EventLocationRepository {

    public Task<LatLng> getCoordinates(Context context, String placeId) {
        if (placeId == null || placeId.trim().isEmpty()) {
            return com.google.android.gms.tasks.Tasks.forException(
                    new IllegalArgumentException("Select a valid event location."));
        }

        FetchPlaceRequest request = FetchPlaceRequest.builder(
                placeId, Collections.singletonList(Place.Field.LOCATION)).build();

        return Places.createClient(context.getApplicationContext())
                .fetchPlace(request)
                .continueWith(task -> {
                    if (!task.isSuccessful()) {
                        throw task.getException() != null ? task.getException()
                                : new IllegalStateException("Could not resolve event location.");
                    }
                    LatLng coordinates = task.getResult().getPlace().getLocation();
                    if (coordinates == null
                            || !Double.isFinite(coordinates.latitude)
                            || !Double.isFinite(coordinates.longitude)
                            || Math.abs(coordinates.latitude) > 90
                            || Math.abs(coordinates.longitude) > 180) {
                        throw new IllegalStateException("Selected place has no coordinates.");
                    }
                    return coordinates;
                });
    }
}
