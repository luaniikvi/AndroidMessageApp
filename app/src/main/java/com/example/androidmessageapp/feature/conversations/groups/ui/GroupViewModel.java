package com.example.androidmessageapp.feature.conversations.groups.ui;

import androidx.lifecycle.MutableLiveData;
import com.example.androidmessageapp.core.contracts.*;
import com.example.androidmessageapp.feature.conversations.groups.data.GroupRepository;
import com.example.androidmessageapp.feature.conversations.data.ConversationRepository;
import com.example.androidmessageapp.data.social.*;
import com.example.androidmessageapp.data.social.model.*;
import com.example.androidmessageapp.core.ui.SocialViewModel;
import java.util.*;

public final class GroupViewModel extends SocialViewModel {
    public final MutableLiveData<Conversation> group = new MutableLiveData<>();
    public final MutableLiveData<List<Member>> members = new MutableLiveData<>(Collections.emptyList());
    public final MutableLiveData<Boolean> accessLost = new MutableLiveData<>(false);
    private final String id, actorId;
    private final GroupRepository repository;
    private final ConversationRepository conversations;
    private String cursor;
    private boolean more;
    public GroupViewModel(String id, String actorId, GroupRepository repository, ConversationRepository conversations, SocialEvents events) {
        this.id = id; this.actorId = actorId; this.repository = repository; this.conversations = conversations;
        keep("room", events.watch(id));
        observe("roomFailure", events.roomFailures, failure -> {
            if (failure != null && id.equals(failure.conversationId)) { onFailure(failure.error); error.setValue(failure.error); }
        });
        observe("events", events.changes(), e -> {
            if (e == null) return;
            String type = e.optString("type");
            if (!"membership.changed".equals(type) && !"conversation.updated".equals(type)) return;
            org.json.JSONObject data = e.optJSONObject("data");
            if (data == null || !id.equals(data.optString("conversationId"))) return;
            if ("membership.changed".equals(type) && actorId.equals(data.optString("userId")) && "REMOVED".equals(data.optString("action"))) revoke();
            else refresh();
        });
        reconnect(events, this::refresh); refresh();
    }
    public void refresh() {
        if (Boolean.TRUE.equals(accessLost.getValue())) return;
        loading.setValue(true); error.setValue(null);
        this.<Conversation>read("group", cb -> conversations.get(id, cb), c -> {
            if (!"GROUP".equals(c.type)) { revoke(); return; }
            group.setValue(c); cursor = null; more = true; loadMembers(true);
        });
    }
    public void more() { if (more && !Boolean.TRUE.equals(loading.getValue())) loadMembers(false); }
    boolean allMembersLoaded() { return !more && !Boolean.TRUE.equals(loading.getValue()) && error.getValue() == null; }
    private void loadMembers(boolean replace) {
        loading.setValue(true); String requested = cursor;
        this.<Page<Member>>read("members", cb -> repository.members(id, requested, cb), page -> {
            LinkedHashMap<String, Member> next = new LinkedHashMap<>();
            if (!replace) for (Member m : members.getValue()) next.put(m.user.id, m);
            for (Member m : page.items) next.put(m.user.id, m);
            members.setValue(Collections.unmodifiableList(new ArrayList<>(next.values())));
            cursor = page.nextCursor; more = cursor != null && !cursor.equals(requested); loading.setValue(false);
        });
    }
    public void rename(String name) {
        com.example.androidmessageapp.data.social.rules.InputRules.text(name, Integer.MAX_VALUE, "name");
        if (canManage()) this.<Conversation>write(cb -> repository.update(id, Json.object("name", name.trim()), cb), c -> group.setValue(c));
    }
    public void avatar(String attachmentId) { if (canManage()) this.<Conversation>write(cb -> repository.update(id, Json.object("avatarAttachmentId", attachmentId), cb), c -> group.setValue(c)); }
    public void uploadAvatar(AttachmentGateway attachments, android.net.Uri uri) {
        if (canManage()) this.<String>write(cb -> attachments.uploadGroupAvatar(uri, id, cb), this::avatar);
    }
    public boolean canManage() { return group.getValue() != null && Roles.manage(group.getValue().myRole); }
    public void add(List<String> ids) {
        if (canManage()) this.<Void>write(cb -> repository.add(id, ids, cb), unused -> refresh());
    }
    public void remove(Member target) {
        Conversation c = group.getValue();
        if (c != null && Roles.remove(c.myRole, actorId, target)) this.<Void>write(cb -> repository.remove(id, target.user.id, cb), unused -> refresh());
    }
    public void role(Member target) {
        Conversation c = group.getValue();
        if (c != null && "OWNER".equals(c.myRole) && !actorId.equals(target.user.id) && !"OWNER".equals(target.role))
            this.<Member>write(cb -> repository.role(id, target.user.id, "ADMIN".equals(target.role) ? "MEMBER" : "ADMIN", cb), member -> refresh());
    }
    public void transfer(Member target) {
        if (group.getValue() != null && "OWNER".equals(group.getValue().myRole) && !actorId.equals(target.user.id))
            this.<Void>write(cb -> repository.transfer(id, target.user.id, cb), unused -> refresh());
    }
    public void leave() { this.<Void>write(cb -> repository.leave(id, cb), unused -> revoke()); }
    private void revoke() { cancel("group"); cancel("members"); cancel("write"); cancel("room"); group.setValue(null); members.setValue(Collections.emptyList()); loading.setValue(false); accessLost.setValue(true); }
    @Override protected void onFailure(ApiError e) { if (e.accessLost()) revoke(); else if (e.code.equals("ROLE_REQUIRED")) refresh(); }
}
