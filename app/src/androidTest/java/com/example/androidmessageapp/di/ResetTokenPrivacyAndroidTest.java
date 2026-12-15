package com.example.androidmessageapp.di;

import android.os.Bundle;
import android.view.View;
import android.widget.EditText;
import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;
import com.example.androidmessageapp.core.contracts.Route;
import com.example.androidmessageapp.feature.identity.ui.IdentityFragment;
import com.example.androidmessageapp.feature.identity.IdentityRoute;
import com.example.androidmessageapp.feature.identity.IdentityRouteActivity;
import org.junit.Test;
import static org.junit.Assert.*;

public class ResetTokenPrivacyAndroidTest {
    @Test public void resetTokenIsExcludedFromSavedStateAndRecreation() {
        android.content.Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        try (ActivityScenario<IdentityRouteActivity> scenario = ActivityScenario.launch(
                IdentityRoute.intent(context, Route.of(Route.Name.Auth, null)))) {
            scenario.onActivity(activity -> {
                IdentityFragment fragment = IdentityFragment.create("confirm-reset", null);
                activity.getSupportFragmentManager().beginTransaction().replace(
                        com.example.androidmessageapp.R.id.identity_route_content, fragment).commitNow();
                EditText token = fragment.requireView().findViewById(com.example.androidmessageapp.R.id.input0);
                assertFalse(token.isSaveEnabled());
                assertTrue("Reset token must not advertise autofill hints",
                        token.getAutofillHints() == null || token.getAutofillHints().length == 0);
                assertEquals(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS, token.getImportantForAutofill());
                token.setText("test-only-reset-secret");
                Bundle saved = new Bundle();
                fragment.onSaveInstanceState(saved);
                assertFalse(saved.containsKey("input0"));
            });
            scenario.recreate();
            scenario.onActivity(activity -> {
                androidx.fragment.app.Fragment fragment = activity.getSupportFragmentManager()
                        .findFragmentById(com.example.androidmessageapp.R.id.identity_route_content);
                assertNotNull(fragment);
                assertEquals("confirm-reset", fragment.requireArguments().getString("screen"));
                EditText token = fragment.requireView().findViewById(com.example.androidmessageapp.R.id.input0);
                assertNotNull(token);
                assertEquals("", token.getText().toString());
            });
        }
    }
}
