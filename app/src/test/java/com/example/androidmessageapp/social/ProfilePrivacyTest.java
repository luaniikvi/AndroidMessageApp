package com.example.androidmessageapp.social;

import com.example.androidmessageapp.feature.identity.model.Person;
import com.example.androidmessageapp.data.social.model.UserPublic;
import static org.junit.Assert.*;
import static com.example.androidmessageapp.data.social.Json.object;
import java.util.*;
import java.time.Instant;
import org.json.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;

@RunWith(Parameterized.class)
public class ProfilePrivacyTest {
    private static final String USER = new UUID(0, 11).toString();
    private static final String PHOTO = new UUID(0, 12).toString();
    private static final String REQUEST = new UUID(0, 13).toString();
    @Parameterized.Parameters(name="{0}, visible={1}, blocked={2}")
    public static List<Object[]> cases() {
        List<Object[]> cases = new ArrayList<>();
        for (String source : new String[]{"friends", "incoming", "outgoing", "public"})
            for (Boolean visible : new Boolean[]{true, false, null})
                for (Boolean blocked : new Boolean[]{true, false, null})
                    cases.add(new Object[]{source, visible, blocked});
        return cases;
    }
    @Parameterized.Parameter(0) public String source;
    @Parameterized.Parameter(1) public Boolean visible;
    @Parameterized.Parameter(2) public Boolean blocked;

    @Test public void privacySurvivesParsingAndCaching() throws Exception {
        JSONObject user = object("id", USER, "displayName", "Nguyễn Hà", "username", "nguyen.ha",
                "bio", "Private bio", "avatarAttachmentId", PHOTO);
        // Older servers omit both flags.
        if (visible != null) user.put("profileVisible", visible);
        if (blocked != null) user.put("blocked", blocked);
        boolean show = !Boolean.FALSE.equals(visible) && !Boolean.TRUE.equals(blocked);
        String avatar = show ? PHOTO : null;
        String bio = show ? "Private bio" : null;
        if (source.equals("public")) {
            UserPublic result = new UserPublic(user);
            assertEquals(USER, result.id);
            assertEquals(avatar, result.avatarAttachmentId);
            assertEquals(bio, result.bio);
            assertEquals(Boolean.TRUE.equals(blocked), result.blocked);
            return;
        }
        boolean request = !source.equals("friends");
        JSONObject envelope = object("id", REQUEST, source.equals("incoming") ? "from" : "to", user);
        Person person = request ? new Person(envelope, source) : new Person(user, null);
        assertEquals(USER, person.id);
        assertEquals(request ? REQUEST : null, person.requestId);
        assertEquals(avatar, person.avatar);
        assertEquals(bio, person.bio);
        Person cached = new Person(person.user(), null);
        assertEquals(avatar, cached.avatar);
        assertEquals(bio, cached.bio);
        assertEquals("nguyen.ha", cached.username);
    }
}
