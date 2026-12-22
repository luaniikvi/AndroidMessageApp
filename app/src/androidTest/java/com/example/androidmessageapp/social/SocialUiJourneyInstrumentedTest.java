package com.example.androidmessageapp.social;

import android.app.Activity;
import android.content.Context;
import android.content.pm.ActivityInfo;
import android.graphics.Bitmap;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.TextView;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.recyclerview.widget.RecyclerView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry;
import androidx.test.runner.lifecycle.Stage;
import com.example.androidmessageapp.R;
import com.example.androidmessageapp.databinding.*;
import com.example.androidmessageapp.feature.conversations.groups.ui.*;
import com.example.androidmessageapp.feature.conversations.ui.ConversationAdapter;
import com.example.androidmessageapp.feature.conversations.ui.ConversationsTab;
import com.example.androidmessageapp.feature.conversations.ui.ConversationsViewModel;
import com.example.androidmessageapp.di.*;
import com.example.androidmessageapp.feature.social.demo.SocialDemoActivity;
import com.example.androidmessageapp.navigation.SocialActivity;
import com.example.androidmessageapp.core.contracts.Route;
import com.google.android.material.appbar.MaterialToolbar;
import org.junit.*;
import org.junit.runner.RunWith;
import java.io.*;
import java.util.*;
import java.util.function.BooleanSupplier;
import static org.junit.Assert.*;
import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.action.ViewActions.click;
import static androidx.test.espresso.matcher.RootMatchers.isDialog;
import static androidx.test.espresso.matcher.ViewMatchers.withText;
import static androidx.test.espresso.matcher.ViewMatchers.withContentDescription;

/** Real Activities on one device, with debug fixture transport. No backend/media E2E claims. */
@RunWith(AndroidJUnit4.class)
public class SocialUiJourneyInstrumentedTest {
    private static final String GROUP = "00000000-0000-4000-8000-000000000100";
    private static final String DIRECT = "00000000-0000-4000-8000-000000000101";
    private static final String STRANGER = "00000000-0000-4000-8000-000000000104";
    private int originalNightMode;
    @Before public void before() { originalNightMode = AppCompatDelegate.getDefaultNightMode(); }
    @After public void after() {
        main(() -> { SocialFeature.uninstall(); AppCompatDelegate.setDefaultNightMode(originalNightMode); });
    }
    @Test public void searchEmptyErrorAndHiddenList() throws Exception {
        try (ActivityScenario<SocialDemoActivity> hub = ActivityScenario.launch(SocialDemoActivity.class)) {
            graph();
            try (ActivityScenario<SocialActivity> screen = launch(Route.of(Route.Name.Conversations, null))) {
                await(() -> listCount() == 5 && hasConversation(STRANGER)); capture("conversations");
                screen.onActivity(a -> {
                    android.widget.RadioGroup choices = a.findViewById(R.id.inbox_choices);
                    assertEquals(4, choices.getChildCount());
                    assertEquals(R.id.inbox_all, choices.getCheckedRadioButtonId());
                    for (int i = 0; i < 4; i++) {
                        android.widget.RadioButton option = (android.widget.RadioButton) choices.getChildAt(i);
                        assertTrue(option.getWidth() > 0);
                        assertTrue(Math.abs(option.getWidth() - choices.getChildAt(0).getWidth()) <= 1);
                        assertTrue(option.getPaint().measureText(option.getText().toString()) <= option.getWidth());
                    }
                    a.findViewById(R.id.inbox_strangers).performClick();
                    assertEquals(R.id.inbox_strangers, choices.getCheckedRadioButtonId());
                });
                await(() -> listCount() == 1 && hasConversation(STRANGER));
                screen.onActivity(a -> a.findViewById(R.id.inbox_all).performClick());
                await(() -> listCount() == 5 && hasConversation(STRANGER) && hasConversation(DIRECT));
                screen.onActivity(a -> a.findViewById(R.id.inbox_unread).performClick());
                await(() -> listCount() == 2);
                screen.onActivity(a -> a.findViewById(R.id.inbox_groups).performClick());
                await(() -> listCount() == 3);
                screen.onActivity(a -> a.findViewById(R.id.inbox_all).performClick());
                await(() -> listCount() == 5);
                screen.onActivity(a -> ((EditText) a.findViewById(R.id.search)).setText("khong-co-hoi-thoai-nay"));
                await(() -> listCount() == 0 && visible(R.id.empty)); capture("search-empty");
                screen.onActivity(a -> ((EditText) a.findViewById(R.id.search)).setText("a".repeat(101)));
                await(() -> visible(R.id.error)); capture("search-validation");
                screen.onActivity(a -> ((EditText) a.findViewById(R.id.search)).setText("")); await(() -> listCount() == 5);
                screen.onActivity(a -> clickMenu(a, R.string.social_hidden));
                await(() -> listCount() == 1); capture("hidden-list");
                screen.recreate(); screen.onActivity(a -> {
                    assertEquals(a.getString(R.string.social_hidden), toolbar(a).getTitle());
                    a.getOnBackPressedDispatcher().onBackPressed();
                });
                await(() -> listCount() == 5 && visible(R.id.inbox_filters));
                screen.onActivity(a -> assertFalse(a.isFinishing()));
            }
        }
    }
    @Test public void hiddenTabReturnsViaArrowBackMenuAndEmptyState() {
        try (ActivityScenario<SocialDemoActivity> hub = ActivityScenario.launch(SocialDemoActivity.class)) {
            graph();
            ConversationsTab[] tab = new ConversationsTab[1];
            boolean[] handled = {false};
            androidx.activity.OnBackPressedCallback fallback = new androidx.activity.OnBackPressedCallback(true) {
                @Override public void handleOnBackPressed() { handled[0] = true; }
            };
            hub.onActivity(a -> {
                android.widget.FrameLayout content = new android.widget.FrameLayout(a);
                com.example.androidmessageapp.core.ui.Ui.content(a, content);
                content.requestApplyInsets();
                a.getOnBackPressedDispatcher().addCallback(fallback);
                tab[0] = new ConversationsTab(a, SocialFeature.current(), content);
            });
            try {
                await(() -> listCount() == 5);
                hub.onActivity(a -> clickMenu(a, R.string.social_hidden));
                await(() -> listCount() == 1 && !visible(R.id.inbox_filters));
                onView(withContentDescription(R.string.social_back)).perform(click());
                await(() -> listCount() == 5 && visible(R.id.inbox_filters));
                hub.onActivity(a -> {
                    assertNull(toolbar(a).getNavigationIcon());
                    clickMenu(a, R.string.social_hidden);
                });
                await(() -> listCount() == 1);
                hub.onActivity(a -> {
                    // Switching tabs must not let a detached hidden inbox intercept Back.
                    ViewGroup container = (ViewGroup) tab[0].root().getParent();
                    tab[0].setActive(false);
                    container.removeView(tab[0].root());
                    a.getOnBackPressedDispatcher().onBackPressed();
                    fallback.remove();
                    assertTrue(handled[0]);
                    container.addView(tab[0].root());
                    tab[0].setActive(true);
                    assertNotNull(toolbar(a).getNavigationIcon());
                    // Reattaching the tab keeps the model, so the toolbar must reflect hidden mode.
                    ViewGroup parent = (ViewGroup) tab[0].root().getParent();
                    tab[0].close();
                    tab[0] = new ConversationsTab(a, SocialFeature.current(), parent);
                    assertNotNull(toolbar(a).getNavigationIcon());
                    assertEquals(a.getString(R.string.social_hidden), toolbar(a).getTitle());
                    a.getOnBackPressedDispatcher().onBackPressed();
                });
                await(() -> listCount() == 5 && visible(R.id.inbox_filters));
                hub.onActivity(a -> clickMenu(a, R.string.social_hidden));
                await(() -> listCount() == 1);
                hub.onActivity(a -> clickMenu(a, R.string.social_show_all));
                await(() -> listCount() == 5 && hasConversation(STRANGER));
                hub.onActivity(a -> clickMenu(a, R.string.social_hidden));
                await(() -> listCount() == 1);
                hub.onActivity(a -> {
                    ConversationsViewModel vm = new androidx.lifecycle.ViewModelProvider(a)
                            .get(ConversationsViewModel.class);
                    vm.preference(vm.items.getValue().get(0), "hidden", false);
                });
                await(() -> listCount() == 0 && visible(R.id.action)
                        && text(R.id.action).equals(current().getString(R.string.social_show_all)));
                onView(withText(R.string.social_show_all)).perform(click());
                await(() -> listCount() == 6 && visible(R.id.inbox_filters));
                hub.onActivity(a -> {
                    assertFalse(a.isFinishing());
                    assertNull(toolbar(a).getNavigationIcon());
                    assertEquals(a.getString(R.string.messy_brand_name), toolbar(a).getTitle());
                });
            } finally {
                hub.onActivity(a -> tab[0].close());
            }
        }
    }

    private static void clickMenu(Activity activity, int title) {
        android.view.Menu menu = toolbar(activity).getMenu();
        for (int i = 0; i < menu.size(); i++) {
            android.view.MenuItem item = menu.getItem(i);
            if (item.isVisible() && activity.getString(title).contentEquals(item.getTitle())) {
                assertTrue(menu.performIdentifierAction(item.getItemId(), 0));
                return;
            }
        }
        fail("Missing menu item " + activity.getString(title));
    }

    @Test public void memberSelectionAndCreateGroupSurviveRotation() throws Exception {
        try (ActivityScenario<SocialDemoActivity> hub = ActivityScenario.launch(SocialDemoActivity.class)) {
            graph();
            try (ActivityScenario<CreateGroupActivity> form = ActivityScenario.launch(CreateGroupActivity.class)) {
                form.onActivity(a -> {
                    ((EditText) a.findViewById(R.id.input)).setText("Nhóm kiểm thử trên điện thoại");
                    a.findViewById(R.id.add).performClick();
                });
                await(() -> peopleDialog() != null && dialogListCount() > 1); capture("people-bottom-sheet");
                main(() -> {
                    RecyclerView list = peopleDialog().requireDialog().findViewById(R.id.list);
                    list.findViewHolderForAdapterPosition(0).itemView.performClick();
                    list.findViewHolderForAdapterPosition(1).itemView.performClick();
                });
                capture("people-selected");
                main(() -> peopleDialog().requireDialog().findViewById(R.id.action).performClick());
                await(() -> peopleDialog() == null); capture("create-group");
                form.onActivity(a -> {
                    a.findViewById(R.id.input).requestFocus();
                    androidx.core.view.WindowCompat.getInsetsController(a.getWindow(), a.getWindow().getDecorView()).show(androidx.core.view.WindowInsetsCompat.Type.ime());
                });
                await(() -> {
                    Activity a = current(); androidx.core.view.WindowInsetsCompat insets = androidx.core.view.ViewCompat.getRootWindowInsets(a.getWindow().getDecorView());
                    return insets != null && insets.isVisible(androidx.core.view.WindowInsetsCompat.Type.ime());
                }); capture("create-group-keyboard");
                form.onActivity(a -> {
                    View button = a.findViewById(R.id.submit); int[] location = new int[2]; button.getLocationOnScreen(location);
                    androidx.core.view.WindowInsetsCompat insets = androidx.core.view.ViewCompat.getRootWindowInsets(a.getWindow().getDecorView());
                    assertTrue("Create button is covered by keyboard", location[1] + button.getHeight() <= a.getWindow().getDecorView().getHeight() - insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.ime()).bottom + 2);
                    androidx.core.view.WindowCompat.getInsetsController(a.getWindow(), a.getWindow().getDecorView()).hide(androidx.core.view.WindowInsetsCompat.Type.ime());
                });
                form.recreate(); form.onActivity(a -> {
                    assertEquals("Nhóm kiểm thử trên điện thoại", ((EditText) a.findViewById(R.id.input)).getText().toString());
                    assertEquals(2, ((ViewGroup) a.findViewById(R.id.options)).getChildCount());
                    a.findViewById(R.id.submit).performClick();
                });
                await(() -> current() instanceof SocialActivity && "Nhóm kiểm thử trên điện thoại".contentEquals(toolbar(current()).getTitle()) && listCount() == 3);
                capture("created-group-details"); main(() -> current().finish());
            }
        }
    }
    @Test public void pollCreationAndVoteUseRealScreenState() throws Exception {
        try (ActivityScenario<SocialDemoActivity> hub = ActivityScenario.launch(SocialDemoActivity.class)) {
            graph();
            try (ActivityScenario<SocialActivity> form = launch(Route.of(Route.Name.CreatePoll, GROUP))) {
                await(() -> current() != null && current().findViewById(R.id.submit).isEnabled());
                form.onActivity(a -> {
                    ViewGroup content = a.findViewById(android.R.id.content); SocialFormScreenBinding b = SocialFormScreenBinding.bind(content.getChildAt(0));
                    b.input.setText("Nhóm mình họp vào ngày nào?");
                    SocialOptionInputBinding.bind(b.options.getChildAt(0)).input.setText("Thứ bảy");
                    SocialOptionInputBinding.bind(b.options.getChildAt(1)).input.setText("Chủ nhật");
                });
                capture("create-poll"); form.recreate();
                form.onActivity(a -> a.findViewById(R.id.submit).performClick());
                await(() -> current() != null && text(R.id.question).equals("Nhóm mình họp vào ngày nào?") && listCount() == 2);
                capture("created-poll");
                main(() -> ((RecyclerView) current().findViewById(R.id.list)).findViewHolderForAdapterPosition(0).itemView.performClick());
                await(() -> {
                    RecyclerView list = current().findViewById(R.id.list);
                    return ((android.widget.CompoundButton) list.findViewHolderForAdapterPosition(0).itemView.findViewById(R.id.choice)).isChecked();
                }); capture("poll-voted"); main(() -> current().findViewById(R.id.close).performClick());
                onView(withText(R.string.social_confirm)).inRoot(isDialog()).perform(click());
                await(() -> current() != null && text(R.id.status).equals(current().getString(R.string.social_poll_closed)));
                capture("poll-closed-after-vote");
                main(() -> { RecyclerView list = current().findViewById(R.id.list); assertFalse(list.findViewHolderForAdapterPosition(0).itemView.isEnabled()); current().finish(); });
            }
        }
    }
    @Test public void minimizedCallReturnsToSameSessionAndRestoresInbox() throws Exception {
        android.app.Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation();
        String target = instrumentation.getTargetContext().getPackageName();
        instrumentation.getUiAutomation().grantRuntimePermission(target, android.Manifest.permission.RECORD_AUDIO);
        instrumentation.getUiAutomation().grantRuntimePermission(target, android.Manifest.permission.CAMERA);
        try (ActivityScenario<SocialDemoActivity> hub = ActivityScenario.launch(SocialDemoActivity.class)) {
            graph();
            hub.onActivity(a -> a.startActivity(SocialActivity.intent(a, Route.of(Route.Name.Conversations, null))));
            await(() -> current() instanceof SocialActivity && listCount() == 5);
            int[] initial = new int[2];
            main(() -> toolbar(current()).getLocationInWindow(initial));
            for (String mode : new String[]{"AUDIO", "VIDEO"}) {
                main(() -> current().startActivity(SocialActivity.intent(current(), new Route(Route.Name.StartCall, DIRECT, mode))));
                await(() -> visible(R.id.end) && SocialFeature.current().calls.call.getValue() != null
                        && "ACTIVE".equals(SocialFeature.current().calls.call.getValue().state));
                String id = SocialFeature.current().calls.call.getValue().id;
                main(() -> {
                    assertFalse(visible(R.id.call_banner));
                    current().finish();
                });
                await(() -> visible(R.id.call_banner) && listCount() == 5 && text(R.id.call_banner_time).contains(":")
                        && !text(R.id.call_banner_name).equals(current().getString(R.string.social_call_ongoing)));
                String[] elapsed = new String[1];
                main(() -> elapsed[0] = text(R.id.call_banner_time));
                await(() -> !elapsed[0].equals(text(R.id.call_banner_time)));
                capture("banner-" + mode);
                main(() -> {
                    View strip = current().findViewById(R.id.call_banner);
                    int[] point = new int[2];
                    toolbar(current()).getLocationInWindow(point);
                    assertTrue(point[1] >= strip.getBottom());
                    assertTrue(strip.performClick());
                });
                await(() -> visible(R.id.end) && id.equals(current().getIntent().getStringExtra("id")));
                main(() -> current().finish());
                await(() -> visible(R.id.call_banner));
                main(() -> SocialFeature.current().calls.end());
                await(() -> !visible(R.id.call_banner) && listCount() == 5);
                instrumentation.waitForIdleSync();
                main(() -> {
                    int[] point = new int[2];
                    toolbar(current()).getLocationInWindow(point);
                    assertArrayEquals(initial, point);
                });
            }
            main(() -> current().finish());
        }
    }

    @Test public void screenGalleryLightDarkAndLandscape() throws Exception {
        // Both outgoing call routes need media permissions on a clean emulator.
        android.app.Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation();
        String target = instrumentation.getTargetContext().getPackageName();
        instrumentation.getUiAutomation().grantRuntimePermission(target, android.Manifest.permission.RECORD_AUDIO);
        instrumentation.getUiAutomation().grantRuntimePermission(target, android.Manifest.permission.CAMERA);
        try (ActivityScenario<SocialDemoActivity> hub = ActivityScenario.launch(SocialDemoActivity.class)) {
            graph();
            for (int mode : new int[]{AppCompatDelegate.MODE_NIGHT_NO, AppCompatDelegate.MODE_NIGHT_YES}) {
                main(() -> AppCompatDelegate.setDefaultNightMode(mode)); SystemClock.sleep(300);
                String theme = mode == AppCompatDelegate.MODE_NIGHT_YES ? "dark-" : "light-";
                Route[] routes = {
                    Route.of(Route.Name.Conversations, null), Route.of(Route.Name.GroupDetails, GROUP),
                    Route.of(Route.Name.GroupDetails, "00000000-0000-4000-8000-000000000102"),
                    Route.of(Route.Name.GroupDetails, "00000000-0000-4000-8000-000000000103"),
                    Route.of(Route.Name.PollDetails, "00000000-0000-4000-8000-000000000200"),
                    Route.of(Route.Name.PollDetails, "00000000-0000-4000-8000-000000000210"),
                    Route.of(Route.Name.CallHistory, null), Route.of(Route.Name.PickConversation, UUID.randomUUID().toString()),
                    new Route(Route.Name.StartCall, DIRECT, "AUDIO"), new Route(Route.Name.StartCall, DIRECT, "VIDEO")
                };
                int index = 0;
                for (Route route : routes) {
                    // Keep the demo launcher alive. ActivityScenario adds CLEAR_TASK;
                    // using it repeatedly would turn this into a background-launch test.
                    hub.onActivity(a -> a.startActivity(SocialActivity.intent(a, route)));
                    try {
                        await(() -> current() instanceof SocialActivity);
                        if (route.name != Route.Name.StartCall) await(() -> listCount() > 0);
                        else {
                            // StartCall finishes when creation succeeds. Inspect the actual
                            // call screen after navigation, not the transient launcher.
                            await(() -> current() instanceof SocialActivity
                                    && Route.Name.Call.name().equals(current().getIntent().getStringExtra("route"))
                                    && visible(R.id.end) && !text(R.id.name).isEmpty()
                                    && SocialFeature.current().calls.call.getValue() != null
                                    && route.mode.equals(SocialFeature.current().calls.call.getValue().mode));
                        }
                        main(() -> {
                            Activity a = current();
                            if (route.name == Route.Name.StartCall) {
                                androidx.core.view.WindowInsetsControllerCompat bars = androidx.core.view.WindowCompat.getInsetsController(a.getWindow(), a.getWindow().getDecorView());
                                assertFalse("Call status icons must contrast with dark call background", bars.isAppearanceLightStatusBars());
                                assertFalse("Call navigation icons must contrast with dark call background", bars.isAppearanceLightNavigationBars());
                            } else assertEquals(Integer.valueOf(com.google.android.material.color.MaterialColors.getColor(toolbar(a), com.google.android.material.R.attr.colorOnSurface)), toolbar(a).getNavigationIconTint());
                        });
                        capture(theme + String.format(Locale.ROOT, "%02d-", index++) + route.name + (route.mode == null ? "" : "-" + route.mode));
                        if (route.name == Route.Name.StartCall) {
                            // Release the demo user's active call before starting the next mode.
                            main(() -> current().findViewById(R.id.end).performClick());
                            await(() -> SocialFeature.current().calls.call.getValue() != null
                                    && SocialFeature.current().calls.call.getValue().ended());
                        }
                        if (route.name == Route.Name.PollDetails && route.id.endsWith("200")) {
                            main(() -> current().setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE));
                            await(() -> current() != null && current().getResources().getConfiguration().orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE);
                            capture(theme + "poll-landscape");
                            main(() -> current().setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED));
                        }
                    } finally { main(() -> { Activity a = current(); if (a instanceof SocialActivity) a.finish(); }); }
                    await(() -> current() instanceof SocialDemoActivity);
                }
            }
        }
    }
    @Test public void longPollQuestionLeavesReachableOptionsInLandscape() throws Exception {
        String question = "Lịch họp và nội dung ôn tập của nhóm ".repeat(7).substring(0, 200);
        try (ActivityScenario<SocialDemoActivity> hub = ActivityScenario.launch(SocialDemoActivity.class)) {
            graph();
            try (ActivityScenario<SocialActivity> form = launch(Route.of(Route.Name.CreatePoll, GROUP))) {
                await(() -> current() != null && current().findViewById(R.id.submit).isEnabled());
                form.onActivity(a -> {
                    ViewGroup content = a.findViewById(android.R.id.content); SocialFormScreenBinding b = SocialFormScreenBinding.bind(content.getChildAt(0));
                    b.input.setText(question); SocialOptionInputBinding.bind(b.options.getChildAt(0)).input.setText("Thứ bảy");
                    SocialOptionInputBinding.bind(b.options.getChildAt(1)).input.setText("Chủ nhật"); b.submit.performClick();
                });
                await(() -> text(R.id.question).equals(question) && listCount() == 2);
                main(() -> current().setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE));
                await(() -> current() != null && current().getResources().getConfiguration().orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE);
                capture("poll-long-landscape");
                try {
                    main(() -> {
                        RecyclerView list = current().findViewById(R.id.list);
                        int minimum = (int) (48 * list.getResources().getDisplayMetrics().density);
                        assertTrue("Long question consumes the whole poll viewport", list.getHeight() >= minimum);
                        list.requestRectangleOnScreen(new android.graphics.Rect(0, 0, list.getWidth(), minimum), false);
                    });
                    capture("poll-long-options-reachable");
                    main(() -> {
                        RecyclerView list = current().findViewById(R.id.list); android.graphics.Rect visible = new android.graphics.Rect();
                        assertTrue(list.getGlobalVisibleRect(visible));
                        assertTrue("Poll options must be reachable by scrolling", visible.height() >= 48 * list.getResources().getDisplayMetrics().density);
                    });
                } finally { main(() -> { Activity a = current(); if (a != null) { a.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED); a.finish(); } }); }
            }
        }
    }
    @Test public void pickerReturnsOneSelectionAndOneCancel() throws Exception {
        try (ActivityScenario<SocialDemoActivity> hub = ActivityScenario.launch(SocialDemoActivity.class)) {
            graph(); List<String> results = new ArrayList<>();
            hub.onActivity(a -> SocialFeature.current().navigator.pickConversation(UUID.randomUUID().toString(), results::add));
            await(() -> current() instanceof SocialActivity && listCount() > 0);
            main(() -> ((RecyclerView) current().findViewById(R.id.list)).findViewHolderForAdapterPosition(0).itemView.performClick());
            await(() -> current() instanceof SocialDemoActivity && results.size() == 1);
            main(() -> assertNotNull(results.get(0)));
            hub.onActivity(a -> SocialFeature.current().navigator.pickConversation(UUID.randomUUID().toString(), results::add));
            await(() -> current() instanceof SocialActivity);
            main(() -> ((SocialActivity) current()).getOnBackPressedDispatcher().onBackPressed());
            await(() -> current() instanceof SocialDemoActivity && results.size() == 2);
            main(() -> { assertEquals(2, results.size()); assertNull(results.get(1)); });
        }
    }
    @Test public void incomingDemoCanRejectWithoutMediaConsent() throws Exception {
        try (ActivityScenario<SocialDemoActivity> hub = ActivityScenario.launch(SocialDemoActivity.class)) {
            graph(); hub.onActivity(a -> toolbar(a).getMenu().performIdentifierAction(4, 0));
            await(() -> current() instanceof SocialActivity && visible(R.id.accept)); capture("incoming-call-demo");
            main(() -> { assertFalse(SocialFeature.current().calls.hasConsent()); current().findViewById(R.id.reject).performClick(); });
            await(() -> SocialFeature.current().calls.call.getValue() != null && SocialFeature.current().calls.call.getValue().ended());
            capture("incoming-rejected");
            main(() -> { assertFalse(SocialFeature.current().calls.hasConsent()); assertEquals("DECLINED", SocialFeature.current().calls.call.getValue().endReason); current().finish(); });
        }
    }
    private ActivityScenario<SocialActivity> launch(Route route) {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        return ActivityScenario.launch(SocialActivity.intent(context, route));
    }
    private void graph() { await(() -> SocialFeature.current() != null && !SocialFeature.current().isClosed()); }
    private static void main(Runnable run) { InstrumentationRegistry.getInstrumentation().runOnMainSync(run); }
    private static Activity current() {
        for (Activity a : ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED))
            if (a instanceof SocialActivity || a instanceof SocialDemoActivity || a instanceof CreateGroupActivity) return a;
        return null;
    }
    private static MaterialToolbar toolbar(Activity a) { return a.findViewById(R.id.toolbar); }
    private static boolean visible(int id) { Activity a = current(); View v = a == null ? null : a.findViewById(id); return v != null && v.getVisibility() == View.VISIBLE; }
    private static String text(int id) { Activity a = current(); TextView v = a == null ? null : a.findViewById(id); return v == null ? "" : v.getText().toString(); }
    private static boolean hasConversation(String id) {
        RecyclerView list = current().findViewById(R.id.list);
        ConversationAdapter adapter = (ConversationAdapter) list.getAdapter();
        return adapter.getCurrentList().stream().anyMatch(row -> row.conversation.id.equals(id));
    }
    private static int listCount() {
        Activity a = current(); RecyclerView list = a == null ? null : a.findViewById(R.id.list);
        return list == null || list.getAdapter() == null ? -1 : list.getAdapter().getItemCount();
    }
    private static PeopleDialog peopleDialog() {
        Activity a = current();
        return a instanceof CreateGroupActivity ? (PeopleDialog) ((CreateGroupActivity) a).getSupportFragmentManager().findFragmentByTag("social_group_people") : null;
    }
    private static int dialogListCount() { PeopleDialog d = peopleDialog(); if (d == null || d.getDialog() == null) return -1; RecyclerView list = d.getDialog().findViewById(R.id.list); return list.getAdapter() == null ? -1 : list.getAdapter().getItemCount(); }
    private static void await(BooleanSupplier condition) {
        long deadline = SystemClock.elapsedRealtime() + 10000;
        while (SystemClock.elapsedRealtime() < deadline) {
            boolean[] done = {false}; main(() -> done[0] = condition.getAsBoolean());
            if (done[0]) return; SystemClock.sleep(50);
        }
        fail("Social UI condition did not complete within 10 seconds");
    }
    private static void capture(String name) throws Exception {
        await(() -> current() != null); InstrumentationRegistry.getInstrumentation().waitForIdleSync(); SystemClock.sleep(900);
        Bitmap bitmap = InstrumentationRegistry.getInstrumentation().getUiAutomation().takeScreenshot(); assertNotNull("Device screenshot", bitmap);
        File directory = new File(InstrumentationRegistry.getInstrumentation().getTargetContext().getExternalFilesDir(null), "social-device-qa");
        if (!directory.exists() && !directory.mkdirs()) throw new IOException("Screenshot directory");
        try (FileOutputStream output = new FileOutputStream(new File(directory, name + ".png"))) { bitmap.compress(Bitmap.CompressFormat.PNG, 100, output); }
        finally { bitmap.recycle(); }
    }
}
