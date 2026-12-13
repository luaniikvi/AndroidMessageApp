package com.example.androidmessageapp.feature.polls.ui;

import android.animation.ValueAnimator;
import android.view.*;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.*;
import com.example.androidmessageapp.foundation.ui.R;
import com.example.androidmessageapp.foundation.ui.databinding.SocialPollOptionRowBinding;
import com.example.androidmessageapp.feature.social.model.Poll;
import java.util.*;
import java.util.function.Consumer;

public final class PollOptionAdapter extends ListAdapter<PollOptionAdapter.Row, PollOptionAdapter.Holder> {
    public static final class Row {
        final Poll.Option option; final int percent; final boolean selected, closed;
        Row(Poll p, Poll.Option o) { option = o; percent = p.percent(o); selected = o.id.equals(p.myOptionId); closed = p.closed; }
    }
    private final Consumer<String> vote;
    public PollOptionAdapter(Consumer<String> vote) {
        super(new DiffUtil.ItemCallback<Row>() {
            public boolean areItemsTheSame(@NonNull Row a, @NonNull Row b) { return a.option.id.equals(b.option.id); }
            public boolean areContentsTheSame(@NonNull Row a, @NonNull Row b) { return a.option.text.equals(b.option.text) && a.option.voteCount == b.option.voteCount && a.percent == b.percent && a.selected == b.selected && a.closed == b.closed; }
        }); this.vote = vote;
    }
    public void poll(Poll poll) { List<Row> rows = new ArrayList<>(); if (poll != null) for (Poll.Option option : poll.options) rows.add(new Row(poll, option)); submitList(rows); }
    @NonNull public Holder onCreateViewHolder(@NonNull ViewGroup parent, int type) { return new Holder(SocialPollOptionRowBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false)); }
    public void onBindViewHolder(@NonNull Holder h, int position) {
        Row row = getItem(position); h.b.choice.setText(row.option.text); h.b.choice.setChecked(row.selected); h.b.progress.setProgressCompat(row.percent, ValueAnimator.areAnimatorsEnabled());
        h.b.result.setText(h.b.getRoot().getResources().getQuantityString(R.plurals.social_option_result, (int) Math.min(Integer.MAX_VALUE, row.option.voteCount), row.option.voteCount, row.percent)); h.b.getRoot().setEnabled(!row.closed);
        h.b.getRoot().setContentDescription(row.option.text + ". " + h.b.result.getText());
        androidx.core.view.ViewCompat.setStateDescription(h.b.getRoot(), row.selected ? h.b.getRoot().getContext().getString(R.string.social_selected_option) : null);
        h.b.getRoot().setOnClickListener(v -> { if (!row.closed) vote.accept(row.option.id); });
    }
    @Override public void onViewRecycled(@NonNull Holder h) { h.b.progress.jumpDrawablesToCurrentState(); }
    static final class Holder extends RecyclerView.ViewHolder { final SocialPollOptionRowBinding b; Holder(SocialPollOptionRowBinding b) { super(b.getRoot()); this.b = b; } }
}
