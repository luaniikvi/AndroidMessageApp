package com.example.androidmessageapp.feature.calls.ui;

import static org.junit.Assert.*;
import java.util.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;

@RunWith(Parameterized.class)
public class MediaPermissionMatrixTest {
    @Parameterized.Parameters(name="live audio={0}, camera={1}, result audio={2}, camera={3}")
    public static List<Object[]> cases() {
        List<Object[]> rows = new ArrayList<>();
        Boolean[] result = {null, true, false};
        for (boolean mic : new boolean[]{true, false}) for (boolean cam : new boolean[]{true, false})
            for (Boolean audio : result) for (Boolean video : result)
                rows.add(new Object[]{mic, cam, audio, video});
        return rows;
    }
    @Parameterized.Parameter(0) public boolean mic;
    @Parameterized.Parameter(1) public boolean cam;
    @Parameterized.Parameter(2) public Boolean audio;
    @Parameterized.Parameter(3) public Boolean video;
    @Test public void explicitGrantOrDenialWinsOverStalePlatformState() {
        Map<String, Boolean> live = Map.of("mic", mic, "cam", cam);
        Map<String, Boolean> callback = new HashMap<>();
        if (audio != null) callback.put("mic", audio);
        if (video != null) callback.put("cam", video);
        boolean voiceAllowed = callback.getOrDefault("mic", mic);
        boolean videoAllowed = voiceAllowed && callback.getOrDefault("cam", cam);
        assertEquals(voiceAllowed, CallPermissionRules.granted(List.of("mic"), callback, live));
        assertEquals(videoAllowed, CallPermissionRules.granted(List.of("mic", "cam"), callback, live));
    }
}
