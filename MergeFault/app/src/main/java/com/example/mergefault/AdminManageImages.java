package com.example.mergefault;

import android.app.AlertDialog;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.widget.AdapterView;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.ListView;
import android.widget.Toast;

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
                        .setTitle(attendeeProfile ? R.string.remove_profile_image_title
                                : R.string.remove_event_poster_title)
                        .setMessage(R.string.confirm_remove_image)
                        .setNegativeButton(R.string.action_cancel, null)
                        .setPositiveButton(R.string.action_remove, (dialog, which) -> deleteImage(image))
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

        // Back reveals the existing Admin Home activity.
        cancelButton.setOnClickListener(v -> finish());
        // The logo also returns to the admin menu without creating a new one.
        homeButton.setOnClickListener(v -> finish());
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
                                R.string.ui_image_successfully_deleted,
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
                            R.string.ui_could_not_delete_image,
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
