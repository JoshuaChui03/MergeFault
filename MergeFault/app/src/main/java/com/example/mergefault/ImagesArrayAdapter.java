package com.example.mergefault;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.squareup.picasso.Picasso;

import java.util.ArrayList;

public class ImagesArrayAdapter extends ArrayAdapter<String[]>{
    private ArrayList<String[]> Images;
    private Context context;

    public ImagesArrayAdapter(Context context, ArrayList<String[]> Images){
        super (context, 0, Images);
        this.context = context;
        this.Images = Images;
    }

    @Nullable
    @Override
    public String[] getItem(int position) {
        return super.getItem(position);
    }

    @NonNull
    @Override
    public View getView(int position, @Nullable View convertView, @NonNull ViewGroup parent){
        View view = convertView;

        if (view == null) {
            view = LayoutInflater.from(getContext()).inflate(R.layout.admin_browse_images_content, parent, false);
        }

        ImageView imageView = view.findViewById(R.id.imagebrowseImageView);
        String[] image = getItem(position);

        if (image != null) {
            Picasso.get().load(image[0]).into(imageView);
        }

        return view;
    }
}
