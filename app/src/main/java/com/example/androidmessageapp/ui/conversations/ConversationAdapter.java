package com.example.androidmessageapp.ui.conversations;

import android.view.LayoutInflater;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;

import com.example.androidmessageapp.databinding.ConversationItemBinding;
import com.example.androidmessageapp.domain.model.Conversation;

/**
 * Renders conversation rows. It holds no repository, no Context navigation and no Toast: a click
 * reports the row to the Activity, which asks the ViewModel what to do.
 */
public final class ConversationAdapter
        extends ListAdapter<Conversation, ConversationAdapter.ConversationViewHolder> {

    public interface OnConversationClick {
        void onConversationClick(@NonNull Conversation conversation);
    }

    private static final DiffUtil.ItemCallback<Conversation> DIFF =
            new DiffUtil.ItemCallback<Conversation>() {
                @Override
                public boolean areItemsTheSame(@NonNull Conversation oldItem,
                        @NonNull Conversation newItem) {
                    return oldItem.id().equals(newItem.id());
                }

                @Override
                public boolean areContentsTheSame(@NonNull Conversation oldItem,
                        @NonNull Conversation newItem) {
                    return oldItem.equals(newItem);
                }
            };

    private final OnConversationClick onClick;

    public ConversationAdapter(@NonNull OnConversationClick onClick) {
        super(DIFF);
        this.onClick = onClick;
    }

    @NonNull
    @Override
    public ConversationViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new ConversationViewHolder(
                ConversationItemBinding.inflate(LayoutInflater.from(parent.getContext()),
                        parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull ConversationViewHolder holder, int position) {
        holder.bind(getItem(position), onClick);
    }

    static final class ConversationViewHolder extends RecyclerView.ViewHolder {
        private final ConversationItemBinding binding;

        ConversationViewHolder(@NonNull ConversationItemBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }

        void bind(@NonNull Conversation conversation, @NonNull OnConversationClick onClick) {
            binding.tvConversationName.setText(conversation.title());
            binding.tvLastMessage.setText(conversation.lastMessage());
            binding.getRoot().setContentDescription(conversation.title());
            binding.conversationItem.setOnClickListener(view -> onClick.onConversationClick(conversation));
        }
    }
}
