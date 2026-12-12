package com.example.androidmessageapp.ui.chat;

import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;

import com.example.androidmessageapp.databinding.MessageItemBinding;
import com.example.androidmessageapp.domain.model.Message;
import com.example.androidmessageapp.ui.common.MessagePresenter;

/** Renders message bubbles; alignment depends only on the acting account passed at bind time. */
public final class MessageAdapter extends ListAdapter<Message, MessageAdapter.MessageViewHolder> {

    private static final DiffUtil.ItemCallback<Message> DIFF =
            new DiffUtil.ItemCallback<Message>() {
                @Override
                public boolean areItemsTheSame(@NonNull Message oldItem, @NonNull Message newItem) {
                    return oldItem.id().equals(newItem.id());
                }

                @Override
                public boolean areContentsTheSame(@NonNull Message oldItem,
                        @NonNull Message newItem) {
                    return oldItem.equals(newItem);
                }
            };

    private final String currentUserId;

    public MessageAdapter(@NonNull String currentUserId) {
        super(DIFF);
        this.currentUserId = currentUserId;
    }

    @NonNull
    @Override
    public MessageViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new MessageViewHolder(
                MessageItemBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull MessageViewHolder holder, int position) {
        holder.bind(getItem(position), currentUserId);
    }

    static final class MessageViewHolder extends RecyclerView.ViewHolder {
        private final MessageItemBinding binding;

        MessageViewHolder(@NonNull MessageItemBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }

        void bind(@NonNull Message message, @NonNull String currentUserId) {
            binding.tvMsgContent.setText(message.content());
            binding.tvMsgTime.setText(MessagePresenter.time(message));
            binding.msgItem.setGravity(message.isMine(currentUserId) ? Gravity.END : Gravity.START);
        }
    }
}
