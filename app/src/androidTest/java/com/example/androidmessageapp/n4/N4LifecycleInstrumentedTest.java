package com.example.androidmessageapp.n4;

import android.content.Context;
import android.content.Intent;
import android.os.SystemClock;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.example.androidmessageapp.foundation.contracts.Route;
import com.example.androidmessageapp.feature.n4.*;
import com.example.androidmessageapp.feature.n4.demo.N4DemoActivity;
import com.example.androidmessageapp.feature.n4.ui.N4Activity;
import com.example.androidmessageapp.foundation.ui.databinding.N4OptionInputBinding;
import com.example.androidmessageapp.foundation.ui.databinding.N4FormScreenBinding;
import com.example.androidmessageapp.foundation.ui.R;
import org.junit.*;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

/** Requires an emulator/device. A compiled test APK is not evidence these checks ran. */
@RunWith(AndroidJUnit4.class)
public class N4LifecycleInstrumentedTest {
    @After public void cleanup() { InstrumentationRegistry.getInstrumentation().runOnMainSync(N4Feature::uninstall); }
    @Test public void rotationKeepsSessionControllerAndListAdapter() throws Exception {
        try (ActivityScenario<N4DemoActivity> hub = ActivityScenario.launch(N4DemoActivity.class)) {
            waitForGraph(); N4Graph[] initial = new N4Graph[1]; InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> initial[0] = N4Feature.current());
            Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
            try (ActivityScenario<N4Activity> list = ActivityScenario.launch(N4Activity.intent(context, Route.of(Route.Name.Conversations, null)))) {
                list.recreate(); list.onActivity(activity -> {
                    assertSame(initial[0], N4Feature.current()); assertSame(initial[0].calls, N4Feature.current().calls);
                    androidx.recyclerview.widget.RecyclerView recycler = activity.findViewById(R.id.list); assertTrue(recycler.getAdapter() instanceof androidx.recyclerview.widget.ListAdapter);
                });
            }
        }
    }
    @Test public void memberCannotSeeManageGroupAction() throws Exception {
        try (ActivityScenario<N4DemoActivity> hub = ActivityScenario.launch(N4DemoActivity.class)) {
            waitForGraph(); Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
            try (ActivityScenario<N4Activity> group = ActivityScenario.launch(N4Activity.intent(context, Route.of(Route.Name.GroupDetails, "00000000-0000-4000-8000-000000000103")))) {
                long deadline = SystemClock.elapsedRealtime() + 5000; boolean[] loaded = {false};
                while (!loaded[0] && SystemClock.elapsedRealtime() < deadline) {
                    group.onActivity(activity -> { androidx.recyclerview.widget.RecyclerView list = activity.findViewById(R.id.list); loaded[0] = list.getAdapter() != null && list.getAdapter().getItemCount() > 0; });
                    if (!loaded[0]) SystemClock.sleep(50);
                }
                assertTrue("Permission assertion requires loaded members", loaded[0]);
                group.onActivity(activity -> assertEquals(android.view.View.GONE, activity.findViewById(R.id.action).getVisibility()));
            }
        }
    }
    @Test public void rotatingPollDraftPreservesDistinctQuestionAndOptions() throws Exception {
        try (ActivityScenario<N4DemoActivity> hub = ActivityScenario.launch(N4DemoActivity.class)) {
            waitForGraph(); Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
            try (ActivityScenario<N4Activity> form = ActivityScenario.launch(N4Activity.intent(context, Route.of(Route.Name.CreatePoll, "00000000-0000-4000-8000-000000000100")))) {
                form.onActivity(activity -> {
                    android.view.ViewGroup content = activity.findViewById(android.R.id.content);
                    N4FormScreenBinding b = N4FormScreenBinding.bind(content.getChildAt(0));
                    b.input.setText("Nhóm mình họp vào ngày nào?");
                    N4OptionInputBinding.bind(b.options.getChildAt(0)).input.setText("Thứ bảy");
                    N4OptionInputBinding.bind(b.options.getChildAt(1)).input.setText("Chủ nhật");
                });
                form.recreate(); form.onActivity(activity -> {
                    android.view.ViewGroup content = activity.findViewById(android.R.id.content);
                    N4FormScreenBinding b = N4FormScreenBinding.bind(content.getChildAt(0));
                    assertEquals("Nhóm mình họp vào ngày nào?", b.input.getText().toString());
                    assertEquals("Thứ bảy", N4OptionInputBinding.bind(b.options.getChildAt(0)).input.getText().toString());
                    assertEquals("Chủ nhật", N4OptionInputBinding.bind(b.options.getChildAt(1)).input.getText().toString());
                    assertFalse(N4OptionInputBinding.bind(b.options.getChildAt(0)).remove.isEnabled());
                });
            }
        }
    }
    private void waitForGraph() throws Exception {
        long deadline = SystemClock.elapsedRealtime() + 5000;
        while (SystemClock.elapsedRealtime() < deadline) {
            boolean[] ready = {false}; InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> ready[0] = N4Feature.current() != null && !N4Feature.current().isClosed());
            if (ready[0]) return; SystemClock.sleep(50);
        }
        fail("Demo graph was not installed");
    }
}
