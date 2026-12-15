package com.example.androidmessageapp.feature.identity.ui;

import com.example.androidmessageapp.feature.identity.AvatarHost;
import android.graphics.Bitmap;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;
import com.example.androidmessageapp.core.network.Api;
import java.util.Objects;

public final class AvatarViewModel
extends ViewModel {
    private final MutableLiveData<Bitmap> image = new MutableLiveData<>();
    private Api.Task task;
    private String id;
    private int version;

    public LiveData<Bitmap> image() {
        return this.image;
    }

    public void load(AvatarHost host, String attachment) {
        if (Objects.equals(this.id, attachment)) {
            return;
        }
        this.id = attachment;
        int expected = ++this.version;
        if (this.task != null) {
            this.task.cancel();
        }
        this.image.setValue(null);
        if (attachment == null) {
            return;
        }
        try {
            this.task = host.loadAvatar(attachment, (data, error) -> {
                if (expected == this.version) {
                    this.image.setValue(error == null && data instanceof Bitmap ? (Bitmap)data : null);
                }
            });
        }
        catch (IllegalArgumentException illegalArgumentException) {
            this.image.setValue(null);
        }
    }

    protected void onCleared() {
        ++this.version;
        if (this.task != null) {
            this.task.cancel();
        }
    }
}

