package com.example.member3.identity;

import android.animation.ValueAnimator;
import android.net.Uri;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContract;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.lifecycle.ViewModelStoreOwner;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.example.member3.identity.databinding.IdLoginFormBinding;
import com.example.member3.identity.databinding.IdLoginScreenBinding;
import com.example.member3.identity.databinding.IdScreenBinding;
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
    private IdScreenBinding b;
    private IdLoginFormBinding login;
    private IdentityViewModel vm;
    private AvatarViewModel avatars;
    private IdentityHost host;
    private PeopleAdapter adapter;
    private String screen;
    private String target;
    private String query = "";
    private boolean filled;
    private boolean initial;
    private boolean logoShown;
    private List<Person> rendered;
    private final String[] retainedInputs = new String[4];
    private boolean retainedPrivacy;
    private boolean retainedActivity;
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
        this.vm.attach(this.host);
        if (login != null) {
            if (saved == null && !logoShown && ValueAnimator.areAnimatorsEnabled()) {
                View mark = view.findViewById(R.id.brandMark);
                mark.setScaleX(0.94f);
                mark.setScaleY(0.94f);
                mark.setAlpha(0.55f);
                mark.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(180L).start();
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
        bindKeyboardAndErrors();
        retry().setOnClickListener(v -> {
            IdentityViewModel.State current = vm.state().getValue();
            if (current != null && current.loading) return;
            if (!isCredentialScreen() && current != null && current.error != null && current.error.status == 401) {
                this.open("login", null);
            } else if (Arrays.asList("login", "register", "reset", "confirm-reset", "password").contains(this.screen)) {
                this.submit();
            } else if (isList()) {
                vm.list(screen, query, vm.failedPageWasMore());
            } else {
                this.load();
            }
        });

        if (saved != null) {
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
        } else if (b != null && filled) {
            b.privacy.setChecked(retainedPrivacy);
            b.activity.setChecked(retainedActivity);
        }
        this.vm.state().observe(this.getViewLifecycleOwner(), this::render);
        if (!this.initial) {
            this.initial = true;
            if (((IdentityViewModel.State)this.vm.state().getValue()).data == null && !((IdentityViewModel.State)this.vm.state().getValue()).loading) {
                this.load();
            }
        }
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
        this.b.toolbar.setNavigationIcon(R.drawable.id_back);
        this.b.toolbar.setNavigationContentDescription(R.string.id_back);
        this.b.toolbar.setNavigationOnClickListener(v -> this.requireActivity().getOnBackPressedDispatcher().onBackPressed());
        for (int i = 0; i < 4; ++i) {
            this.field(i).setVisibility(View.GONE);
        }
        this.b.privacy.setVisibility(View.GONE);
        this.b.activity.setVisibility(View.GONE);
        this.b.primary.setVisibility(View.GONE);
        this.b.intro.setVisibility(View.GONE);
        this.b.detail.setVisibility(View.GONE);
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
        if (last < 0 || login != null || "self".equals(screen)) return;
        int action = "users".equals(screen) ? EditorInfo.IME_ACTION_SEARCH : EditorInfo.IME_ACTION_DONE;
        input(last).setImeOptions(action | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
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
                return R.string.id_people;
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
            this.field(i).setEndIconDrawable(com.example.androidmessageapp.foundation.ui.R.drawable.messy_ic_eye);
            this.input(i).setAutofillHints(new String[]{"password"});
        } else {
            this.input(i).setAutofillHints(new String[]{label == R.string.id_email ? "emailAddress" : "name"});
        }
    }

    private void showSecret(int i, int label) {
        this.field(i).setVisibility(View.VISIBLE);
        this.field(i).setHint(this.getString(label));
        this.input(i).setInputType(android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
        this.input(i).setAutofillHints((String[])null);
        this.input(i).setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        this.input(i).setSaveEnabled(false);
    }

    private boolean secret(int i) {
        return (this.input(i).getInputType() & 0x80) == 128;
    }

    private void action(int label, Runnable callback) {
        boolean profile = "self".equals(screen);
        MaterialButton button = (MaterialButton) getLayoutInflater().inflate(
                profile ? R.layout.id_profile_action : R.layout.id_action, b.actions, false);
        button.setText(label);
        if (profile) {
            int icon = com.example.androidmessageapp.foundation.ui.R.drawable.messy_nav_lock;
            if (label == R.string.id_avatar) icon = com.example.androidmessageapp.foundation.ui.R.drawable.messy_nav_photo;
            if (label == R.string.id_people) icon = com.example.androidmessageapp.foundation.ui.R.drawable.n4_ic_group;
            if (label == R.string.id_settings) icon = com.example.androidmessageapp.foundation.ui.R.drawable.messy_nav_settings;
            if (label == R.string.id_logout) icon = com.example.androidmessageapp.foundation.ui.R.drawable.messy_nav_logout;
            button.setIconResource(icon);
        }
        if (label == R.string.id_logout || label == R.string.id_block) {
            int danger = requireContext().getColor(com.example.androidmessageapp.foundation.ui.R.color.messy_danger);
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
        transition.replace(getId(), IdentityFragment.create(screen, id2)).addToBackStack(null).commit();
    }

    private void setupForm() {
        if (this.screen.equals("register")) {
            this.show(0, R.string.id_email, false);
            this.show(1, R.string.id_password, true);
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
            b.input1.setSingleLine(false);
            b.input1.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                    | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
            b.input1.setMaxLines(4);
            b.input1.setAutofillHints((String[]) null);
            b.field1.setCounterMaxLength(200);
            b.field1.setCounterEnabled(true);
            b.actions.setBackgroundResource(com.example.androidmessageapp.foundation.ui.R.drawable.messy_card);
            ((ViewGroup.MarginLayoutParams)b.actions.getLayoutParams()).topMargin =
                    getResources().getDimensionPixelSize(com.example.androidmessageapp.foundation.ui.R.dimen.n4_space_16);
            this.action(R.string.id_avatar, () -> this.avatarPicker.launch(new String[]{"image/jpeg", "image/png"}));
            this.action(R.string.id_people, () -> this.open("users", null));
            this.action(R.string.id_settings, () -> this.host.openSettings());
            this.action(R.string.id_privacy, () -> this.open("privacy", null));
            this.action(R.string.id_password_change, () -> this.open("password", null));
            this.action(R.string.id_logout, () -> this.confirm(R.string.id_logout, () -> this.host.logout()));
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
        }
        if (!this.screen.equals("profile")) {
            this.b.primary.setVisibility(View.VISIBLE);
            this.b.primary.setText(this.screen.equals("register") ? R.string.id_register : (this.screen.equals("reset") ? R.string.id_send_code : (this.screen.equals("confirm-reset") ? R.string.id_confirm_reset : R.string.id_save)));
            this.b.primary.setOnClickListener(v -> this.submit());
        } else {
            if (!java.util.Objects.equals(this.target, this.host.sessionStore().userId())) this.action(R.string.id_add, () -> this.vm.submit("POST", "friend-requests", IdentityRepository.body("targetUserId", this.target), true, false));
            if (!java.util.Objects.equals(this.target, this.host.sessionStore().userId())) this.action(R.string.id_block, () -> this.confirm(R.string.id_block, () -> this.vm.submit("PUT", "blocks/" + Validation.id(this.target), new JSONObject(), true, false)));
        }
    }

    private void setupList() {
        this.b.formScroll.setFillViewport(false);
        this.b.intro.setVisibility(View.GONE);
        this.b.detail.setVisibility(View.GONE);
        if (!this.screen.equals("users")) {
            this.b.formScroll.setVisibility(View.GONE);
        }
        this.b.detail.setText(R.string.id_people_hint);
        this.b.formScroll.setLayoutParams((ViewGroup.LayoutParams)new LinearLayout.LayoutParams(-1, -2));
        this.b.list.setVisibility(View.VISIBLE);
        this.adapter = new PeopleAdapter(p -> {
            if (this.screen.startsWith("requests:")) {
                CharSequence[] charSequenceArray;
                MaterialAlertDialogBuilder materialAlertDialogBuilder = new MaterialAlertDialogBuilder(this.requireContext()).setTitle((CharSequence)p.name);
                if (this.screen.equals("requests:incoming")) {
                    String[] stringArray = new String[2];
                    stringArray[0] = this.getString(R.string.id_accept);
                    charSequenceArray = stringArray;
                    stringArray[1] = this.getString(R.string.id_reject);
                } else {
                    CharSequence[] charSequenceArray2 = new String[1];
                    charSequenceArray = charSequenceArray2;
                    charSequenceArray2[0] = this.getString(R.string.id_cancel);
                }
                materialAlertDialogBuilder.setItems(charSequenceArray, (dialog, index) -> {
                    String[] stringArray = new String[2];
                    stringArray[0] = "action";
                    stringArray[1] = this.screen.equals("requests:incoming") ? (index == 0 ? "ACCEPT" : "REJECT") : "CANCEL";
                    this.vm.submit("PUT", "friend-requests/" + p.requestId, IdentityRepository.body(stringArray), true, false);
                }).show();
            } else if (this.screen.equals("blocks")) {
                this.confirm(R.string.id_unblock, () -> this.vm.submit("DELETE", "blocks/" + p.id, null, true, false));
            } else if (this.screen.equals("friends")) {
                new MaterialAlertDialogBuilder(this.requireContext()).setTitle((CharSequence)p.name).setItems((CharSequence[])new String[]{this.getString(R.string.id_profile), this.getString(R.string.id_remove)}, (d, index) -> {
                    if (index == 0) {
                        this.open("profile", p.id);
                    } else {
                        this.confirm(R.string.id_remove, () -> this.vm.submit("DELETE", "friends/" + p.id, null, true, false));
                    }
                }).show();
            } else {
                this.open("profile", p.id);
            }
        });
        this.b.list.setLayoutManager((RecyclerView.LayoutManager)new LinearLayoutManager(this.requireContext()));
        this.b.list.setAdapter((RecyclerView.Adapter)this.adapter);
        if (this.screen.equals("users")) {
            this.show(0, R.string.id_query, false);
            this.b.primary.setVisibility(View.VISIBLE);
            this.b.primary.setText(R.string.id_search);
            this.b.primary.setOnClickListener(v -> {
                this.query = this.input(0).getText().toString();
                if (this.query.codePointCount(0, this.query.length()) > 100) {
                    this.field(0).setError(getString(R.string.id_invalid_query));
                    return;
                }
                this.vm.list(this.screen, this.query, false);
            });
            int[] labels = new int[]{R.string.id_friends, R.string.id_incoming, R.string.id_outgoing, R.string.id_blocks};
            String[] destinations = new String[]{"friends", "requests:incoming", "requests:outgoing", "blocks"};
            for (int i = 0; i < labels.length; ++i) {
                String destination = destinations[i];
                this.b.toolbar.getMenu().add(labels[i]).setOnMenuItemClickListener(item -> {
                    this.open(destination, null);
                    return true;
                });
            }
        }
        this.b.more.setOnClickListener(v -> this.vm.list(this.screen, this.query, true));
    }

    private void load() {
        if (this.isList()) {
            this.vm.list(this.screen, this.query, false);
        } else if (Arrays.asList("self", "privacy", "profile").contains(this.screen)) {
            this.vm.submit("GET", this.screen.equals("profile") ? "users/" + Validation.id(this.target) : "me", null, true, false);
        }
    }

    private String value(int i) {
        return this.input(i).getText() == null ? "" : this.input(i).getText().toString();
    }

    private void submit() {
        IdentityViewModel.State current = vm.state().getValue();
        if (current != null && current.loading) return;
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
                    body = new JSONObject().put("profileVisibility", (Object)(this.b.privacy.isChecked() ? "FRIENDS" : "EVERYONE")).put("activityVisible", this.b.activity.isChecked());
                    break;
                }
                default: {
                    return;
                }
            }
            this.vm.submit(method, path, body, auth, login);
        }
        catch (IllegalArgumentException error) {
            field(active).setError(getString(errorLabel));
            input(active).requestFocus();
            retry().setVisibility(View.GONE);
            status().setTextColor(requireContext().getColor(com.example.androidmessageapp.foundation.ui.R.color.messy_danger));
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
                .setMessage(label == R.string.id_logout ? R.string.id_sign_out_confirm : R.string.id_confirm)
                .setNegativeButton(R.string.id_close, null).setPositiveButton(label, (d, w) -> action.run()).show();
    }

    private void render(IdentityViewModel.State state) {
        int i;
        if (b == null && login == null) return;
        View progress = login == null ? b.progress : login.progress;
        MaterialButton primary = login == null ? b.primary : login.primary;
        ViewGroup actions = login == null ? b.actions : login.actions;
        progress.setVisibility(state.loading ? View.VISIBLE : View.INVISIBLE);
        primary.setEnabled(!state.loading);
        if (b != null) b.more.setEnabled(!state.loading);
        for (i = 0; i < actions.getChildCount(); ++i) {
            actions.getChildAt(i).setEnabled(!state.loading);
        }
        status().setVisibility(state.error != null || state.success ? View.VISIBLE : View.GONE);
        status().setTextColor(requireContext().getColor(state.error != null
                ? com.example.androidmessageapp.foundation.ui.R.color.messy_danger
                : state.success ? com.example.androidmessageapp.foundation.ui.R.color.messy_accept
                : com.example.androidmessageapp.foundation.ui.R.color.messy_sub));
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
            if (credentialScreen && (code.equals("AUTH_REQUIRED") || code.equals("ALREADY_EXISTS") || state.error.status == 401 || state.error.status == 409)) {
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
                this.vm.list(this.screen, this.query, false);
                return;
            }
        }
        if (this.isList() && state.data instanceof List) {
            List items = (List)state.data;
            if (this.rendered != items) {
                this.adapter.submitList(items);
                this.rendered = items;
            }
            this.b.more.setVisibility(this.vm.hasMore() ? View.VISIBLE : View.GONE);
            if (items.isEmpty() && !state.loading && state.error == null) {
                status().setVisibility(View.VISIBLE);
                status().setText(query.isEmpty() ? R.string.id_empty : R.string.id_no_match);
                retry().setVisibility(View.VISIBLE);
            }
        }
        if (state.data instanceof JSONObject) {
            JSONObject privacy;
            JSONObject data = (JSONObject)state.data;
            if ((this.screen.equals("self") || this.screen.equals("profile")) && data.has("avatarAttachmentId") && this.host instanceof AvatarHost) {
                this.avatars.load((AvatarHost)this.host, data.isNull("avatarAttachmentId") ? null : data.optString("avatarAttachmentId"));
            }
            if (this.screen.equals("self") && !this.filled && data.has("displayName")) {
                this.input(0).setText((CharSequence)data.optString("displayName"));
                this.input(1).setText((CharSequence)(data.isNull("bio") ? "" : data.optString("bio")));
                this.filled = true;
            }
            if (this.screen.equals("privacy") && !this.filled && (privacy = data.optJSONObject("privacy")) != null) {
                this.b.privacy.setChecked(privacy.optString("profileVisibility").equals("FRIENDS"));
                this.b.activity.setChecked(privacy.optBoolean("activityVisible"));
                this.filled = true;
            }
            if (this.screen.equals("profile")) {
                this.b.intro.setVisibility(View.VISIBLE);
                this.b.detail.setVisibility(View.VISIBLE);
                this.b.intro.setText((CharSequence)data.optString("displayName", this.getString(R.string.id_no_profile)));
                this.b.detail.setText((CharSequence)(data.isNull("bio") ? "" : data.optString("bio")));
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
        if (login != null) out.putString("input0", value(0));
        if (this.b != null) {
            for (int i = 0; i < 4; ++i) {
                if ((this.input(i).getInputType() & 0x80) == 128) continue;
                out.putString("input" + i, this.value(i));
            }
            out.putBoolean("privacy", b.privacy.isChecked());
            out.putBoolean("activity", b.activity.isChecked());
            out.putBoolean("filled", this.filled);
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
                retainedInputs[field] = (input(field).getInputType() & 0x80) == 128 ? null : value(field);
            }
            retainedPrivacy = b.privacy.isChecked();
            retainedActivity = b.activity.isChecked();
            status().animate().cancel();
            this.b.list.setAdapter(null);
        }
        this.b = null;
        this.host = null;
        this.initial = false;
        this.rendered = null;
        super.onDestroyView();
    }
}
