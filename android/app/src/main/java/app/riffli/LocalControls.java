package app.riffli;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.text.InputFilter;
import android.widget.*;

import java.util.*;

/** The installed-app inventory never crosses the native bridge. Preferences are account scoped. */
final class LocalControls {
    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("riffControls", 0);
    }

    static String key(Context c, String name) {
        return c.getSharedPreferences("riff", 0).getString("userId", "") + ":" + name;
    }

    static boolean marked(Context c, String pkg) {
        return prefs(c).getStringSet(key(c, "dating"), Collections.emptySet()).contains(pkg);
    }

    static String interests(Context c) {
        return prefs(c).getString(key(c, "interests"), "");
    }

    static void interests(Activity a, String user) {
        EditText text = new EditText(a);
        text.setHint("Hiking, dogs, Gujarati music…");
        text.setMinLines(2);
        text.setMaxLines(5);
        text.setFilters(new InputFilter[] {new InputFilter.LengthFilter(350)});
        String key = user + ":interests";
        text.setText(prefs(a).getString(key, ""));
        new AlertDialog.Builder(a)
                .setTitle("My interests")
                .setMessage(
                        "Used for dating advice when you ask. Leave blank to clear. Avoid private"
                            + " details.")
                .setView(text)
                .setNegativeButton("Cancel", null)
                .setPositiveButton(
                        "Save",
                        (d, n) ->
                                prefs(a).edit()
                                        .putString(key, text.getText().toString().trim())
                                        .apply())
                .show();
    }

    static void select(Activity a, String user) {
        new Thread(
                        () -> {
                            PackageManager pm = a.getPackageManager();
                            Map<String, String> labels = new HashMap<>();
                            try {
                                for (ResolveInfo r :
                                        pm.queryIntentActivities(
                                                new Intent(Intent.ACTION_MAIN)
                                                        .addCategory(Intent.CATEGORY_LAUNCHER),
                                                0)) {
                                    String pkg = r.activityInfo.packageName;
                                    if (pkg.equals(a.getPackageName()) || !AppRules.eligible(pkg))
                                        continue;
                                    labels.put(pkg, r.loadLabel(pm).toString());
                                }
                            } catch (RuntimeException ignored) {
                            }
                            List<String> ids = new ArrayList<>(labels.keySet());
                            ids.sort(
                                    Comparator.comparing(
                                            id -> labels.get(id).toLowerCase(Locale.ROOT)));
                            String key = user + ":dating";
                            Set<String> checked =
                                    new HashSet<>(
                                            prefs(a).getStringSet(key, Collections.emptySet()));
                            boolean[] selected = new boolean[ids.size()];
                            String[] titles = new String[ids.size()];
                            for (int i = 0; i < ids.size(); i++) {
                                selected[i] = checked.contains(ids.get(i));
                                titles[i] = labels.get(ids.get(i)) + "\n" + ids.get(i);
                            }
                            a.runOnUiThread(
                                    () -> {
                                        if (a.isFinishing() || a.isDestroyed()) return;
                                        if (ids.isEmpty()) {
                                            Toast.makeText(
                                                            a,
                                                            "No eligible apps found.",
                                                            Toast.LENGTH_LONG)
                                                    .show();
                                            return;
                                        }
                                        new AlertDialog.Builder(a)
                                                .setTitle("Add to Other dating")
                                                .setMultiChoiceItems(
                                                        titles,
                                                        selected,
                                                        (dialog, index, on) -> {
                                                            if (on) checked.add(ids.get(index));
                                                            else checked.remove(ids.get(index));
                                                        })
                                                .setPositiveButton(
                                                        "Save",
                                                        (dialog, n) -> {
                                                            prefs(a).edit()
                                                                    .putStringSet(key, checked)
                                                                    .apply();
                                                            if (RiffAccessibilityService.instance
                                                                    != null)
                                                                RiffAccessibilityService.instance
                                                                        .refreshWindow();
                                                            Toast.makeText(
                                                                            a,
                                                                            "Saved on this phone."
                                                                                + " Keep Other"
                                                                                + " dating"
                                                                                + " enabled.",
                                                                            Toast.LENGTH_LONG)
                                                                    .show();
                                                        })
                                                .setNegativeButton("Cancel", null)
                                                .show();
                                    });
                        },
                        "RiffAppPicker")
                .start();
    }
}
