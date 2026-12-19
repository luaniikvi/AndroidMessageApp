package com.example.androidmessageapp.navigation;

import android.content.Context;
import android.content.res.Configuration;
import android.os.Parcelable;
import android.util.SparseArray;
import android.view.ContextThemeWrapper;
import android.view.LayoutInflater;
import android.view.View;
import androidx.test.platform.app.InstrumentationRegistry;
import com.example.androidmessageapp.R;
import com.example.androidmessageapp.databinding.IdScreenBinding;
import org.junit.Test;
import static org.junit.Assert.*;

public class LandscapeNavigationTest {
    @Test public void navigationAndPrivacyControlsRestoreInBothOrientations() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            SparseArray<Parcelable> navigation = new SparseArray<>(), identity = new SparseArray<>();
            for (int orientation : new int[]{Configuration.ORIENTATION_PORTRAIT,
                    Configuration.ORIENTATION_LANDSCAPE, Configuration.ORIENTATION_PORTRAIT}) {
                Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
                Configuration config = new Configuration(context.getResources().getConfiguration());
                config.orientation = orientation;
                LayoutInflater inflater = LayoutInflater.from(new ContextThemeWrapper(
                        context.createConfigurationContext(config), R.style.Theme_Social));
                View bar = inflater.inflate(R.layout.messy_glass_navigation, null);
                bar.restoreHierarchyState(navigation);
                for (int id : new int[]{R.id.glass_tab_conversations, R.id.glass_tab_calls,
                        R.id.glass_tab_people, R.id.glass_tab_settings}) assertNotNull(bar.findViewById(id));
                bar.saveHierarchyState(navigation);
                IdScreenBinding screen = IdScreenBinding.inflate(inflater);
                screen.getRoot().restoreHierarchyState(identity);
                assertNotNull(screen.strangerMessages);
                assertNotNull(screen.strangerCalls);
                screen.getRoot().saveHierarchyState(identity);
            }
        });
    }
}
