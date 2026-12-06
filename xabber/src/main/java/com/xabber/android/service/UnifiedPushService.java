package com.xabber.android.service;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.SystemClock;

import com.xabber.android.utils.Utils;

import org.unifiedpush.android.connector.FailedReason;
import org.unifiedpush.android.connector.PushService;
import org.unifiedpush.android.connector.UnifiedPush;
import org.unifiedpush.android.connector.data.PushEndpoint;
import org.unifiedpush.android.connector.data.PushMessage;

import java.util.Objects;
import java.util.UUID;

public final class UnifiedPushService extends PushService {
    private static volatile long lastWakeAt = -60_000;

    public static boolean wasRecentlyWoken() {
        return SystemClock.elapsedRealtime() - lastWakeAt < 60_000;
    }

    private static final String PREFERENCES = "unified_push_registration";
    private static final String INSTANCE = "xabber-ng";
    private static final String ENABLED = "enabled";
    private static final String ENDPOINT = "endpoint";
    private static final String FAILED = "failed";
    private static final String ENDPOINT_REVISION = "endpoint_revision";

    public static String getEndpoint(Context context) {
        return UnifiedPush.getAckDistributor(context) == null ? null : registration(context).getString(ENDPOINT, null);
    }

    static String getEndpointRevision(Context context) {
        return getEndpoint(context) == null ? null : registration(context).getString(ENDPOINT_REVISION, null);
    }

    public enum RegistrationState { OFF, WAITING, AVAILABLE, FAILED, DISTRIBUTOR_UNAVAILABLE }

    public static RegistrationState getRegistrationState(Context context) {
        SharedPreferences state = registration(context);
        if (!state.getBoolean(ENABLED, false)) return RegistrationState.OFF;
        if (UnifiedPush.getSavedDistributor(context) == null) return RegistrationState.DISTRIBUTOR_UNAVAILABLE;
        if (getEndpoint(context) != null) return RegistrationState.AVAILABLE;
        return state.getBoolean(FAILED, false) ? RegistrationState.FAILED : RegistrationState.WAITING;
    }

    public static boolean register(Context context, String distributor) {
        if (!UnifiedPush.getDistributors(context).contains(distributor)) {
            return false;
        }
        UnifiedPush.saveDistributor(context, distributor);
        registration(context).edit().putBoolean(ENABLED, true).remove(ENDPOINT).remove(FAILED).apply();
        UnifiedPush.register(context, INSTANCE, "Xabber NG", null);
        return true;
    }

    public static void unregister(Context context) {
        registration(context).edit().clear().apply();
        UnifiedPush.unregisterApp(context, INSTANCE);
    }

    private static SharedPreferences registration(Context context) {
        return context.getSharedPreferences(PREFERENCES, MODE_PRIVATE);
    }

    @Override
    public void onNewEndpoint(PushEndpoint endpoint, String instance) {
        if (INSTANCE.equals(instance) && registration(this).getBoolean(ENABLED, false)) {
            SharedPreferences state = registration(this);
            String url = endpoint.getUrl();
            SharedPreferences.Editor update = state.edit().putString(ENDPOINT, url).remove(FAILED);
            if (!Objects.equals(url, state.getString(ENDPOINT, null)) || !state.contains(ENDPOINT_REVISION)) {
                update.putString(ENDPOINT_REVISION, UUID.randomUUID().toString());
            }
            update.apply();
        }
    }

    @Override
    public void onMessage(PushMessage message, String instance) {
        SharedPreferences state = registration(this);
        if (INSTANCE.equals(instance) && state.getBoolean(ENABLED, false) && state.contains(ENDPOINT)) {
            lastWakeAt = SystemClock.elapsedRealtime();
            Utils.startForegroundServiceSafely(this, XabberService.createIntent(this));
        }
    }

    @Override
    public void onRegistrationFailed(FailedReason reason, String instance) {
        if (INSTANCE.equals(instance)) {
            registration(this).edit().remove(ENDPOINT).putBoolean(FAILED, true).apply();
        }
    }

    @Override
    public void onUnregistered(String instance) {
        if (INSTANCE.equals(instance)) {
            registration(this).edit().remove(ENDPOINT).putBoolean(FAILED, true).apply();
        }
    }
}
