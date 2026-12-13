package com.tuneflow.companion;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;

/**
 * Keeps the local bridge alive. Without this the server only lived while the app screen was open or the notification
 * listener happened to be bound; when Android cached/killed the process the mod found nothing on 127.0.0.1:38765
 * ("companion app not running"). A foreground service is the supported way to stay running in the background.
 */
public final class BridgeService extends Service {
    private static final String CHANNEL = "tuneflow_bridge";

    static void start(Context c) {
        try {
            Intent i = new Intent(c, BridgeService.class);
            if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i); else c.startService(i);
        } catch (Exception ignored) { /* background start can be refused; the activity/listener will retry */ }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        Bridge.start(getApplicationContext());
        try {
            NotificationManager nm = getSystemService(NotificationManager.class);
            if (Build.VERSION.SDK_INT >= 26) {
                nm.createNotificationChannel(new NotificationChannel(CHANNEL, "TuneFlow bridge", NotificationManager.IMPORTANCE_MIN));
            }
            PendingIntent pi = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
            Notification n = new Notification.Builder(this, CHANNEL)
                .setContentTitle("TuneFlow bridge running")
                .setContentText("Serving the current song to Minecraft on 127.0.0.1:" + Bridge.PORT)
                .setSmallIcon(android.R.drawable.ic_media_play)
                .setContentIntent(pi)
                .setOngoing(true)
                .build();
            if (Build.VERSION.SDK_INT >= 34) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
            else startForeground(1, n);
        } catch (Exception e) {
            // keep serving even if the notification could not be shown
        }
        return START_STICKY;
    }

    @Override
    public void onTaskRemoved(Intent rootIntent) { start(getApplicationContext()); }

    @Override
    public IBinder onBind(Intent intent) { return null; }
}
