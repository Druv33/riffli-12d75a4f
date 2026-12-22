package app.riffli;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

/** Fires native local notifications for People Memory reminders (Birthdays, Anniversaries, Festivals, Events). */
public final class ReminderReceiver extends BroadcastReceiver {
    static final String ACTION_FIRE = "app.riffli.REMINDER_FIRE";
    static final String CHANNEL_ID = "riff_reminders";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (context == null || intent == null) return;
        String action = intent.getAction();
        if (Intent.ACTION_BOOT_COMPLETED.equals(action)
                || Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)) {
            ReminderScheduler.rescheduleStored(context);
            return;
        }
        if (!ACTION_FIRE.equals(action)) return;

        String id = intent.getStringExtra("id");
        String title = intent.getStringExtra("title");
        String body = intent.getStringExtra("body");
        if (title == null || title.trim().isEmpty()) title = "Riffli Reminder";
        if (body == null || body.trim().isEmpty()) body = "Open Riffli to view your memory.";

        NotificationManager nm = context.getSystemService(NotificationManager.class);
        if (nm != null) {
            if (Build.VERSION.SDK_INT >= 26) {
                NotificationChannel ch =
                        new NotificationChannel(
                                CHANNEL_ID,
                                "Memory reminders",
                                NotificationManager.IMPORTANCE_HIGH);
                ch.setDescription("Birthdays, anniversaries, festivals and custom memory reminders");
                nm.createNotificationChannel(ch);
            }
            Intent open = new Intent(context, MainActivity.class);
            open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            open.putExtra(MainActivity.EXTRA_OPEN_PATH, "/saved");
            int reqCode = id != null ? Math.abs(id.hashCode() % 50000) + 1000 : 1001;
            PendingIntent pi =
                    PendingIntent.getActivity(
                            context,
                            reqCode,
                            open,
                            PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
            Notification.Builder b =
                    Build.VERSION.SDK_INT >= 26
                            ? new Notification.Builder(context, CHANNEL_ID)
                            : new Notification.Builder(context);
            Notification n =
                    b.setSmallIcon(R.drawable.ic_stat_riff)
                            .setContentTitle(title)
                            .setContentText(body)
                            .setStyle(new Notification.BigTextStyle().bigText(body))
                            .setAutoCancel(true)
                            .setContentIntent(pi)
                            .build();
            try {
                nm.notify(reqCode, n);
            } catch (SecurityException ignored) {
            }
        }
        // Reschedule yearly reminders (birthdays, anniversaries, festivals) for next year
        ReminderScheduler.rescheduleStored(context);
    }
}
