package com.example.member3.demo.identity;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.json.JSONObject;
import static org.junit.Assert.*;
import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.action.ViewActions.*;
import static androidx.test.espresso.assertion.ViewAssertions.*;
import static androidx.test.espresso.matcher.ViewMatchers.*;
import com.example.member3.network.*;
import com.example.member3.identity.R;

@RunWith(AndroidJUnit4.class)
public class IdentitySmokeTest {
 private void bringToFront() throws Exception {
  String component = "com.example.androidmessageapp.demo.identity/com.example.member3.demo.identity.IdentityActivity";
  android.os.ParcelFileDescriptor command = InstrumentationRegistry.getInstrumentation().getUiAutomation()
    .executeShellCommand("am start -W -f 0x10020000 -n " + component);
  try (java.io.InputStream result = new android.os.ParcelFileDescriptor.AutoCloseInputStream(command)) {
   byte[] buffer = new byte[1024];
   while (result.read(buffer) != -1) { /* Drain shell completion before Espresso uses the window. */ }
  }
 }
 @Test public void keystoreRestoreAndLogoutRejectStaleWrites() throws Exception {
  android.content.Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
  SessionStore sessions = new SessionStore(context); sessions.clear();
  String payload = new JSONObject().put("sub", "11111111-1111-4111-8111-111111111111")
   .put("sid", "22222222-2222-4222-8222-222222222222").toString();
  String accessToken = "header." + java.util.Base64.getUrlEncoder().withoutPadding()
   .encodeToString(payload.getBytes(java.nio.charset.StandardCharsets.UTF_8)) + ".test-signature";
  JSONObject session = new JSONObject().put("user", new JSONObject().put("id", "11111111-1111-4111-8111-111111111111"))
   .put("accessToken", accessToken).put("refreshToken", "test-refresh")
   .put("accessExpiresAt", "2099-01-01T00:00:00Z").put("refreshExpiresAt", "2099-02-01T00:00:00Z");
  sessions.save(session);
  String cipher = context.getSharedPreferences("member3_session",0).getString("cipher", "");
  assertFalse(cipher.contains(accessToken));
  SessionStore restored = new SessionStore(context); restored.restore(); assertEquals(accessToken,restored.token()); assertEquals("22222222-2222-4222-8222-222222222222",restored.sessionId());
  long generation = restored.generation(); restored.clear(); assertFalse(restored.replace(generation,session)); assertNull(restored.token());
 }
 @Test public void rejectsCleartextTransport() {
  try { new HttpApi("http://localhost/api/v1/", new SessionStore(InstrumentationRegistry.getInstrumentation().getTargetContext())); fail(); }
  catch (IllegalArgumentException expected) { assertNotNull(expected); }
 }
 @Test public void invalidLoginAndRotationPreserveEmail() throws Exception {
  IdentityApplication app = (IdentityApplication)InstrumentationRegistry.getInstrumentation().getTargetContext().getApplicationContext();
  app.sessions.clear();
  app.api = new HttpApi("https://127.0.0.1:1/api/v1/",app.sessions);
  try (ActivityScenario<IdentityActivity> scenario = ActivityScenario.launch(IdentityActivity.class)) {
   bringToFront();
   onView(withId(R.id.input0)).perform(typeText("invalid"),closeSoftKeyboard());
   onView(withId(R.id.primary)).perform(click());
   onView(withText(R.string.id_invalid)).check(matches(isDisplayed()));
   scenario.recreate();
   bringToFront();
   onView(withId(R.id.input0)).check(matches(withText("invalid")));
  } finally { app.api.close(); app.api=null; }
 }
 @Test public void unreachableServerKeepsEnteredEmail() throws Exception {
  IdentityApplication app = (IdentityApplication)InstrumentationRegistry.getInstrumentation().getTargetContext().getApplicationContext();
  app.sessions.clear(); app.api = new HttpApi("https://127.0.0.1:1/api/v1/",app.sessions);
  try (ActivityScenario<IdentityActivity> scenario = ActivityScenario.launch(IdentityActivity.class)) {
   bringToFront();
   onView(withId(R.id.input0)).perform(typeText("student@school.edu"));
   onView(withId(R.id.input1)).perform(typeText("test-password"),closeSoftKeyboard());
   onView(withId(R.id.primary)).perform(click());
   long deadline = android.os.SystemClock.elapsedRealtime()+18000;
   boolean[] done = {false};
   while(!done[0] && android.os.SystemClock.elapsedRealtime()<deadline) {
    scenario.onActivity(activity -> done[0] = activity.findViewById(R.id.retry).getVisibility()==android.view.View.VISIBLE);
    if(!done[0]) android.os.SystemClock.sleep(100);
   }
   assertTrue(done[0]);
   onView(withId(R.id.input0)).check(matches(withText("student@school.edu")));
   onView(withText(R.string.id_offline)).check(matches(isDisplayed()));
  } finally { app.api.close(); app.api=null; }
 }
}
