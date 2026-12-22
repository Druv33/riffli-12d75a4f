package app.riffli;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Calendar;

/** Schedules native Android notifications for People Memory reminders with automatic age/year calculation. */
final class ReminderScheduler {
    private static final String PREFS = "riff_reminders";
    private static final String KEY_LIST = "items_json";

    static void syncAll(Context context, JSONArray items) {
        if (context == null) return;
        SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        cancelStored(context, prefs);
        JSONArray safe = items != null ? items : new JSONArray();
        prefs.edit().putString(KEY_LIST, safe.toString()).apply();
        scheduleArray(context, safe);
    }

    static void rescheduleStored(Context context) {
        if (context == null) return;
        SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String raw = prefs.getString(KEY_LIST, "[]");
        try {
            scheduleArray(context, new JSONArray(raw));
        } catch (Exception ignored) {
        }
    }

    private static void cancelStored(Context context, SharedPreferences prefs) {
        AlarmManager am = context.getSystemService(AlarmManager.class);
        if (am == null) return;
        try {
            JSONArray prev = new JSONArray(prefs.getString(KEY_LIST, "[]"));
            for (int i = 0; i < prev.length(); i++) {
                JSONObject o = prev.optJSONObject(i);
                if (o == null) continue;
                String id = o.optString("id", "rem_" + i);
                PendingIntent pi = buildPending(context, id, "", "");
                am.cancel(pi);
            }
        } catch (Exception ignored) {
        }
    }

    private static void scheduleArray(Context context, JSONArray arr) {
        AlarmManager am = context.getSystemService(AlarmManager.class);
        if (am == null || arr == null) return;
        long now = System.currentTimeMillis();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) continue;
            String id = o.optString("id", "rem_" + i);
            String name = o.optString("name", "").trim();
            String type = o.optString("type", "Reminder").trim();
            String date = o.optString("date", "").trim(); // YYYY-MM-DD
            String time = o.optString("time", "09:00").trim(); // HH:MM
            boolean yearly = "yearly".equalsIgnoreCase(o.optString("repeat", "once"));
            String note = o.optString("note", "").trim();

            String[] dParts = date.split("-");
            if (dParts.length != 3) continue;
            int origYear, month, day;
            try {
                origYear = Integer.parseInt(dParts[0]);
                month = Integer.parseInt(dParts[1]) - 1; // Calendar 0-based
                day = Integer.parseInt(dParts[2]);
            } catch (NumberFormatException e) {
                continue;
            }
            int hour = 9, minute = 0;
            String[] tParts = time.split(":");
            if (tParts.length >= 2) {
                try {
                    hour = Math.max(0, Math.min(23, Integer.parseInt(tParts[0])));
                    minute = Math.max(0, Math.min(59, Integer.parseInt(tParts[1])));
                } catch (NumberFormatException ignored) {
                }
            }

            Calendar target = Calendar.getInstance();
            target.set(Calendar.SECOND, 0);
            target.set(Calendar.MILLISECOND, 0);
            if (yearly) {
                int currentYear = target.get(Calendar.YEAR);
                target.set(Calendar.YEAR, currentYear);
                target.set(Calendar.MONTH, month);
                target.set(Calendar.DAY_OF_MONTH, day);
                target.set(Calendar.HOUR_OF_DAY, hour);
                target.set(Calendar.MINUTE, minute);
                if (target.getTimeInMillis() <= now + 15_000L) {
                    target.set(Calendar.YEAR, currentYear + 1);
                }
            } else {
                target.set(Calendar.YEAR, origYear);
                target.set(Calendar.MONTH, month);
                target.set(Calendar.DAY_OF_MONTH, day);
                target.set(Calendar.HOUR_OF_DAY, hour);
                target.set(Calendar.MINUTE, minute);
                if (target.getTimeInMillis() <= now + 5_000L) {
                    continue; // Past one-time reminder
                }
            }

            int fireYear = target.get(Calendar.YEAR);
            int yearsDiff = fireYear - origYear;
            String title;
            String body;
            if ("Birthday".equalsIgnoreCase(type)) {
                title = "🎂 " + (name.isEmpty() ? "Birthday Reminder" : name + "'s Birthday Today!");
                String agePart = yearsDiff > 0 ? "Turns " + yearsDiff + " today! " : "Happy Birthday! ";
                body = agePart + (note.isEmpty() ? "Tap to send a wish with Riffli." : note);
            } else if ("Anniversary".equalsIgnoreCase(type)) {
                title = "💐 " + (name.isEmpty() ? "Anniversary Today!" : name + " — Anniversary Today!");
                String yrPart = yearsDiff > 0 ? yearsDiff + " years today! " : "";
                body = yrPart + (note.isEmpty() ? "Tap to send a thoughtful message." : note);
            } else if ("Festival".equalsIgnoreCase(type)) {
                title = "🎉 " + (name.isEmpty() ? "Festival Today!" : name + " Today!");
                body = note.isEmpty() ? "Festival reminder from your Riffli memory." : note;
            } else {
                title = "🔔 " + (name.isEmpty() ? type : name + " · " + type);
                body = note.isEmpty() ? "Scheduled memory reminder." : note;
            }

            PendingIntent pi = buildPending(context, id, title, body);
            try {
                if (Build.VERSION.SDK_INT >= 23) {
                    am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, target.getTimeInMillis(), pi);
                } else {
                    am.set(AlarmManager.RTC_WAKEUP, target.getTimeInMillis(), pi);
                }
            } catch (SecurityException ignored) {
            }
        }
    }

    private static PendingIntent buildPending(Context context, String id, String title, String body) {
        Intent i = new Intent(context, ReminderReceiver.class);
        i.setAction(ReminderReceiver.ACTION_FIRE);
        i.putExtra("id", id);
        i.putExtra("title", title);
        i.putExtra("body", body);
        int reqCode = Math.abs((id != null ? id : "rem").hashCode() % 50000) + 1000;
        return PendingIntent.getBroadcast(
                context,
                reqCode,
                i,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }
}
