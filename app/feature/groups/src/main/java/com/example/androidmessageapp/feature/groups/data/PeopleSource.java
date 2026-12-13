package com.example.androidmessageapp.feature.`groups.data;

import com.example.androidmessageapp.foundation.contracts.*;
import com.example.androidmessageapp.feature.n4.model.*;

/** N3 may adapt its existing user-search repository; no account/friend implementation in N4. */
public interface PeopleSource { Subscription search(String q, String cursor, Callback<Page<UserPublic>> callback); }
