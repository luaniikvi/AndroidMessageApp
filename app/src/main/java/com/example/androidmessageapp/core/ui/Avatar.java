package com.example.androidmessageapp.core.ui;

import android.content.res.ColorStateList;
import android.widget.ImageView;
import androidx.core.widget.ImageViewCompat;
import com.google.android.material.color.MaterialColors;
import com.example.androidmessageapp.R;
import com.example.androidmessageapp.core.contracts.*;

public final class Avatar implements AutoCloseable {
    private Subscription request = Subscription.NONE;
    private String bound;
    public void bind(AttachmentGateway gateway, ImageView view, String id, boolean group) {
        if (id != null && id.equals(bound)) return;
        request.close();
        bound = id;
        if (id == null) {
            placeholder(view, group);
            request = Subscription.NONE;
            return;
        }
        view.setPadding(0, 0, 0, 0);
        ImageViewCompat.setImageTintList(view, null);
        request = gateway.loadAvatar(id, view, () -> {
            if (!id.equals(bound)) return;
            bound = null;
            placeholder(view, group);
        });
    }

    private static void placeholder(ImageView view, boolean group) {
        view.setImageResource(group ? R.drawable.social_ic_group : R.drawable.social_ic_person);
        int padding = view.getResources().getDimensionPixelSize(R.dimen.social_space_12);
        view.setPadding(padding, padding, padding, padding);
        ImageViewCompat.setImageTintList(view, ColorStateList.valueOf(MaterialColors.getColor(view,
                com.google.android.material.R.attr.colorOnSurfaceVariant)));
    }
    @Override public void close() { request.close(); bound = null; }
}
