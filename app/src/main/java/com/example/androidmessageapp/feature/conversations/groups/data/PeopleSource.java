package com.example.androidmessageapp.feature.conversations.groups.data;

import com.example.androidmessageapp.core.contracts.*;
import com.example.androidmessageapp.data.social.model.*;

/** N3 may adapt its existing user-search repository; no account/friend implementation in Social. */
public interface PeopleSource { Subscription search(String q, String cursor, Callback<Page<UserPublic>> callback); }
