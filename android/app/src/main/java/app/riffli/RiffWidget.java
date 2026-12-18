package app.riffli;

import android.appwidget.*;
import android.content.*;
import android.service.quicksettings.TileService;
import android.widget.RemoteViews;

public final class RiffWidget extends AppWidgetProvider {
    @Override
    public void onUpdate(Context c, AppWidgetManager m, int[] ids) {
        render(c, m, ids);
    }

    private static void render(Context c, AppWidgetManager m, int[] ids) {
        if (ids.length == 0) return;
        RemoteViews card = new RemoteViews(c.getPackageName(), R.layout.riff_widget);
        card.setImageViewResource(
                R.id.riffIcon,
                RiffBubbleService.running ? R.drawable.riff_arrow : R.drawable.riff_bloom);
        card.setTextViewText(R.id.riffState, RiffBubbleService.running ? "Turn off" : "Turn on");
        card.setOnClickPendingIntent(R.id.riffCard, RiffToggleActivity.toggle(c));
        m.updateAppWidget(ids, card);
    }

    static void refresh(Context c) {
        try {
            AppWidgetManager m = AppWidgetManager.getInstance(c);
            if (m != null) render(c, m, m.getAppWidgetIds(new ComponentName(c, RiffWidget.class)));
            TileService.requestListeningState(c, new ComponentName(c, RiffTile.class));
        } catch (RuntimeException ignored) {
        }
    }
}
