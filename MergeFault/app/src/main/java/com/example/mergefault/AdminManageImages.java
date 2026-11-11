package com.example.mergefault;

import android.app.AlertDialog;
import android.content.Intent;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.widget.AdapterView;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.ListView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import com.example.mergefault.data.AdminImageRepository;

import java.util.ArrayList;
import java.util.Objects;

/**
 * This activity shows a list of image in real time on the firebase currently and the admin can delete them
 */
public class AdminManageImages extends AppCompatActivity{
    private AdminImageRepository adminImageRepository;
    private AdminImageRepository.Subscription imageSubscription;
    private ListView imagesListView;
    private ArrayList<String[]> images;
    private com.example.mergefault.ImagesArrayAdapter ImagesArrayAdapter;
    private Button cancelButton;
    private ImageView homeButton;


    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState){
        super.onCreate(savedInstanceState);
        setContentView(R.layout.admin_browse_images);

        // Get the necessary objects from the UI
        imagesListView = findViewById(R.id.imageListView);
        cancelButton = findViewById(R.id.cancelButton);
        homeButton = findViewById(R.id.imageView);

        adminImageRepository = new AdminImageRepository();

        // Set up image array adapter and link it to the listview
        images = new ArrayList<String[]>();
        ImagesArrayAdapter = new ImagesArrayAdapter(this, images);
        imagesListView.setAdapter(ImagesArrayAdapter);

        // Keep admin-only actions in the Activity so the adapter remains reusable.
        imagesListView.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
                String[] image = images.get(position);
                boolean attendeeProfile = Objects.equals(image[1], "AttendeeProfile");

                new AlertDialog.Builder(AdminManageImages.this)
                        .setTitle(attendeeProfile ? "Remove Profile Image" : "Remove Event Poster")
                        .setMessage("Are you sure you want to remove this image?")
                        .setNegativeButton("Cancel", null)
                        .setPositiveButton("Remove", (dialog, which) -> deleteImage(image))
                        .show();
            }
        });

        // Keep attendee profile images and event posters synchronized through the repository.
        imageSubscription = adminImageRepository.listenToImages(
                new AdminImageRepository.ImagesListener() {
                    @Override
                    public void onImagesChanged(
                            java.util.List<String[]> updatedImages
                    ) {
                        images.clear();
                        images.addAll(updatedImages);
                        ImagesArrayAdapter.notifyDataSetChanged();
                    }

                    @Override
                    public void onError(Exception error) {
                        Log.e(
                                "Firestore",
                                "Failed to listen for managed images",
                                error
                        );
                    }
                }
        );

        // Set click listener for the "Cancel" button
        cancelButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent intent = new Intent(AdminManageImages.this, AdminHomeActivity.class);
                startActivity(intent);
                finish();
            }
        });
        // Set what happens when back button is pressed
        OnBackPressedCallback onBackPressedCallback = new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                Intent intent = new Intent(AdminManageImages.this, AdminHomeActivity.class);
                startActivity(intent);
                finish();
            }
        };
        AdminManageImages.this.getOnBackPressedDispatcher().addCallback(this, onBackPressedCallback);

        // Set click listener for the Logo
        homeButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent intent = new Intent(AdminManageImages.this, AdminHomeActivity.class);
                startActivity(intent);
                finish();
            }
        });
    }

    /**
     * Removes an attendee profile image or event poster through the repository.
     */
    private void deleteImage(String[] image) {
        adminImageRepository
                .deleteImage(
                        image[0],
                        image[1],
                        image[2]
                )
                .addOnSuccessListener(unused ->
                        Toast.makeText(
                                AdminManageImages.this,
                                "Image successfully deleted",
                                Toast.LENGTH_SHORT
                        ).show()
                )
                .addOnFailureListener(error -> {
                    Log.e(
                            "ImageDelete",
                            "Failed to delete image",
                            error
                    );

                    Toast.makeText(
                            AdminManageImages.this,
                            "Could not delete image",
                            Toast.LENGTH_SHORT
                    ).show();
                });
    }

    @Override
    protected void onDestroy() {
        if (imageSubscription != null) {
            imageSubscription.remove();
        }

        super.onDestroy();
    }

}
