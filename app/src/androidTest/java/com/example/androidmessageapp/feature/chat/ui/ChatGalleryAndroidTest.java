package com.example.androidmessageapp.feature.chat.ui;

import android.Manifest;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;
import android.view.View;
import androidx.recyclerview.widget.RecyclerView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;
import com.example.androidmessageapp.R;
import com.example.androidmessageapp.feature.chat.HostActivity;
import java.io.OutputStream;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.Test;
import static org.junit.Assert.*;
import static org.junit.Assume.assumeTrue;

public class ChatGalleryAndroidTest {
    private final Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
    private final AtomicReference<Uri> sent = new AtomicReference<>();
    private final AtomicBoolean files = new AtomicBoolean();
    private ChatGallery gallery;

    private boolean canRead() {
        return context.checkSelfPermission(Build.VERSION.SDK_INT >= 33
                ? Manifest.permission.READ_MEDIA_IMAGES : Manifest.permission.READ_EXTERNAL_STORAGE)
                == PackageManager.PERMISSION_GRANTED;
    }

    private void show(HostActivity activity) {
        View root = activity.getLayoutInflater().inflate(R.layout.chat_surface, null, false);
        activity.setContentView(root);
        gallery = new ChatGallery(activity, root, sent::set, () -> files.set(true));
        gallery.show();
    }

    @Test public void requestDisplaysSystemPhotoPermission() throws Exception {
        assumeTrue(!canRead() && Build.VERSION.SDK_INT >= 33);
        assumeTrue(Build.VERSION.SDK_INT < 34 || context.checkSelfPermission(
                Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) != PackageManager.PERMISSION_GRANTED);
        try (ActivityScenario<HostActivity> screen = ActivityScenario.launch(HostActivity.class)) {
            screen.onActivity(activity -> {
                show(activity);
                activity.findViewById(R.id.gallery_permission).performClick();
            });
            android.app.UiAutomation automation = InstrumentationRegistry.getInstrumentation().getUiAutomation();
            boolean prompt = false;
            for (int i = 0; i < 50 && !prompt; i++) {
                android.view.accessibility.AccessibilityNodeInfo root = automation.getRootInActiveWindow();
                prompt = root != null && String.valueOf(root.getPackageName()).endsWith(".permissioncontroller");
                if (!prompt) Thread.sleep(100);
            }
            assertTrue(prompt);
            automation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK);
            screen.onActivity(activity -> gallery.close());
        }
    }

    @Test public void permissionIsOptionalAndFilesRemainAvailable() {
        assumeTrue(!canRead() && (Build.VERSION.SDK_INT < 34 || context.checkSelfPermission(
                Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) != PackageManager.PERMISSION_GRANTED));
        try (ActivityScenario<HostActivity> screen = ActivityScenario.launch(HostActivity.class)) {
            screen.onActivity(activity -> {
                show(activity);
                assertTrue(activity.findViewById(R.id.gallery_permission).isShown());
                assertFalse(activity.findViewById(R.id.gallery_grid).isShown());
                activity.getOnBackPressedDispatcher().onBackPressed();
                assertFalse(gallery.visible());
                gallery.show();
                activity.findViewById(R.id.gallery_files).performClick();
                assertTrue(files.get());
                assertFalse(gallery.visible());
                assertNull(sent.get());
                gallery.close();
            });
        }
    }

    @Test public void gridRequiresConfirmationAndReturnsMediaStoreUri() throws Exception {
        assumeTrue(canRead());
        ContentResolver resolver = context.getContentResolver();
        ContentValues row = new ContentValues();
        row.put(MediaStore.Images.Media.DISPLAY_NAME, "messy-gallery-test.png");
        row.put(MediaStore.Images.Media.MIME_TYPE, "image/png");
        row.put(MediaStore.Images.Media.IS_PENDING, 1);
        Uri photo = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, row);
        assertNotNull(photo);
        try (ActivityScenario<HostActivity> screen = ActivityScenario.launch(HostActivity.class)) {
            try (OutputStream output = resolver.openOutputStream(photo)) {
                Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, output);
            }
            row.clear();
            row.put(MediaStore.Images.Media.IS_PENDING, 0);
            resolver.update(photo, row, null, null);
            screen.onActivity(this::show);
            AtomicBoolean loaded = new AtomicBoolean();
            for (int i = 0; i < 100 && !loaded.get(); i++) {
                screen.onActivity(activity -> {
                    RecyclerView grid = activity.findViewById(R.id.gallery_grid);
                    loaded.set(grid.getChildCount() > 0);
                });
                if (!loaded.get()) Thread.sleep(50);
            }
            assertTrue(loaded.get());
            screen.onActivity(activity -> {
                RecyclerView grid = activity.findViewById(R.id.gallery_grid);
                View first = grid.getChildAt(0);
                assertEquals(first.getWidth(), first.getHeight());
                first.performClick();
                assertNull(sent.get());
                View send = activity.findViewById(R.id.gallery_send);
                assertTrue(send.isShown());
                first.performClick();
                assertFalse(send.isShown());
                first.performClick();
                send.performClick();
                assertEquals(photo, sent.get());
                assertFalse(gallery.visible());
                gallery.close();
            });
        } finally { resolver.delete(photo, null, null); }
    }
}
