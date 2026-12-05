package com.example.mergefault;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.text.InputType;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.constraintlayout.widget.ConstraintLayout;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Test;
import org.junit.runner.RunWith;

/** Prevents long names and event IDs from expanding list rows indefinitely. */
@RunWith(AndroidJUnit4.class)
public class ListRowLayoutTest {
    private static final String LONG_TEXT =
            "A very long event or attendee name that exceeds the screen width " +
            "and keeps going over many lines, previously expanding the row " +
            "and hiding subsequent list entries below it";

    @Test
    public void eventRowBoundsLongEventNameAndDate() {
        LinearLayout row = inflate(R.layout.attendee_signup_events_content);
        assertBoundedText(row, R.id.eventNameTextView);
        assertBoundedText(row, R.id.organizerText);
        measureBoundedRow(row);
    }

    @Test
    public void organizerAttendeeRowBoundsLongName() {
        LinearLayout row = inflate(R.layout.organizer_attendee_list_content);
        assertBoundedText(row, R.id.nameText);
        measureBoundedRow(row);
    }

    @Test
    public void adminProfileRowBoundsLongName() {
        LinearLayout row = inflate(R.layout.admin_manage_profiles_content);
        assertBoundedText(row, R.id.nameText);
        measureBoundedRow(row);
    }

    @Test
    public void qrReuseRowBoundsLongIdentifier() {
        LinearLayout row = inflate(R.layout.organizer_reuse_content);
        assertBoundedText(row, R.id.eventIdView);
        measureBoundedRow(row);
    }

    @Test
    public void notificationsRowBoundsLongMessage() {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        TextView notification = (TextView) LayoutInflater.from(context)
                .inflate(R.layout.notification_list_item, new FrameLayout(context), false);
        assertEquals(3, notification.getMaxLines());
        assertEquals(TextUtils.TruncateAt.END, notification.getEllipsize());
        notification.setText(LONG_TEXT);

        float density = context.getResources().getDisplayMetrics().density;
        notification.measure(
                View.MeasureSpec.makeMeasureSpec((int) (320 * density), View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        assertTrue("Notification should fit in a compact tappable row",
                notification.getMeasuredHeight() <= (int) (140 * density));
    }

    @Test
    public void organizerNotificationComposerFitsSmallScreenAndSupportsLongMessages() {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        ConstraintLayout screen = (ConstraintLayout) LayoutInflater.from(context)
                .inflate(R.layout.organizer_event_notification, new FrameLayout(context), false);
        EditText input = screen.findViewById(R.id.eventEditText);
        TextView prompt = screen.findViewById(R.id.dayText);
        TextView feedback = screen.findViewById(R.id.setText);
        View send = screen.findViewById(R.id.sendButton);
        View cancel = screen.findViewById(R.id.cancelButton);

        assertEquals(0, input.getLayoutParams().width);
        assertEquals(0, input.getLayoutParams().height);
        assertTrue("Composer must accept multiple lines",
                (input.getInputType() & InputType.TYPE_TEXT_FLAG_MULTI_LINE) != 0);
        assertTrue("Long messages should scroll inside the composer",
                input.isVerticalScrollBarEnabled());

        StringBuilder message = new StringBuilder();
        for (int i = 0; i < 10; i++) {
            message.append(LONG_TEXT).append('\n');
        }
        input.setText(message.toString());
        assertEquals(message.toString(), input.getText().toString());

        float density = context.getResources().getDisplayMetrics().density;
        int width = (int) (320 * density);
        for (int heightDp : new int[]{640, 440}) {
            int height = (int) (heightDp * density);
            screen.measure(
                    View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
            screen.layout(0, 0, width, height);

            assertTrue("Composer should have usable height", input.getHeight() > 0);
            assertTrue("Composer must stay inside screen width",
                    input.getLeft() >= 0 && input.getRight() <= width);
            assertTrue("Composer should follow the prompt", input.getTop() >= prompt.getBottom());
            assertTrue("Composer should not cover feedback", input.getBottom() <= feedback.getTop());
            assertTrue("Feedback should stay above the buttons", feedback.getBottom() <= send.getTop());
            assertTrue("Buttons should remain visible", cancel.getBottom() <= height);
        }
    }

    private LinearLayout inflate(int layoutId) {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        return (LinearLayout) LayoutInflater.from(context)
                .inflate(layoutId, new FrameLayout(context), false);
    }

    private void assertBoundedText(LinearLayout row, int viewId) {
        TextView text = row.findViewById(viewId);
        assertEquals(2, text.getMaxLines());
        assertEquals(TextUtils.TruncateAt.END, text.getEllipsize());
        assertEquals(0, text.getLayoutParams().width);
        assertTrue(((LinearLayout.LayoutParams) text.getLayoutParams()).weight > 0f);
        text.setText(LONG_TEXT);
    }

    private void measureBoundedRow(LinearLayout row) {
        Context context = row.getContext();
        float density = context.getResources().getDisplayMetrics().density;
        int widthPx = (int) (320 * density);
        row.measure(
                View.MeasureSpec.makeMeasureSpec(widthPx, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        assertTrue("Row should remain compact even with very long text",
                row.getMeasuredHeight() <= (int) (140 * density));
    }
}
