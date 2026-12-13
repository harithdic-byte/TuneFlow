package com.tuneflow.companion;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Setup + live status screen. Shows exactly what the bridge currently reads (or why it cannot). */
public final class MainActivity extends Activity {
    private TextView status;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            refresh();
            ui.postDelayed(this, 1000);
        }
    };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (android.os.Build.VERSION.SDK_INT >= 33
            && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[] { android.Manifest.permission.POST_NOTIFICATIONS }, 1);
        }
        BridgeService.start(getApplicationContext());
        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, pad, pad, pad);

        TextView title = new TextView(this);
        title.setText("TuneFlow Companion");
        title.setTextSize(22);
        root.addView(title);

        TextView how = new TextView(this);
        how.setText("Reads the song playing in Spotify (free account is fine) or any music app, and serves it to the "
            + "TuneFlow Minecraft mod on this device only (127.0.0.1:" + Bridge.PORT + ").\n\n"
            + "1. Tap \"Notification access\" and enable TuneFlow Companion.\n"
            + "   Android 13+: if it is greyed out, open App info > menu (3 dots) > \"Allow restricted settings\" first.\n"
            + "2. Tap \"Battery optimisation\" and allow it to run unrestricted so Android does not stop it.\n"
            + "3. Start Minecraft with TuneFlow. Keep Spotify playing in the background.");
        how.setPadding(0, pad / 2, 0, pad / 2);
        root.addView(how);

        Button access = new Button(this);
        access.setText("Notification access");
        access.setOnClickListener(v -> startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)));
        root.addView(access);

        Button battery = new Button(this);
        battery.setText("Battery optimisation");
        battery.setOnClickListener(v -> {
            try { startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)); }
            catch (Exception e) { startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName()))); }
        });
        root.addView(battery);

        status = new TextView(this);
        status.setGravity(Gravity.START);
        status.setPadding(0, pad, 0, 0);
        status.setTextIsSelectable(true);
        root.addView(status);

        ScrollView sv = new ScrollView(this);
        sv.addView(root);
        setContentView(sv);
    }

    @Override protected void onResume() { super.onResume(); Bridge.start(getApplicationContext()); BridgeService.start(getApplicationContext()); ui.post(tick); }
    @Override protected void onPause() { super.onPause(); ui.removeCallbacks(tick); }

    private boolean accessGranted() {
        String flat = Settings.Secure.getString(getContentResolver(), "enabled_notification_listeners");
        return flat != null && flat.contains(getPackageName());
    }

    private void refresh() {
        final boolean acc = accessGranted();
        new Thread(() -> {
            StringBuilder sb = new StringBuilder();
            sb.append("Notification access: ").append(acc ? "GRANTED" : "NOT granted").append('\n');
            for (String l : Bridge.describe()) sb.append(l).append('\n');
            sb.append("\nDiagnostics (real tests, each stage separate):\n");
            for (String l : Bridge.diagnose()) sb.append(l).append('\n');
            sb.append("\nLive reading:\n").append(Bridge.snapshotJson());
            ui.post(() -> status.setText(sb.toString()));
        }).start();
    }
}
