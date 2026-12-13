package com.example.androidmessageapp.feature.social.model;

/** UI affordances only. The server must re-authorize every mutation. */
public final class Roles {
    private Roles() { }
    public static boolean valid(String role) { return "OWNER".equals(role) || "ADMIN".equals(role) || "MEMBER".equals(role); }
    public static boolean manage(String role) { return "OWNER".equals(role) || "ADMIN".equals(role); }
    public static boolean remove(String actorRole, String actorId, Member target) {
        if (actorId.equals(target.user.id) || "OWNER".equals(target.role)) return false;
        return "OWNER".equals(actorRole) || ("ADMIN".equals(actorRole) && "MEMBER".equals(target.role));
    }
    public static boolean closePoll(String role, String actorId, String creatorId) { return manage(role) || actorId.equals(creatorId); }
}
