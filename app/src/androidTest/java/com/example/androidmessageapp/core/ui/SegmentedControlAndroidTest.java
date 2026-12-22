package com.example.androidmessageapp.core.ui;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.TextView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;
import com.example.androidmessageapp.R;
import com.example.androidmessageapp.feature.chat.HostActivity;
import java.util.Locale;
import static org.junit.Assert.*;
import org.junit.Test;

public class SegmentedControlAndroidTest {
    private static SegmentedControl add(LinearLayout root, String title, int[] labels) {
        Context context = root.getContext();
        int space = Math.round(context.getResources().getDisplayMetrics().density * 12);
        TextView heading = new TextView(context);
        heading.setText(title);
        heading.setTextColor(context.getColor(R.color.messy_text));
        heading.setTextSize(20);
        heading.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        heading.setPadding(space * 2, space, space, space);
        root.addView(heading);
        SegmentedControl group = new SegmentedControl(context, null);
        for (int label : labels) group.addOption(View.generateViewId(), label);
        group.check(group.getChildAt(0).getId());
        LinearLayout.LayoutParams layout = new LinearLayout.LayoutParams(-1, -2);
        layout.setMargins(space, 0, space, space);
        root.addView(group, layout);
        return group;
    }

    private static void verify(SegmentedControl group, int index) {
        Bitmap pixels = Bitmap.createBitmap(group.getWidth(), group.getHeight(), Bitmap.Config.ARGB_8888);
        group.draw(new Canvas(pixels));
        for (int i = 0; i < group.getChildCount(); i++) {
            RadioButton button = (RadioButton) group.getChildAt(i);
            assertEquals(i == index, button.isChecked());
            assertEquals(group.getContext().getColor(i == index ? R.color.segment_selected : R.color.segment_track),
                    pixels.getPixel((button.getLeft() + button.getRight()) / 2, button.getTop() + 4));
            assertEquals(group.getContext().getColor(i == index ? R.color.segment_ink : R.color.segment_muted),
                    button.getCurrentTextColor());
        }
        pixels.recycle();
    }

    @Test public void slidesAcrossBothGroupsAndReverses() {
        try (ActivityScenario<HostActivity> screen = ActivityScenario.launch(HostActivity.class)) {
            SegmentedControl[] groups = new SegmentedControl[2];
            screen.onActivity(activity -> {
                Configuration config = new Configuration(activity.getResources().getConfiguration());
                config.setLocale(Locale.forLanguageTag("vi"));
                Context context = new android.view.ContextThemeWrapper(activity.createConfigurationContext(config), R.style.Theme_Social);
                LinearLayout root = new LinearLayout(context);
                root.setOrientation(LinearLayout.VERTICAL);
                root.setGravity(Gravity.CENTER_VERTICAL);
                root.setBackgroundColor(context.getColor(R.color.messy_background));
                groups[0] = add(root, "Trò chuyện", new int[]{R.string.inbox_all, R.string.inbox_unread, R.string.inbox_groups, R.string.inbox_strangers});
                groups[1] = add(root, "Bạn bè", new int[]{R.string.id_all, R.string.id_search, R.string.id_requests});
                activity.setContentView(root);
            });
            InstrumentationRegistry.getInstrumentation().waitForIdleSync();
            screen.onActivity(a -> { verify(groups[0], 0); verify(groups[1], 0); });
            for (int[] pair : new int[][]{{1, 1}, {2, 2}, {3, 0}, {0, 2}}) {
                screen.onActivity(a -> {
                    groups[0].getChildAt(pair[0]).performClick();
                    groups[1].getChildAt(pair[1]).performClick();
                });
                SystemClock.sleep(750);
                screen.onActivity(a -> { verify(groups[0], pair[0]); verify(groups[1], pair[1]); });
            }
            screen.onActivity(a -> groups[0].getChildAt(3).performClick());
            SystemClock.sleep(95);
            screen.onActivity(a -> groups[0].getChildAt(1).performClick());
            SystemClock.sleep(600);
            screen.onActivity(a -> {
                verify(groups[0], 1);
                groups[1].clearCheck();
                verify(groups[1], -1);
            });
        }
    }
}
