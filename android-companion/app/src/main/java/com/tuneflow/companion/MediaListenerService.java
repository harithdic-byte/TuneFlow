package com.tuneflow.companion;

import android.service.notification.NotificationListenerService;

/**
 * Empty on purpose: its only job is to be an enabled notification listener, which is what Android requires
 * before an app may call MediaSessionManager.getActiveSessions(). While it is bound the local bridge runs.
 */
public final class MediaListenerService extends NotificationListenerService {
    @Override
    public void onListenerConnected() {
        super.onListenerConnected();
        Bridge.start(getApplicationContext());
        Bridge.onListenerConnected();
        BridgeService.start(getApplicationContext());
    }

    @Override
    public void onCreate() {
        super.onCreate();
        Bridge.start(getApplicationContext());
    }
}
