package com.example.androidmessageapp.navigation;

import android.app.Activity;
import android.os.Bundle;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;

import com.example.androidmessageapp.R;

/** Debug-only harness: shows the floating navigation bar over a busy backdrop. */
public final class NavPreviewActivity extends Activity {
    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xFFF8FAFC);
        android.widget.ScrollView scroller = new android.widget.ScrollView(this);
        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        int[] colors = {0xFFB91C1C, 0xFF15803D, 0xFF1D4ED8, 0xFF7C3AED, 0xFFEA580C,
                0xFF0891B2, 0xFFBE185D, 0xFF4D7C0F, 0xFFB91C1C, 0xFF15803D,
                0xFF1D4ED8, 0xFF7C3AED, 0xFFEA580C, 0xFF0891B2, 0xFFBE185D, 0xFF4D7C0F};
        for (int color : colors) {
            android.view.View band = new android.view.View(this);
            band.setBackgroundColor(color);
            column.addView(band, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, 480));
        }
        scroller.addView(column);
        root.addView(scroller, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        android.view.View bar = getLayoutInflater().inflate(R.layout.messy_glass_navigation, root, false);
        root.addView(bar);
        setContentView(root);

        FrameLayout.LayoutParams overlay = (FrameLayout.LayoutParams) bar.getLayoutParams();
        overlay.gravity = android.view.Gravity.BOTTOM | android.view.Gravity.CENTER_HORIZONTAL;
        bar.setPadding(bar.getPaddingLeft(), 0, bar.getPaddingRight(), Math.round(24 * density()));
        bar.setVisibility(android.view.View.VISIBLE);
        GlassNavigationBackground backdrop = bar.findViewById(R.id.glass_backdrop);
        backdrop.sample(scroller);
        int start = getIntent().getIntExtra("tab", 0);
        int[] tabs = {R.id.glass_tab_conversations, R.id.glass_tab_calls,
                R.id.glass_tab_people, R.id.glass_tab_settings};
        for (int i = 0; i < tabs.length; i++) selected(tabs[i], i == start);
    }

    private float density() { return getResources().getDisplayMetrics().density; }

    private void selected(int id, boolean on) {
        FrameLayout button = findViewById(id);
        android.view.View icon = button.getChildAt(0);
        FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) icon.getLayoutParams();
        float density = density();
        params.width = params.height = Math.round((on ? 40 : 22) * density);
        icon.setLayoutParams(params);
        icon.setTranslationY((on ? -17 : 2) * density);
        ((ImageView) icon).setColorFilter(getColor(
                on ? R.color.messy_glass_icon_selected : R.color.messy_glass_icon));
        int padding = on ? Math.round(10 * density) : 0;
        icon.setPadding(padding, padding, padding, padding);
        icon.setBackgroundResource(on ? R.drawable.messy_navigation_selected_glass : 0);
        if (on) ((GlassNavigationBackground) findViewById(R.id.glass_backdrop)).select(button, icon);
    }
}