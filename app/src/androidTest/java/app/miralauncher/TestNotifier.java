package app.miralauncher;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * Stands in for an app with notifications: posts as many as it is told to. It runs in the tests' own app, which can be paused, unlike the shell's.
 * That has nothing of Kotlin in it, so this is Java.
 */
public class TestNotifier extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        NotificationManager m = c.getSystemService(NotificationManager.class);
        m.createNotificationChannel(new NotificationChannel("test", "Test", NotificationManager.IMPORTANCE_DEFAULT));
        for (int n = 1; n <= i.getIntExtra("count", 0); n++)
            m.notify(n, new Notification.Builder(c, "test").setSmallIcon(android.R.drawable.ic_dialog_info).setContentTitle("Test " + n).setContentText("Number " + n).build());
        setResultData("posted by " + c.getPackageName() + ", allowed: " + m.areNotificationsEnabled());
    }
}
