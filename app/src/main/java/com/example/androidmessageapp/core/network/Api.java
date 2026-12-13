package com.example.androidmessageapp.core.network;

import org.json.JSONObject;

public interface Api {
    public Task request(String method, String path, JSONObject body, boolean authenticated, Callback callback);

    public static interface Task {
        public void cancel();
    }

    public static interface Callback {
        public void complete(Object data, ApiFailure error);
    }
}

