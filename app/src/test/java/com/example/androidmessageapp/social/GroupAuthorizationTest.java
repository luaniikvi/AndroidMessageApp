package com.example.androidmessageapp.social;

import com.example.androidmessageapp.data.social.model.Member;
import com.example.androidmessageapp.data.social.model.Roles;
import static org.junit.Assert.*;
import static com.example.androidmessageapp.data.social.Json.object;
import java.util.*;
import java.time.Instant;
import org.json.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;

@RunWith(Parameterized.class)
public class GroupAuthorizationTest {
    private static final String SELF = new UUID(0, 10).toString(), OTHER = new UUID(0, 20).toString();
    @Parameterized.Parameters(name="actor={0}, target={1}, self={2}")
    public static List<Object[]> cases() {
        List<Object[]> cases = new ArrayList<>();
        for (String actor : new String[]{"OWNER", "ADMIN", "MEMBER", null, "UNKNOWN"})
            for (String target : new String[]{"OWNER", "ADMIN", "MEMBER"}) {
                cases.add(new Object[]{actor, target, false});
                if (target.equals(actor)) cases.add(new Object[]{actor, target, true});
            }
        return cases;
    }
    @Parameterized.Parameter(0) public String actor;
    @Parameterized.Parameter(1) public String target;
    @Parameterized.Parameter(2) public boolean self;
    @Test public void removalFollowsRoleHierarchyAndNeverTargetsSelf() throws Exception {
        Member member = new Member(object("role", target, "joinedAt", Instant.EPOCH.toString(), "user",
                object("id", self ? SELF : OTHER, "displayName", "Hà", "bio", null, "avatarAttachmentId", null)));
        Set<String> allowed = Set.of("OWNER:MEMBER", "OWNER:ADMIN", "ADMIN:MEMBER");
        assertEquals(!self && allowed.contains(actor + ":" + target), Roles.remove(actor, SELF, member));
    }
}
