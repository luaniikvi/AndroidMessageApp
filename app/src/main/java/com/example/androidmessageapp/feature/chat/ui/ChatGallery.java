package com.example.androidmessageapp.feature.chat.ui;

import android.Manifest;
import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.provider.MediaStore;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewStub;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;
import androidx.activity.ComponentActivity;
import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.bumptech.glide.Glide;
import com.bumptech.glide.signature.ObjectKey;
import com.example.androidmessageapp.R;
import com.example.androidmessageapp.feature.chat.data.AttachmentTransfer;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ForkJoinPool;
import java.util.function.Consumer;

/** Composer tray. Only explicit confirmation hands a content URI to the upload flow. */
final class ChatGallery implements AutoCloseable {
    private static final int PAGE = 90;
    private static final Uri IMAGES = MediaStore.Images.Media.EXTERNAL_CONTENT_URI;
    private static final String READ = Build.VERSION.SDK_INT >= 33
            ? Manifest.permission.READ_MEDIA_IMAGES : Manifest.permission.READ_EXTERNAL_STORAGE;
    private final ComponentActivity activity;
    private final View root;
    private final Consumer<Uri> send;
    private final Runnable files;
    private final Tiles tiles = new Tiles();
    private final List<Photo> photos = new ArrayList<>();
    private final OnBackPressedCallback back = new OnBackPressedCallback(false) {
        @Override public void handleOnBackPressed() { hide(); }
    };
    private View panel, notice, loading, more, confirm;
    private TextView message, permission;
    private RecyclerView grid;
    private ActivityResultLauncher<String[]> launcher;
    private CancellationSignal query;
    private int selected = RecyclerView.NO_POSITION;
    private boolean partial, end, settings, requesting;

    ChatGallery(ComponentActivity activity, View root, Consumer<Uri> send, Runnable files) {
        this.activity = activity;
        this.root = root;
        this.send = send;
        this.files = files;
    }

    private void inflate() {
        panel = ((ViewStub) root.findViewById(R.id.chat_gallery_stub)).inflate();
        grid = panel.findViewById(R.id.gallery_grid);
        notice = panel.findViewById(R.id.gallery_notice);
        loading = panel.findViewById(R.id.gallery_loading);
        message = panel.findViewById(R.id.gallery_message);
        permission = panel.findViewById(R.id.gallery_permission);
        more = panel.findViewById(R.id.gallery_more);
        confirm = panel.findViewById(R.id.gallery_send);
        panel.findViewById(R.id.gallery_close).setOnClickListener(v -> hide());
        panel.findViewById(R.id.gallery_files).setOnClickListener(v -> { hide(); files.run(); });
        more.setOnClickListener(v -> ask());
        confirm.setOnClickListener(v -> {
            if (selected < 0 || selected >= photos.size()) return;
            Uri uri = photos.get(selected).uri;
            hide();
            send.accept(uri);
        });
        grid.setLayoutManager(new GridLayoutManager(activity, 3));
        grid.setItemAnimator(null);
        grid.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override public void onScrolled(@NonNull RecyclerView view, int dx, int dy) {
                if (dy > 0 && ((GridLayoutManager) grid.getLayoutManager()).findLastVisibleItemPosition()
                        >= photos.size() - 15) loadPage();
            }
        });
        root.addOnLayoutChangeListener(resize);
        launcher = activity.getActivityResultRegistry().register("gallery-" + UUID.randomUUID(),
                new ActivityResultContracts.RequestMultiplePermissions(), result -> {
                    requesting = false;
                    settings = !granted(READ) && !limited() && !activity.shouldShowRequestPermissionRationale(READ);
                    refresh();
                });
    }

    private final View.OnLayoutChangeListener resize = (v, l, t, r, b, ol, ot, or, ob) -> {
        if (visible() && b - t != ob - ot) size();
    };

    private void size() {
        int height = Math.min(dp(380), Math.round(root.getHeight() * .43f));
        if (height > 0 && panel.getLayoutParams().height != height) {
            ViewGroup.LayoutParams params = panel.getLayoutParams();
            params.height = height;
            panel.setLayoutParams(params);
        }
    }

    boolean visible() { return panel != null && panel.getVisibility() == View.VISIBLE; }

    boolean sendSelection() {
        if (!visible() || selected < 0) return false;
        confirm.performClick();
        return true;
    }

    void show() {
        if (visible()) return;
        if (panel == null) inflate();
        grid.setAdapter(tiles);
        panel.setVisibility(View.VISIBLE);
        size();
        back.setEnabled(true);
        activity.getOnBackPressedDispatcher().addCallback(back);
        refresh();
    }

    private boolean granted(String name) {
        return activity.checkSelfPermission(name) == PackageManager.PERMISSION_GRANTED;
    }

    private boolean limited() {
        return Build.VERSION.SDK_INT >= 34 && !granted(READ)
                && granted(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED);
    }

    private void ask() {
        if (requesting) return;
        if (settings && !partial) {
            activity.startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", activity.getPackageName(), null)));
            return;
        }
        requesting = true;
        launcher.launch(Build.VERSION.SDK_INT >= 34
                ? new String[]{READ, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED}
                : new String[]{READ});
    }

    void refresh() {
        if (!visible() || requesting) return;
        clear();
        partial = limited();
        more.setVisibility(partial ? View.VISIBLE : View.GONE);
        if (!granted(READ) && !partial) {
            showNotice(R.string.gallery_explain, settings ? R.string.id_permission_settings : R.string.gallery_allow, this::ask);
            return;
        }
        settings = false;
        notice.setVisibility(View.GONE);
        loading.setVisibility(View.VISIBLE);
        loadPage();
    }

    private void showNotice(int text, int action, Runnable click) {
        loading.setVisibility(View.GONE);
        notice.setVisibility(View.VISIBLE);
        message.setText(text);
        permission.setVisibility(click == null ? View.GONE : View.VISIBLE);
        if (click != null) {
            permission.setText(action);
            permission.setOnClickListener(v -> click.run());
        }
    }

    private void loadPage() {
        if (query != null || end || !visible() || notice.getVisibility() == View.VISIBLE) return;
        CancellationSignal signal = new CancellationSignal();
        query = signal;
        int offset = photos.size();
        ContentResolver resolver = activity.getContentResolver();
        ForkJoinPool.commonPool().execute(() -> {
            List<Photo> result = new ArrayList<>();
            Bundle args = new Bundle();
            args.putString(ContentResolver.QUERY_ARG_SQL_SELECTION,
                    "mime_type IN (?, ?) AND _size > 0 AND _size <= ? AND is_pending = 0 AND is_trashed = 0");
            args.putStringArray(ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS,
                    new String[]{"image/jpeg", "image/png", Long.toString(AttachmentTransfer.MAX_BYTES)});
            args.putString(ContentResolver.QUERY_ARG_SQL_SORT_ORDER, "date_added DESC, _id DESC");
            args.putInt(ContentResolver.QUERY_ARG_LIMIT, PAGE);
            args.putInt(ContentResolver.QUERY_ARG_OFFSET, offset);
            try (Cursor cursor = resolver.query(IMAGES, new String[]{"_id", "date_modified"}, args, signal)) {
                if (cursor == null) throw new IllegalStateException("Missing media cursor");
                while (cursor.moveToNext() && !signal.isCanceled()) {
                    result.add(new Photo(ContentUris.withAppendedId(IMAGES, cursor.getLong(0)), cursor.getLong(1)));
                }
            } catch (RuntimeException failure) {
                if (!signal.isCanceled()) activity.runOnUiThread(() -> finishPage(signal, null));
                return;
            }
            activity.runOnUiThread(() -> finishPage(signal, result));
        });
    }

    private void finishPage(CancellationSignal signal, List<Photo> result) {
        if (query != signal || !visible()) return;
        query = null;
        loading.setVisibility(View.GONE);
        if (result == null) {
            clear();
            showNotice(R.string.gallery_error, R.string.chat_retry, this::refresh);
            return;
        }
        end = result.size() < PAGE;
        int start = photos.size();
        photos.addAll(result);
        if (photos.isEmpty()) {
            showNotice(R.string.gallery_empty, 0, null);
        } else {
            grid.setVisibility(View.VISIBLE);
            tiles.notifyItemRangeInserted(start, result.size());
        }
    }

    private void clear() {
        if (query != null) query.cancel();
        query = null;
        end = false;
        selected = RecyclerView.NO_POSITION;
        confirm.setVisibility(View.GONE);
        grid.setVisibility(View.GONE);
        int count = photos.size();
        photos.clear();
        if (count > 0) tiles.notifyItemRangeRemoved(0, count);
    }

    void hide() {
        if (!visible()) return;
        back.remove();
        panel.setVisibility(View.GONE);
        clear();
        grid.setAdapter(null);
    }

    @Override public void close() {
        hide();
        if (launcher != null) launcher.unregister();
        root.removeOnLayoutChangeListener(resize);
    }

    private int dp(int value) { return Math.round(value * activity.getResources().getDisplayMetrics().density); }

    private static final class Photo {
        final Uri uri;
        final long modified;
        Photo(Uri uri, long modified) { this.uri = uri; this.modified = modified; }
    }

    private final class Tile extends RecyclerView.ViewHolder {
        final ImageView image = new ImageView(activity);
        final TextView check = new TextView(activity);
        Tile(FrameLayout frame) {
            super(frame);
            frame.setPadding(dp(1), dp(1), dp(1), dp(1));
            image.setScaleType(ImageView.ScaleType.CENTER_CROP);
            frame.addView(image, -1, -1);
            check.setGravity(Gravity.CENTER);
            check.setTextColor(Color.WHITE);
            check.setTextSize(16);
            check.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(dp(25), dp(25), Gravity.END | Gravity.TOP);
            params.setMargins(dp(8), dp(8), dp(8), dp(8));
            frame.addView(check, params);
            frame.setOnClickListener(v -> {
                int position = getBindingAdapterPosition();
                if (position == RecyclerView.NO_POSITION) return;
                int old = selected;
                selected = old == position ? RecyclerView.NO_POSITION : position;
                if (old >= 0) tiles.notifyItemChanged(old);
                if (selected >= 0) tiles.notifyItemChanged(selected);
                confirm.setVisibility(selected >= 0 ? View.VISIBLE : View.GONE);
                more.setVisibility(partial && selected < 0 ? View.VISIBLE : View.GONE);
            });
        }

        void bind(Photo photo, int position) {
            boolean chosen = selected == position;
            itemView.setSelected(chosen);
            itemView.setContentDescription(activity.getString(R.string.gallery_photo, position + 1));
            GradientDrawable circle = new GradientDrawable();
            circle.setShape(GradientDrawable.OVAL);
            circle.setColor(chosen ? activity.getColor(R.color.messy_brand_blue) : 0x55000000);
            circle.setStroke(dp(2), Color.WHITE);
            check.setBackground(circle);
            check.setText(chosen ? "\u2713" : "");
            image.setAlpha(chosen ? .65f : 1f);
            Glide.with(activity).load(photo.uri).signature(new ObjectKey(photo.modified))
                    .diskCacheStrategy(com.bumptech.glide.load.engine.DiskCacheStrategy.NONE)
                    .centerCrop().dontAnimate().into(image);
        }
    }

    private final class Tiles extends RecyclerView.Adapter<Tile> {
        @NonNull @Override public Tile onCreateViewHolder(@NonNull ViewGroup parent, int type) {
            FrameLayout square = new FrameLayout(activity) {
                @Override protected void onMeasure(int width, int height) {
                    super.onMeasure(width, MeasureSpec.makeMeasureSpec(MeasureSpec.getSize(width), MeasureSpec.EXACTLY));
                }
            };
            square.setLayoutParams(new RecyclerView.LayoutParams(-1, -2));
            return new Tile(square);
        }
        @Override public void onBindViewHolder(@NonNull Tile tile, int position) {
            tile.bind(photos.get(position), position);
        }
        @Override public void onViewRecycled(@NonNull Tile tile) {
            Glide.with(activity.getApplicationContext()).clear(tile.image);
        }
        @Override public int getItemCount() { return photos.size(); }
    }
}
