package com.example.androidmessageapp.feature.identity.ui;

import com.example.androidmessageapp.feature.identity.AvatarHost;
import com.example.androidmessageapp.feature.identity.IdentityHost;
import com.example.androidmessageapp.feature.identity.data.IdentityRepository;
import com.example.androidmessageapp.feature.identity.model.Person;
import com.example.androidmessageapp.feature.identity.model.Validation;
import com.example.androidmessageapp.R;
import android.animation.ValueAnimator;
import android.net.Uri;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.LinearLayout;
import android.view.inputmethod.InputMethodManager;
import com.example.androidmessageapp.data.local.AppDatabase;
import static com.example.androidmessageapp.feature.identity.data.PeopleCache.*;
import android.widget.TextView;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.lifecycle.ViewModelStoreOwner;
import androidx.recyclerview.widget.LinearLayoutManager;
import com.example.androidmessageapp.databinding.IdLoginFormBinding;
import com.example.androidmessageapp.databinding.IdLoginScreenBinding;
import com.example.androidmessageapp.databinding.IdScreenBinding;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import java.util.Arrays;
import java.util.Iterator;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

public final class IdentityFragment
extends Fragment {
    static final String ARG_EMBEDDED = "identity.embedded";
    private IdScreenBinding b;
    private IdLoginFormBinding login;
    private IdentityViewModel vm;
    private AvatarViewModel avatars;
    private IdentityHost host;
    private PeopleAdapter adapter;
    private String screen;
    private String target;
    private static final List<String> TABS = Arrays.asList(FRIENDS, "users", INCOMING);
    private String kind;
    private String query = "";
    private boolean filled;
    private boolean logoShown;
    private List<Person> rendered;
    private final String[] retainedInputs = new String[4];
    private boolean retainedPrivacy;
    private boolean retainedActivity;
    private boolean retainedStrangerMessages = true, retainedStrangerCalls = true;
    private boolean submittingAfterPermission;
    private final ActivityResultLauncher<String[]> signInPermissions = registerForActivityResult(
            new ActivityResultContracts.RequestMultiplePermissions(), result -> {
                if (getView() == null) return;
                boolean submit = submittingAfterPermission;
                submittingAfterPermission = false;
                if (!SignInPermissions.granted(requireContext())) showPermissionPrompt();
                else if (submit) submit();
            });
    private final ActivityResultLauncher<String[]> avatarPicker = this.registerForActivityResult(new ActivityResultContracts.OpenDocument(), uri -> {
        if (uri == null) {
            return;
        }
        if (this.host instanceof AvatarHost && this.vm != null) {
            this.vm.upload((AvatarHost)this.host, (Uri)uri);
        }
    });

    public static IdentityFragment create(String screen, String userId) {
        IdentityFragment f = new IdentityFragment();
        Bundle args = new Bundle();
        args.putString("screen", screen);
        args.putString("userId", userId);
        f.setArguments(args);
        return f;
    }

    /**
     * Same screen inside a tab. The glass bar already owns top-level navigation, so the toolbar
     * drops its back arrow and the host decides what "back" means for the embedded flow.
     */
    public static IdentityFragment embeddedPeopleSearch() {
        IdentityFragment fragment = embedded(FRIENDS, null);
        fragment.requireArguments().putBoolean("showSearch", true);
        return fragment;
    }

    public static IdentityFragment embedded(String screen, String userId) {
        IdentityFragment f = create(screen, userId);
        f.getArguments().putBoolean(ARG_EMBEDDED, true);
        return f;
    }

    private boolean isEmbedded() {
        return getArguments() != null && getArguments().getBoolean(ARG_EMBEDDED, false);
    }

    public View onCreateView(LayoutInflater inflater, ViewGroup container, Bundle state) {
        screen = requireArguments().getString("screen", "login");
        if ("login".equals(screen)) {
            IdLoginScreenBinding page = IdLoginScreenBinding.inflate(inflater, container, false);
            login = page.loginForm;
            return page.getRoot();
        }
        this.b = IdScreenBinding.inflate(inflater, container, false);
        return this.b.getRoot();
    }

    public void onViewCreated(View view, Bundle saved) {
        int i;
        this.host = (IdentityHost)this.requireActivity();
        this.target = this.requireArguments().getString("userId");
        this.vm = (IdentityViewModel)new ViewModelProvider((ViewModelStoreOwner)this).get(IdentityViewModel.class);
        this.vm.attach(this.host, AppDatabase.getInstance(requireContext()));
        if (kind == null) {
            String initial = requireArguments().getBoolean("showSearch") ? "users" : screen;
            kind = saved == null ? initial : saved.getString("kind", initial);
        }
        if (login != null) {
            if (saved == null && !logoShown && ValueAnimator.areAnimatorsEnabled()) {
                View mark = view.findViewById(R.id.brandMark);
                mark.setScaleX(0.94f);
                mark.setScaleY(0.94f);
                mark.setAlpha(0.55f);
                mark.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(180L).start();
                View plane = view.findViewById(R.id.login_plane);
                float density = getResources().getDisplayMetrics().density;
                plane.setTranslationX(-16f * density);
                plane.setTranslationY(9f * density);
                plane.setRotation(12f);
                plane.setAlpha(0f);
                plane.animate().translationX(0f).translationY(0f).rotation(0f).alpha(1f)
                        .setDuration(650L).setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
            }
            logoShown = true;
            login.primary.setOnClickListener(v -> submit());
            login.forgot.setOnClickListener(v -> open("reset", null));
            login.register.setOnClickListener(v -> open("register", null));
            login.input1.setOnEditorActionListener((input, action, event) -> {
                if (action != EditorInfo.IME_ACTION_DONE) return false;
                if (login.primary.isEnabled()) login.primary.performClick();
                return true;
            });
        } else {
            setupIdentityScreen();
        }
        if (!isList()) bindKeyboardAndErrors();
        retry().setOnClickListener(v -> {
            IdentityViewModel.State current = vm.state().getValue();
            if (current != null && current.loading) return;
        if (("login".equals(screen) || "register".equals(screen)) && !SignInPermissions.granted(requireContext())) {
            String[] missing = SignInPermissions.missing(requireContext());
            if (missing.length == 0) showPermissionPrompt();
            else if (!submittingAfterPermission) {
                submittingAfterPermission = true;
                signInPermissions.launch(missing);
            }
            return;
        }
            if (!isCredentialScreen() && current != null && current.error != null && current.error.status == 401) {
                this.open("login", null);
            } else if (Arrays.asList("login", "register", "reset", "confirm-reset", "password").contains(this.screen)) {
                this.submit();
            } else if (isList()) {
                vm.retry();
            } else {
                this.load();
            }
        });

        if (saved != null) {
            submittingAfterPermission = saved.getBoolean("submittingAfterPermission");
            for (i = 0; i < inputCount(); ++i) {
                String value = saved.getString("input" + i);
                if (value == null) continue;
                if (this.secret(i)) continue;
                this.input(i).setText((CharSequence)value);
            }
            this.filled = saved.getBoolean("filled");
            this.query = saved.getString("query", "");
        }
        for (int field = 0; field < inputCount(); field++) {
            if (retainedInputs[field] != null) input(field).setText(retainedInputs[field]);
        }
        if (b != null && saved != null) {
            b.privacy.setChecked(saved.getBoolean("privacy"));
            b.activity.setChecked(saved.getBoolean("activity"));
            b.strangerMessages.setChecked(saved.getBoolean("strangerMessages", true));
            b.strangerCalls.setChecked(saved.getBoolean("strangerCalls", true));
        } else if (b != null && filled) {
            b.privacy.setChecked(retainedPrivacy);
            b.activity.setChecked(retainedActivity);
            b.strangerMessages.setChecked(retainedStrangerMessages);
            b.strangerCalls.setChecked(retainedStrangerCalls);
        }
        this.vm.state().observe(this.getViewLifecycleOwner(), this::render);
        IdentityViewModel.State current = vm.state().getValue();
        if (!current.loading && (current.data == null || (isList() && saved == null) || screen.equals("profile"))) {
            load();
        }
    }

    @Override public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (!hidden && b != null && FRIENDS.equals(screen) && !vm.writing() && !vm.state().getValue().loading) {
            load();
        }
    }

    @Override public void onResume() {
        super.onResume();
        if (!"login".equals(screen)) return;
        String[] missing = SignInPermissions.firstRequest(requireContext());
        if (missing.length > 0) signInPermissions.launch(missing);
    }

    private void setupIdentityScreen() {
        this.avatars = (AvatarViewModel)new ViewModelProvider((ViewModelStoreOwner)this).get(AvatarViewModel.class);
        this.avatars.image().observe(this.getViewLifecycleOwner(), bitmap -> {
            this.b.avatar.setImageBitmap(bitmap);
            this.b.avatar.setVisibility(bitmap == null ? View.GONE : View.VISIBLE);
        });
        boolean auth = Arrays.asList("register", "reset", "confirm-reset", "password").contains(screen);
        b.brandPanel.setVisibility(auth ? View.VISIBLE : View.GONE);
        this.b.toolbar.setTitle(this.title());
        if (isEmbedded() && FRIENDS.equals(screen)) {
            // The tab host owns the back stack; a second arrow would duplicate the glass bar.
            this.b.toolbar.setNavigationIcon(null);
        } else {
            this.b.toolbar.setNavigationIcon(R.drawable.id_back);
            this.b.toolbar.setNavigationContentDescription(R.string.id_back);
            this.b.toolbar.setNavigationOnClickListener(v -> this.requireActivity().getOnBackPressedDispatcher().onBackPressed());
        }
        for (int i = 0; i < 4; ++i) {
            this.field(i).setVisibility(View.GONE);
        }
        this.b.privacy.setVisibility(View.GONE);
        this.b.activity.setVisibility(View.GONE);
        this.b.primary.setVisibility(View.GONE);
        this.b.intro.setVisibility(View.GONE);
        this.b.detail.setVisibility(View.GONE);
        if (isEmbedded()) com.example.androidmessageapp.navigation.ShellActivity.addOverlayClearance(
                isList() ? b.list : b.formScroll);
        if (this.isList()) {
            this.setupList();
        } else {
            this.setupForm();
        }
    }

    private boolean isCredentialScreen() {
        return Arrays.asList("login", "register", "reset", "confirm-reset").contains(screen);
    }

    private void bindKeyboardAndErrors() {
        int last = -1;
        // Registration is laid out as display name, email, password.
        int[] order = login != null ? new int[]{0, 1} : new int[]{2, 0, 1, 3};
        for (int index : order) {
            TextInputLayout box = field(index);
            if (box.getVisibility() != View.VISIBLE) continue;
            TextInputEditText edit = input(index);
            edit.setImeOptions(EditorInfo.IME_ACTION_NEXT | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
            edit.addTextChangedListener(new android.text.TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
                @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                    if (box.getError() != null) box.setError(null);
                }
                @Override public void afterTextChanged(android.text.Editable s) { }
            });
            last = index;
        }
        if (last < 0 || "self".equals(screen)) return;
        int action = "users".equals(screen) ? EditorInfo.IME_ACTION_SEARCH : EditorInfo.IME_ACTION_DONE;
        input(last).setImeOptions(action | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        if (login != null) return;
        input(last).setOnEditorActionListener((v, code, event) -> {
            if (code != action) return false;
            if (b != null && b.primary.isEnabled()) b.primary.performClick();
            return true;
        });
    }

    private int inputCount() {
        return login == null ? retainedInputs.length : 2;
    }

    private TextView status() {
        return login == null ? b.status : login.status;
    }

    private MaterialButton retry() {
        return login == null ? b.retry : login.retry;
    }

    private int title() {
        switch (this.screen) {
            case "register": {
                return R.string.id_register;
            }
            case "reset": {
                return R.string.id_reset;
            }
            case "confirm-reset": {
                return R.string.id_confirm_reset;
            }
            case "self": {
                return R.string.id_self;
            }
            case "profile": {
                return R.string.id_profile;
            }
            case "privacy": {
                return R.string.id_privacy;
            }
            case "password": {
                return R.string.id_password_change;
            }
            case "friends": {
                return R.string.id_friends;
            }
            case "blocks": {
                return R.string.id_blocks;
            }
            case "requests:incoming": {
                return R.string.id_incoming;
            }
            case "requests:outgoing": {
                return R.string.id_outgoing;
            }
            case "users": {
                return R.string.id_friends;
            }
        }
        return R.string.id_login;
    }

    private boolean isList() {
        return Arrays.asList("users", "friends", "blocks", "requests:incoming", "requests:outgoing").contains(this.screen);
    }

    private TextInputLayout field(int i) {
        if (login != null) return i == 0 ? login.field0 : login.field1;
        return (new TextInputLayout[]{this.b.field0, this.b.field1, this.b.field2, this.b.field3})[i];
    }

    private TextInputEditText input(int i) {
        if (login != null) return i == 0 ? login.input0 : login.input1;
        return (new TextInputEditText[]{this.b.input0, this.b.input1, this.b.input2, this.b.input3})[i];
    }

    private void show(int i, int label, boolean password) {
        this.field(i).setVisibility(View.VISIBLE);
        this.field(i).setHint((CharSequence)this.getString(label));
        this.input(i).setInputType(password ? 129 : 1 | (label == R.string.id_email ? 32 : 16384));
        if (password) {
            this.field(i).setEndIconMode(TextInputLayout.END_ICON_PASSWORD_TOGGLE);
            this.field(i).setEndIconDrawable(com.example.androidmessageapp.R.drawable.messy_ic_eye);
            this.input(i).setAutofillHints(new String[]{"password"});
        } else {
            this.input(i).setAutofillHints(new String[]{label == R.string.id_email ? "emailAddress" : "name"});
        }
    }

    private void showSecret(int i, int label) {
        this.field(i).setVisibility(View.VISIBLE);
        this.field(i).setHint(this.getString(label));
        this.input(i).setInputType(android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        this.input(i).setAutofillHints(new String[0]);
        this.input(i).setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        this.input(i).setSaveEnabled(false);
    }

    private boolean secret(int i) {
        return (screen.equals("confirm-reset") && i == 0) || (this.input(i).getInputType() & 0x80) == 128;
    }

    private void action(int label, Runnable callback) {
        boolean profile = "self".equals(screen);
        MaterialButton button = (MaterialButton) getLayoutInflater().inflate(
                profile ? R.layout.id_profile_action : R.layout.id_action, b.actions, false);
        button.setText(label);
        if (profile) {
            int icon = com.example.androidmessageapp.R.drawable.messy_nav_lock;
            if (label == R.string.id_avatar) icon = com.example.androidmessageapp.R.drawable.messy_nav_photo;
            if (label == R.string.id_people) icon = com.example.androidmessageapp.R.drawable.social_ic_group;
            if (label == R.string.id_settings) icon = com.example.androidmessageapp.R.drawable.messy_nav_settings;
            if (label == R.string.id_logout) icon = com.example.androidmessageapp.R.drawable.messy_nav_logout;
            button.setIconResource(icon);
        }
        if (label == R.string.id_logout || label == R.string.id_block) {
            int danger = requireContext().getColor(com.example.androidmessageapp.R.color.messy_danger);
            button.setTextColor(danger);
            button.setIconTint(android.content.res.ColorStateList.valueOf(danger));
        }
        this.b.actions.addView((View)button);
        button.setOnClickListener(v -> callback.run());
    }

    private void open(String screen, String id2) {
        if (getParentFragmentManager().isStateSaved()) return;
        androidx.fragment.app.FragmentTransaction transition = getParentFragmentManager().beginTransaction();
        if (ValueAnimator.areAnimatorsEnabled()) {
            transition.setCustomAnimations(android.R.anim.fade_in, android.R.anim.fade_out,
                    android.R.anim.fade_in, android.R.anim.fade_out);
        }
        transition.replace(getId(), isEmbedded() ? IdentityFragment.embedded(screen, id2)
                : IdentityFragment.create(screen, id2), getTag()).addToBackStack(null).commit();
    }

    private void usernameField(int index) {
        show(index, screen.equals("register") ? R.string.id_username_optional : R.string.id_username, false);
        input(index).setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        input(index).setAutofillHints(View.AUTOFILL_HINT_USERNAME);
        field(index).setPrefixText("@");
    }

    private void setupForm() {
        if (this.screen.equals("register")) {
            this.show(0, R.string.id_email, false);
            this.show(1, R.string.id_password, true);
            usernameField(3);
            this.show(2, R.string.id_name, false);
            this.action(R.string.id_have_account, () -> getParentFragmentManager().popBackStack());
            this.action(R.string.id_reset, () -> this.open("reset", null));
        }
        if (screen.equals("reset") || screen.equals("confirm-reset") || screen.equals("password")) {
            b.detail.setText(screen.equals("reset") ? R.string.id_send_hint
                    : screen.equals("password") ? R.string.id_password_hint : R.string.id_token_hint);
            b.detail.setVisibility(View.VISIBLE);
        }
        if (this.screen.equals("reset")) {
            this.show(0, R.string.id_email, false);
            this.action(R.string.id_confirm_reset, () -> this.open("confirm-reset", null));
        }
        if (this.screen.equals("confirm-reset")) {
            this.showSecret(0, R.string.id_reset_token);
            this.show(1, R.string.id_new_password, true);
            this.action(R.string.id_resend_code, () -> getParentFragmentManager().popBackStack());
        }
        if (this.screen.equals("self")) {
            this.show(0, R.string.id_name, false);
            this.show(1, R.string.id_bio, false);
            usernameField(2);
            b.input1.setSingleLine(false);
            b.input1.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                    | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
            b.input1.setMaxLines(4);
            b.input1.setAutofillHints((String[]) null);
            b.field1.setCounterMaxLength(200);
            b.field1.setCounterEnabled(true);
            b.actions.setBackgroundResource(com.example.androidmessageapp.R.drawable.messy_card);
            ((ViewGroup.MarginLayoutParams)b.actions.getLayoutParams()).topMargin =
                    getResources().getDimensionPixelSize(com.example.androidmessageapp.R.dimen.social_space_16);
            this.action(R.string.id_avatar, () -> this.avatarPicker.launch(new String[]{"image/jpeg", "image/png"}));
        }
        if (this.screen.equals("password")) {
            this.show(0, R.string.id_current_password, true);
            this.show(1, R.string.id_new_password, true);
        }
        if (this.screen.equals("privacy")) {
            b.detail.setText(R.string.id_privacy_hint);
            b.detail.setVisibility(View.VISIBLE);
            this.b.privacy.setVisibility(View.VISIBLE);
            this.b.activity.setVisibility(View.VISIBLE);
            b.strangerMessages.setVisibility(View.VISIBLE);
            b.strangerCalls.setVisibility(View.VISIBLE);
        }
        if (!this.screen.equals("profile")) {
            this.b.primary.setVisibility(View.VISIBLE);
            this.b.primary.setText(this.screen.equals("register") ? R.string.id_register : (this.screen.equals("reset") ? R.string.id_send_code : (this.screen.equals("confirm-reset") ? R.string.id_confirm_reset : R.string.id_save)));
            this.b.primary.setOnClickListener(v -> this.submit());
        }
    }

    private void setupList() {
        b.formScroll.setFillViewport(false);
        b.formScroll.setLayoutParams(new LinearLayout.LayoutParams(-1, -2));
        b.refresh.setVisibility(View.VISIBLE);
        b.refresh.setOnRefreshListener(() -> vm.list(kind, query, true));
        b.list.setLayoutManager(new LinearLayoutManager(requireContext()));
        b.more.setOnClickListener(v -> vm.more());
        b.toolbar.getMenu().add(R.string.id_refresh).setOnMenuItemClickListener(item -> {
            vm.list(kind, query, true);
            return true;
        });
        if (TABS.contains(screen)) {
            b.friendTabs.setVisibility(View.VISIBLE);
            int[] ids = {R.id.people_all, R.id.people_search, R.id.people_requests};
            int[] labels = {R.string.id_all, R.string.id_search, R.string.id_requests};
            for (int i = 0; i < ids.length; i++) {
                b.friendTabs.addOption(ids[i], labels[i]);
                String selected = TABS.get(i);
                b.friendTabs.findViewById(ids[i]).setOnClickListener(v -> {
                    if (vm.writing()) {
                        b.friendTabs.check(ids[TABS.indexOf(kind)]);
                        return;
                    }
                    if (selected.equals(kind)) {
                        vm.list(kind, query, true);
                        return;
                    }
                    hideKeyboard();
                    kind = selected;
                    bindList();
                    load();
                });
            }
            b.friendTabs.check(ids[TABS.indexOf(kind)]);
            show(0, R.string.id_query, false);
            b.input0.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
            b.input0.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
            b.input0.setSingleLine();
            b.input0.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
            b.input0.setOnEditorActionListener((v, action, event) -> {
                if (action != EditorInfo.IME_ACTION_SEARCH) return false;
                search();
                return true;
            });
            b.primary.setVisibility(View.VISIBLE);
            b.primary.setText(R.string.id_search);
            b.primary.setOnClickListener(v -> search());
            b.toolbar.getMenu().add(R.string.id_outgoing).setOnMenuItemClickListener(item -> {
                open(OUTGOING, null);
                return true;
            });
            b.toolbar.getMenu().add(R.string.id_blocks).setOnMenuItemClickListener(item -> {
                open("blocks", null);
                return true;
            });
        }
        bindList();
    }

    private void hideKeyboard() {
        requireContext().getSystemService(InputMethodManager.class).hideSoftInputFromWindow(b.input0.getWindowToken(), 0);
        b.input0.clearFocus();
    }

    private void search() {
        String text = value(0).trim();
        if (text.isEmpty() || text.equals("@") || text.codePointCount(0, text.length()) > 100) {
            b.field0.setError(getString(R.string.id_invalid_query));
            return;
        }
        hideKeyboard();
        query = text;
        vm.list(kind, query, true);
    }

    private void bindList() {
        b.formScroll.setVisibility(kind.equals("users") ? View.VISIBLE : View.GONE);
        b.refresh.setRefreshing(false);
        b.more.setVisibility(View.GONE);
        rendered = null;
        adapter = new PeopleAdapter(kind, host instanceof AvatarHost ? (AvatarHost) host : null, this::personAction);
        b.list.setAdapter(adapter);
    }

    private void personAction(Person person, String action) {
        if (vm.writing()) return;
        if (!action.equals("OPEN")) {
            vm.change(person, action);
        } else if (kind.equals(OUTGOING)) {
            confirm(R.string.id_cancel, () -> vm.change(person, "CANCEL"));
        } else if (kind.equals(BLOCKS)) {
            confirm(R.string.id_unblock, () -> vm.change(person, "UNBLOCK"));
        } else if (kind.equals(FRIENDS)) {
            new MaterialAlertDialogBuilder(requireContext()).setTitle(person.name)
                    .setItems(new String[]{getString(R.string.id_profile), getString(R.string.id_message_person),
                            getString(R.string.id_remove)}, (d, index) -> {
                        if (index == 0) open("profile", person.id);
                        else if (index == 1) openDirect(person.id);
                        else confirm(R.string.id_remove, () -> vm.change(person, "REMOVE"));
                    }).show();
        } else {
            open("profile", person.id);
        }
    }

    private void openDirect(String peerId) {
        vm.submit("POST", "conversations/direct", IdentityRepository.body("peerId", peerId), true, false);
    }

    private void load() {
        if (this.isList()) {
            vm.list(kind, query, false);
        } else if (screen.equals("profile")) {
            vm.profile(Validation.id(target));
        } else if (screen.equals("self") || screen.equals("privacy")) {
            vm.submit("GET", "me", null, true, false);
        }
    }

    private String value(int i) {
        return this.input(i).getText() == null ? "" : this.input(i).getText().toString();
    }

    private void showPermissionPrompt() {
        new MaterialAlertDialogBuilder(requireContext())
                .setMessage(R.string.id_required_permissions)
                .setNegativeButton(R.string.id_close, null)
                .setPositiveButton(R.string.id_permission_settings, (dialog, which) -> startActivity(
                        new android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.fromParts("package", requireContext().getPackageName(), null))))
                .show();
    }

    private void submit() {
        IdentityViewModel.State current = vm.state().getValue();
        if (current != null && current.loading) return;
        if (("login".equals(screen) || "register".equals(screen)) && !SignInPermissions.granted(requireContext())) {
            String[] missing = SignInPermissions.missing(requireContext());
            if (missing.length == 0) showPermissionPrompt();
            else if (!submittingAfterPermission) {
                submittingAfterPermission = true;
                signInPermissions.launch(missing);
            }
            return;
        }
        for (int i = 0; i < inputCount(); i++) field(i).setError(null);
        int active = 0;
        int errorLabel = R.string.id_invalid_email;
        try {
            String path;
            JSONObject body;
            String method = "POST";
            boolean auth = false;
            boolean login = false;
            switch (this.screen) {
                case "login":
                case "register": {
                    String email = Validation.email(value(0));
                    active = 1;
                    errorLabel = R.string.id_invalid_password;
                    body = IdentityRepository.body("email", email, "password", Validation.password(value(1)));
                    if (this.screen.equals("register")) {
                        active = 2;
                        errorLabel = R.string.id_invalid_name;
                        body.put("displayName", (Object)Validation.text(this.value(2), 50, true));
                    }
                    path = "auth/" + this.screen;
                    login = true;
                    break;
                }
                case "reset": {
                    path = "auth/password-reset/request";
                    body = IdentityRepository.body("email", Validation.email(this.value(0)));
                    break;
                }
                case "confirm-reset": {
                    path = "auth/password-reset/confirm";
                    errorLabel = R.string.id_invalid_token;
                    String token = Validation.text(value(0), 4096, true);
                    active = 1;
                    errorLabel = R.string.id_invalid_password;
                    body = IdentityRepository.body("token", token, "newPassword", Validation.password(value(1)));
                    break;
                }
                case "self": {
                    path = "me";
                    method = "PATCH";
                    auth = true;
                    errorLabel = R.string.id_invalid_name;
                    String name = Validation.text(value(0), 50, true);
                    active = 1;
                    errorLabel = R.string.id_invalid_bio;
                    body = IdentityRepository.body("displayName", name, "bio", Validation.text(value(1), 200, false));
                    break;
                }
                case "password": {
                    path = "me/password";
                    method = "PUT";
                    auth = true;
                    errorLabel = R.string.id_invalid_password;
                    String oldPassword = Validation.password(value(0));
                    active = 1;
                    body = IdentityRepository.body("currentPassword", oldPassword, "newPassword", Validation.password(value(1)));
                    break;
                }
                case "privacy": {
                    path = "me/privacy";
                    method = "PATCH";
                    auth = true;
                    body = new JSONObject().put("profileVisibility", (Object)(this.b.privacy.isChecked() ? "FRIENDS" : "EVERYONE")).put("activityVisible", this.b.activity.isChecked())
                            .put("allowStrangerMessages", b.strangerMessages.isChecked())
                            .put("allowStrangerCalls", b.strangerCalls.isChecked());
                    break;
                }
                default: {
                    return;
                }
            }
            if (screen.equals("register") || screen.equals("self")) {
                int index = screen.equals("register") ? 3 : 2;
                String username = value(index).trim();
                if (!username.isEmpty() || (screen.equals("self") && vm.state().getValue().data instanceof JSONObject
                        && !((JSONObject) vm.state().getValue().data).isNull("username"))) {
                    if (!username.matches("[a-zA-Z0-9_][a-zA-Z0-9_.]{2,29}")) {
                        field(index).setError(getString(R.string.id_username_hint));
                        return;
                    }
                    body.put("username", username);
                }
            }
            this.vm.submit(method, path, body, auth, login);
        }
        catch (IllegalArgumentException error) {
            field(active).setError(getString(errorLabel));
            input(active).requestFocus();
            retry().setVisibility(View.GONE);
            status().setTextColor(requireContext().getColor(com.example.androidmessageapp.R.color.messy_danger));
            status().setVisibility(View.VISIBLE);
            status().setText(R.string.id_invalid);
        }
        catch (JSONException error) {
            status().setVisibility(View.VISIBLE);
            status().setText(R.string.id_error);
        }
    }

    private void confirm(int label, Runnable action) {
        new MaterialAlertDialogBuilder(requireContext()).setTitle(label)
                .setMessage(label == R.string.id_logout ? R.string.id_sign_out_confirm
                        : label == R.string.id_block ? R.string.id_block_confirm : R.string.id_confirm)
                .setNegativeButton(R.string.id_close, null).setPositiveButton(label, (d, w) -> action.run()).show();
    }

    private void render(IdentityViewModel.State state) {
        int i;
        if (b == null && login == null) return;
        View progress = login == null ? b.progress : login.progress;
        MaterialButton primary = login == null ? b.primary : login.primary;
        ViewGroup actions = login == null ? b.actions : login.actions;
        if (b != null) {
            if (!state.loading) b.refresh.setRefreshing(false);
            b.refresh.setEnabled(!vm.writing() && (!"users".equals(kind) || !query.isEmpty()));
        }
        progress.setVisibility(state.loading && (b == null || !b.refresh.isRefreshing()) ? View.VISIBLE : View.INVISIBLE);
        primary.setEnabled(!state.loading);
        if (login != null) login.forgot.setEnabled(!state.loading);
        if (b != null) b.more.setEnabled(!state.loading);
        for (i = 0; i < actions.getChildCount(); ++i) {
            actions.getChildAt(i).setEnabled(!state.loading);
        }
        status().setVisibility(state.error != null || state.success ? View.VISIBLE : View.GONE);
        status().setTextColor(requireContext().getColor(state.error != null
                ? com.example.androidmessageapp.R.color.messy_danger
                : state.success ? com.example.androidmessageapp.R.color.messy_accept
                : com.example.androidmessageapp.R.color.messy_sub));
        retry().setVisibility(state.error != null && !state.loading ? View.VISIBLE : View.GONE);
        for (i = 0; i < inputCount(); ++i) {
            this.field(i).setError(null);
        }
        if (state.error != null && state.error.fields != null) {
            try {
                JSONObject errors = new JSONObject(state.error.fields);
                Iterator keys = errors.keys();
                while (keys.hasNext()) {
                    int index;
                    String key = (String)keys.next();
                    index = key.equals("password") || key.equals("newPassword") || key.equals("bio") ? 1 : (index = key.equals("displayName") && this.screen.equals("register") ? 2 : 0);
                    if (key.equals("username")) index = screen.equals("register") ? 3 : 2;
                    JSONArray messages = errors.optJSONArray(key);
                    if (messages == null || messages.length() <= 0) continue;
                    this.field(index).setError((CharSequence)messages.getString(0));
                }
            }
            catch (JSONException errors) {
                status().setText(R.string.id_error);
            }
        }
        if (state.error != null) {
            String code = state.error.code;
            // On the credential screens the server's 401 is a rejected email/password
            // (AUTH_REQUIRED, "Thông tin đăng nhập không đúng"), not an expired session.
            // Mapping it by status alone showed "Phiên không còn hợp lệ" for a typo.
            boolean credentialScreen = isCredentialScreen();
            if ("FILE_TOO_LARGE".equals(code) || "UNSUPPORTED_FILE_TYPE".equals(code)) {
                status().setText(R.string.id_avatar_format);
                retry().setVisibility(View.GONE);
            } else if ("INVALID_REQUEST".equals(code)) {
                status().setText(R.string.id_invalid_request);
            } else if ("STRANGER_MESSAGES_DISABLED".equals(code)) {
                status().setText(R.string.id_stranger_messages_disabled);
                retry().setVisibility(View.GONE);
            } else if (credentialScreen && (code.equals("AUTH_REQUIRED") || code.equals("ALREADY_EXISTS") || state.error.status == 401 || state.error.status == 409)) {
                // Prefer the server's own wording: it distinguishes a duplicate email from
                // a wrong password, which a status-only mapping cannot.
                if (state.error.message != null && !state.error.message.isEmpty()) {
                    status().setText(state.error.message);
                } else {
                    status().setText(state.error.status == 409 ? R.string.id_email_taken : R.string.id_login_rejected);
                }
            } else {
                status().setText(code.equals("OFFLINE") || code.equals("TIMEOUT") || code.equals("NETWORK") ? R.string.id_offline : (code.equals("AUTH_REQUIRED") || code.equals("SESSION_REVOKED") ? R.string.id_unauthorized : (state.error.status == 403 ? R.string.id_denied : (state.error.status == 409 ? R.string.id_conflict : (state.error.status == 429 ? R.string.id_rate : R.string.id_error)))));
            }
        }
        if (state.success) this.vm.consumeSuccess();
        if (state.success && state.data instanceof JSONObject
                && "DIRECT".equals(((JSONObject) state.data).optString("type"))) {
            host.openChat(((JSONObject) state.data).optString("id"));
            load();
            return;
        }
        if (state.success && this.host.sessionStore().token() == null && !Arrays.asList("login", "register", "reset", "confirm-reset").contains(this.screen)) {
            this.host.authenticated();
            return;
        }
        if (state.success && this.screen.equals("profile")) {
            this.load();
            return;
        }
        if (state.success) {
            status().setText(this.screen.equals("reset") ? R.string.id_reset_success : R.string.id_success);
            if (this.screen.equals("login") || this.screen.equals("register")) {
                this.input(1).setText((CharSequence)"");
                this.host.authenticated();
                return;
            }
            if (this.screen.equals("password") || this.screen.equals("confirm-reset")) {
                this.input(0).setText((CharSequence)"");
                this.input(1).setText((CharSequence)"");
            }
            if (this.isList()) {
                vm.list(kind, query, false);
                return;
            }
        }
        if (this.isList() && state.data instanceof List) {
            List<Person> items = vm.people();
            if (this.rendered != items) {
                PeopleAdapter targetAdapter = adapter;
                targetAdapter.submitList(items, () -> {
                    if (targetAdapter == adapter && !state.loading && state.error == null) {
                        targetAdapter.retryMissingAvatars();
                    }
                });
                this.rendered = items;
            } else if (!state.loading && state.error == null) {
                adapter.retryMissingAvatars();
            }
            this.b.more.setVisibility(this.vm.hasMore() ? View.VISIBLE : View.GONE);
            if (items.isEmpty() && !state.loading && state.error == null && !vm.hasMore()
                    && (!kind.equals("users") || !query.isEmpty())) {
                b.status.setVisibility(View.VISIBLE);
                b.status.setText(kind.equals(FRIENDS) ? R.string.id_no_friends : kind.equals(INCOMING) ? R.string.id_no_requests
                        : kind.equals("users") ? R.string.id_no_results : R.string.id_empty);
            }
            if (IdentityViewModel.offline(state.error)) {
                if ("users".equals(kind)) b.status.setText(R.string.id_local_search);
                else if (vm.hasSavedList()) b.status.setText(R.string.id_cached);
            }
        }
        if (screen.equals("profile") && state.data == null) {
            b.intro.setVisibility(View.GONE);
            b.detail.setVisibility(View.GONE);
            b.actions.removeAllViews();
            if (host instanceof AvatarHost) avatars.load((AvatarHost) host, null);
        }
        if (state.data instanceof JSONObject) {
            JSONObject privacy;
            JSONObject data = (JSONObject)state.data;
            if ((this.screen.equals("self") || this.screen.equals("profile")) && data.has("avatarAttachmentId") && this.host instanceof AvatarHost) {
                boolean visible = data.optBoolean("profileVisible", true) && !data.optBoolean("blocked");
                this.avatars.load((AvatarHost) host, !visible || data.isNull("avatarAttachmentId")
                        ? null : data.optString("avatarAttachmentId"));
            }
            if (this.screen.equals("self") && (!this.filled || (state.success && !state.avatarOnly)) && data.has("displayName")) {
                this.input(0).setText((CharSequence)data.optString("displayName"));
                this.input(1).setText((CharSequence)(data.isNull("bio") ? "" : data.optString("bio")));
                input(2).setText(data.optString("username", ""));
                this.filled = true;
            }
            if (this.screen.equals("privacy") && !this.filled && (privacy = data.optJSONObject("privacy")) != null) {
                this.b.privacy.setChecked(privacy.optString("profileVisibility").equals("FRIENDS"));
                this.b.activity.setChecked(privacy.optBoolean("activityVisible"));
                b.strangerMessages.setChecked(privacy.optBoolean("allowStrangerMessages", true));
                b.strangerCalls.setChecked(privacy.optBoolean("allowStrangerCalls", true));
                this.filled = true;
            }
            if (this.screen.equals("profile")) {
                this.b.intro.setVisibility(View.VISIBLE);
                this.b.detail.setVisibility(View.VISIBLE);
                this.b.intro.setText((CharSequence)data.optString("displayName", this.getString(R.string.id_no_profile)));
                String username = data.isNull("username") ? "" : "@" + data.optString("username");
                boolean blocked = data.optBoolean("blocked");
                if (blocked) b.detail.setText(data.optBoolean("blockedByMe") ? R.string.id_blocked_peer : R.string.id_no_profile);
                else if (!data.optBoolean("profileVisible", true)) b.detail.setText(R.string.id_private_peer);
                else b.detail.setText(data.isNull("bio") ? username : username + "\n" + data.optString("bio"));
                b.actions.removeAllViews();
                if (IdentityViewModel.offline(state.error)) b.status.setText(R.string.id_cached_profile);
                if (data.has("displayName") && !state.loading && state.error == null && !target.equals(host.sessionStore().userId())) {
                    if (blocked) {
                        if (data.optBoolean("blockedByMe")) action(R.string.id_unblock, () -> confirm(R.string.id_unblock,
                                () -> vm.submit("DELETE", "blocks/" + Validation.id(target), null, true, false)));
                        return;
                    }
                    action(R.string.id_message_person, () -> openDirect(target));
                    if ("FRIENDS".equals(data.optString("relationship"))) {
                        action(R.string.id_remove, () -> confirm(R.string.id_remove,
                                () -> vm.submit("DELETE", "friends/" + Validation.id(target), null, true, false)));
                    }
                    if (data.isNull("relationship")) {
                        action(R.string.id_add, () -> vm.submit("POST", "friend-requests", IdentityRepository.body("targetUserId", target), true, false));
                    }
                    action(R.string.id_block, () -> confirm(R.string.id_block, () -> vm.submit("PUT", "blocks/" + Validation.id(target), new JSONObject(), true, false)));
                }
            }
        }
        if (!state.loading && ValueAnimator.areAnimatorsEnabled()) {
            status().animate().cancel();
            status().setAlpha(0.7f);
            status().animate().alpha(1.0f).setDuration(180L).start();
        }
    }

    public void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putBoolean("submittingAfterPermission", submittingAfterPermission);
        if (login != null) out.putString("input0", value(0));
        if (this.b != null) {
            for (int i = 0; i < 4; ++i) {
                if (this.secret(i)) continue;
                out.putString("input" + i, this.value(i));
            }
            out.putBoolean("privacy", b.privacy.isChecked());
            out.putBoolean("strangerMessages", b.strangerMessages.isChecked());
            out.putBoolean("strangerCalls", b.strangerCalls.isChecked());
            out.putBoolean("activity", b.activity.isChecked());
            out.putBoolean("filled", this.filled);
            out.putString("kind", kind);
            out.putString("query", this.query);
        }
    }

    public void onDestroyView() {
        if (login != null) {
            retainedInputs[0] = value(0);
            login.status.animate().cancel();
            login = null;
        }
        if (this.b != null) {
            for (int field = 0; field < retainedInputs.length; field++) {
                retainedInputs[field] = secret(field) ? null : value(field);
            }
            retainedPrivacy = b.privacy.isChecked();
            retainedStrangerMessages = b.strangerMessages.isChecked();
            retainedStrangerCalls = b.strangerCalls.isChecked();
            retainedActivity = b.activity.isChecked();
            status().animate().cancel();
            this.b.list.setAdapter(null);
            adapter = null;
        }
        this.b = null;
        this.host = null;
        this.rendered = null;
        super.onDestroyView();
    }
}
