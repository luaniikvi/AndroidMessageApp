package com.example.androidmessageapp.feature.identity.ui;

import com.example.androidmessageapp.feature.identity.model.Person;
import com.example.androidmessageapp.R;
import java.util.function.BiConsumer;
import java.util.Locale;
import android.graphics.Bitmap;
import com.example.androidmessageapp.feature.identity.AvatarHost;
import com.example.androidmessageapp.core.network.Api;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;
import com.example.androidmessageapp.databinding.IdPersonBinding;

final class PeopleAdapter
extends ListAdapter<Person, PeopleAdapter.Holder> {
    private final String kind;
    private final BiConsumer<Person, String> action;

    private final AvatarHost avatars;
    private final java.util.Set<Holder> bound = new java.util.HashSet<>();

    PeopleAdapter(String kind, AvatarHost avatars, BiConsumer<Person, String> action) {
        super(new DiffUtil.ItemCallback<Person>() {
            public boolean areItemsTheSame(Person a, Person b) { return a.id.equals(b.id); }
            public boolean areContentsTheSame(Person a, Person b) { return a.equals(b); }
        });
        this.kind = kind;
        this.avatars = avatars;
        this.action = action;
    }

    public Holder onCreateViewHolder(ViewGroup parent, int type) {
        return new Holder(IdPersonBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false));
    }

    public void onBindViewHolder(Holder holder, int position) {
        Person p = getItem(position);
        IdPersonBinding b = holder.binding;
        String name = p.name.trim();
        b.initial.setText(name.substring(0, name.offsetByCodePoints(0, 1)).toUpperCase(Locale.ROOT));
        bound.add(holder);
        holder.peer = p.id;
        holder.bindAvatar(avatars, "blocks".equals(kind) ? null : p.avatar);
        b.name.setText(p.name);
        b.bio.setText(p.username == null ? p.bio : b.getRoot().getContext().getString(R.string.identity_username_format, p.username));
        b.bio.setVisibility(b.bio.length() == 0 ? View.GONE : View.VISIBLE);
        holder.itemView.setOnClickListener(v -> action.accept(p, "OPEN"));
        boolean incoming = kind.equals("requests:incoming");
        boolean search = kind.equals("users");
        b.buttons.setVisibility(incoming || search ? View.VISIBLE : View.GONE);
        b.reject.setVisibility(incoming ? View.VISIBLE : View.GONE);
        b.reject.setOnClickListener(v -> action.accept(p, "REJECT"));
        int label = incoming ? R.string.id_accept : "FRIENDS".equals(p.relationship) ? R.string.id_already_friends
                : "INCOMING".equals(p.relationship) ? R.string.id_received
                : "OUTGOING".equals(p.relationship) ? R.string.id_sent : R.string.id_add;
        b.positive.setText(label);
        b.positive.setEnabled(incoming || p.relationship == null);
        b.positive.setOnClickListener(v -> action.accept(p, incoming ? "ACCEPT" : "SEND"));
        for (android.widget.Button button : new android.widget.Button[]{b.positive, b.reject}) {
            button.setContentDescription(button.getContext().getString(R.string.id_action_person, button.getText(), p.name));
        }
    }

    void retryMissingAvatars() {
        for (Holder holder : bound) {
            int index = holder.getBindingAdapterPosition();
            if (index == RecyclerView.NO_POSITION || index >= getItemCount() || !holder.failed) continue;
            Person person = getItem(index);
            if (person.id.equals(holder.peer) && java.util.Objects.equals(person.avatar, holder.attachment)) {
                holder.bindAvatar(avatars, person.avatar);
            }
        }
    }

    @Override public void onViewRecycled(Holder holder) {
        bound.remove(holder);
        holder.clearAvatar();
        super.onViewRecycled(holder);
    }

    @Override public void onDetachedFromRecyclerView(RecyclerView view) {
        for (Holder holder : bound) holder.clearAvatar();
        bound.clear();
        super.onDetachedFromRecyclerView(view);
    }

    static final class Holder
    extends RecyclerView.ViewHolder {
        final IdPersonBinding binding;

        private Api.Task request;
        private int generation;
        private String peer, attachment;
        private boolean failed;

        void clearAvatar() {
            generation++;
            failed = false;
            if (request != null) request.cancel();
            request = null;
            binding.personAvatar.setImageDrawable(null);
            binding.personAvatar.setVisibility(View.GONE);
            binding.initial.setVisibility(View.VISIBLE);
        }

        void bindAvatar(AvatarHost host, String id) {
            clearAvatar();
            attachment = id;
            if (host == null || id == null) return;
            int expected = generation;
            request = host.loadAvatar(id, (data, error) -> {
                if (expected != generation) return;
                request = null;
                failed = error != null || !(data instanceof Bitmap);
                if (failed) return;
                binding.personAvatar.setImageBitmap((Bitmap) data);
                binding.initial.setVisibility(View.GONE);
                binding.personAvatar.setVisibility(View.VISIBLE);
            });
        }

        Holder(IdPersonBinding b) {
            super((View)b.getRoot());
            this.binding = b;
        }
    }
}

