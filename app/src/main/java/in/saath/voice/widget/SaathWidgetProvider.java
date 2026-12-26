package in.saath.voice.widget;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.widget.RemoteViews;
import in.saath.voice.R;
import in.saath.voice.language.LanguageManager;
import in.saath.voice.ui.MainActivity;
import java.util.Locale;

public class SaathWidgetProvider extends AppWidgetProvider {
    public static void refresh(Context context) {
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        if (manager == null) return;
        int[] ids = manager.getAppWidgetIds(new ComponentName(context, SaathWidgetProvider.class));
        if (ids.length > 0) update(context, manager, ids);
    }

    @Override
    public void onUpdate(Context context, AppWidgetManager manager, int[] ids) {
        update(context, manager, ids);
    }

    private static void update(Context context, AppWidgetManager manager, int[] ids) {
        RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.widget_microphone);
        // RemoteViews XML is inflated by the launcher, which may use a different language.
        Configuration locale = new Configuration(context.getResources().getConfiguration());
        locale.setLocale(Locale.forLanguageTag(new LanguageManager(context).getCurrentCode()));
        Context localized = context.createConfigurationContext(locale);
        views.setTextViewText(R.id.widget_mic_button, localized.getString(R.string.widget_label));
        views.setContentDescription(R.id.widget_mic_button, localized.getString(R.string.widget_description));
        Intent tap = new Intent(context, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
                .putExtra(MainActivity.EXTRA_START_VOICE, true);
        PendingIntent pending = PendingIntent.getActivity(context, 0, tap,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        views.setOnClickPendingIntent(R.id.widget_mic_button, pending);
        manager.updateAppWidget(ids, views);
    }
}
