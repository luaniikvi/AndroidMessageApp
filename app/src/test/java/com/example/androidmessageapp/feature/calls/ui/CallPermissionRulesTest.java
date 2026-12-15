package com.example.androidmessageapp.feature.calls.ui;

import org.junit.Test;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import static org.junit.Assert.*;

public class CallPermissionRulesTest {
    private static final String AUDIO = "android.permission.RECORD_AUDIO";
    private static final String CAMERA = "android.permission.CAMERA";
    private final List<String> audioOnly = Collections.singletonList(AUDIO);
    private final List<String> video = Arrays.asList(AUDIO, CAMERA);

    private static Map<String, Boolean> of(String key, boolean value) {
        Map<String, Boolean> map = new HashMap<>();
        map.put(key, value);
        return map;
    }

    /** The reported bug: the result says granted while the live check is still the old value. */
    @Test public void freshGrantWinsOverStaleLiveCheck() {
        assertTrue(CallPermissionRules.granted(audioOnly, of(AUDIO, true), of(AUDIO, false)));
        assertTrue(CallPermissionRules.granted(video,
                two(true, true), two(false, false)));
    }

    @Test public void revokedGrantWinsOverStaleLiveCheck() {
        assertFalse(CallPermissionRules.granted(audioOnly, of(AUDIO, false), of(AUDIO, true)));
        assertFalse(CallPermissionRules.granted(video, two(false, true), two(true, true)));
    }

    @Test public void unreportedPermissionFallsBackToLiveCheck() {
        Map<String, Boolean> live = two(true, true);
        assertTrue(CallPermissionRules.granted(video, of(AUDIO, true), live));
        assertFalse(CallPermissionRules.granted(video, of(AUDIO, true), two(true, false)));
    }

    @Test public void withoutResultTheLiveCheckDecides() {
        assertTrue(CallPermissionRules.granted(audioOnly, null, of(AUDIO, true)));
        assertFalse(CallPermissionRules.granted(audioOnly, null, of(AUDIO, false)));
        assertFalse(CallPermissionRules.granted(audioOnly, null, new HashMap<>()));
    }

    @Test public void audioOnlyCallDoesNotRequireCamera() {
        Map<String, Boolean> live = two(true, false);
        assertTrue(CallPermissionRules.granted(audioOnly, null, live));
        assertFalse(CallPermissionRules.granted(video, null, live));
    }

    @Test public void missingInputsDenyInsteadOfAllowing() {
        assertFalse(CallPermissionRules.granted(null, null, of(AUDIO, true)));
        assertFalse(CallPermissionRules.granted(audioOnly, of(AUDIO, true), null));
        assertFalse(CallPermissionRules.granted(Collections.emptyList(), null, new HashMap<>()));
    }

    private static Map<String, Boolean> two(boolean audio, boolean camera) {
        Map<String, Boolean> map = new HashMap<>();
        map.put(AUDIO, audio);
        map.put(CAMERA, camera);
        return map;
    }
}
