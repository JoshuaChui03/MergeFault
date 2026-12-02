package com.example.mergefault;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.squareup.picasso.Picasso;

import java.util.ArrayList;
import java.util.Objects;

/**
 * An ArrayAdapter implementation for managing attendees in various contexts.
 */
public class AttendeeArrayAdapter extends ArrayAdapter<Attendee>{
    /**
     * The list of attendees.
     */
    private ArrayList<Attendee> attendees;
    /**
     * The context in which the adapter is used.
     */
    private Context context;
    /**
     * The user role (e.g., "admin" or "organizer").
     */
    private String user;
    /**
     * Constructs a new AttendeeArrayAdapter.
     *
     * @param context   The context in which the adapter is used.
     * @param attendees The list of attendees.
     * @param user      The user role (e.g., "admin" or "organizer").
     */
    public AttendeeArrayAdapter(Context context, ArrayList<Attendee> attendees, String user){
        super (context, 0, attendees);
        this.context = context;
        this.attendees = attendees;
        this.user = user;
    }

    /**
     * Get a View that displays the data at the specified position in the data set.
     *
     * @param position    The position of the item within the adapter's data set.
     * @param convertView The old view to reuse, if possible.
     * @param parent      The parent that this view will eventually be attached to.
     * @return A View corresponding to the data at the specified position.
     */
    @NonNull
    @Override
    public View getView(int position, @Nullable View convertView, @NonNull ViewGroup parent){
        View view = convertView;
        if (view == null && user.equals("admin")){
            view = LayoutInflater.from(getContext()).inflate(R.layout.admin_manage_profiles_content, parent, false);
            Attendee attendee = getItem(position);
            TextView attendeeName = view.findViewById(R.id.nameText);
            ImageView attendeePFP = view.findViewById(R.id.pfpImageView);
            attendeeName.setText(attendee.getName());
            if (attendee.getProfImageURL() != null){
                Picasso.get().load(attendee.getProfImageURL()).into(attendeePFP);
            }



        } else if (view == null && user.equals("organizer")) {
            view = LayoutInflater.from(getContext()).inflate(R.layout.organizer_attendee_list_content, parent, false);
            Attendee attendee = getItem(position);
            TextView attendeeName = view.findViewById(R.id.nameText);
            ImageView attendeePFP = view.findViewById(R.id.pfpImageView);
            attendeeName.setText(attendee.getName());
            Picasso.get().load(attendee.getProfImageURL()).into(attendeePFP);
            TextView checkInCounter = view.findViewById(R.id.checkInCountText);
            TextView checkedInStatus = view.findViewById(R.id.checkedInText);
            checkInCounter.setText(attendee.getCheckInCount().toString());

            if (attendee.getCheckedIn()) {
                checkedInStatus.setText(R.string.yes);
            } else {
                checkedInStatus.setText(R.string.answer_no);
            }

        } else if (Objects.equals(user, "organizer")){
            Attendee attendee = getItem(position);
            TextView attendeeName = view.findViewById(R.id.nameText);
            ImageView attendeePFP = view.findViewById(R.id.pfpImageView);
            attendeeName.setText(attendee.getName());
            Picasso.get().load(attendee.getProfImageURL()).into(attendeePFP);
            TextView checkInCounter = view.findViewById(R.id.checkInCountText);
            TextView checkedInStatus = view.findViewById(R.id.checkedInText);
            checkInCounter.setText(attendee.getCheckInCount().toString());

            if (attendee.getCheckedIn()) {
                checkedInStatus.setText(R.string.yes);
            } else {
                checkedInStatus.setText(R.string.answer_no);
            }

        } else if (Objects.equals(user, "admin")) {
            Attendee attendee = getItem(position);
            TextView attendeeName = view.findViewById(R.id.nameText);
            ImageView attendeePFP = view.findViewById(R.id.pfpImageView);
            attendeeName.setText(attendee.getName());
            Picasso.get().load(attendee.getProfImageURL()).into(attendeePFP);

        }
        return view;
    }
}
