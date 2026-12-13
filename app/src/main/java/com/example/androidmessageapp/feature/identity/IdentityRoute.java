package com.example.androidmessageapp.feature.identity;

import android.content.Context;
import android.content.Intent;
import com.example.androidmessageapp.core.contracts.Route;
import com.example.androidmessageapp.core.contracts.RouteRegistry;
import java.util.Objects;

/** Application-scoped entries for the existing identity screens. */
public final class IdentityRoute implements RouteRegistry.Entry {
    static final String NAME = "identity.route";
    static final String USER = "identity.user";
    private final Context application;

    public IdentityRoute(Context context) {
        application = Objects.requireNonNull(context.getApplicationContext());
    }

    public static Intent intent(Context context, Route route) {
        Objects.requireNonNull(route);
        if (route.name != Route.Name.Auth && route.name != Route.Name.Profile && route.name != Route.Name.People)
            throw new IllegalArgumentException("Expected identity route");
        return new Intent(context, IdentityRouteActivity.class)
                .putExtra(NAME, route.name.name()).putExtra(USER, route.id);
    }

    @Override public void open(Route route) {
        application.startActivity(intent(application, route).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }
}
