package com.example.androidmessageapp.feature.identity.ui;

import com.example.androidmessageapp.feature.identity.model.Person;
import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;
import com.example.androidmessageapp.databinding.IdPersonBinding;

final class PeopleAdapter
extends ListAdapter<Person, PeopleAdapter.Holder> {
    private final Selection selection;

    PeopleAdapter(Selection selection) {
        super((DiffUtil.ItemCallback)new DiffUtil.ItemCallback<Person>(){

            public boolean areItemsTheSame(Person a, Person b) {
                return a.id.equals(b.id);
            }

            public boolean areContentsTheSame(Person a, Person b) {
                return a.equals(b);
            }
        });
        this.selection = selection;
    }

    public Holder onCreateViewHolder(ViewGroup parent, int type) {
        return new Holder(IdPersonBinding.inflate(LayoutInflater.from((Context)parent.getContext()), parent, false));
    }

    public void onBindViewHolder(Holder holder, int position) {
        Person p = (Person)this.getItem(position);
        holder.binding.name.setText((CharSequence)p.name);
        holder.binding.bio.setText((CharSequence)p.bio);
        holder.binding.bio.setVisibility(p.bio == null ? View.GONE : View.VISIBLE);
        holder.itemView.setOnClickListener(v -> this.selection.select(p));
    }

    static interface Selection {
        public void select(Person var1);
    }

    static final class Holder
    extends RecyclerView.ViewHolder {
        final IdPersonBinding binding;

        Holder(IdPersonBinding b) {
            super((View)b.getRoot());
            this.binding = b;
        }
    }
}

