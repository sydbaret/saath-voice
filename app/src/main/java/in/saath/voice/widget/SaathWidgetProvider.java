package in.saath.voice.widget;

import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.Context;
import android.content.Intent;
import android.app.PendingIntent;
import android.widget.RemoteViews;
import androidx.core.content.ContextCompat;
import in.saath.voice.R;

public class SaathWidgetProvider extends AppWidgetProvider {
    public static final String ACTION_WIDGET_TAP = "in.saath.voice.WIDGET_TAP";

    @Override
    public void onUpdate(Context context, AppWidgetManager appWidgetManager, int[] appWidgetIds) {
        for (int appWidgetId : appWidgetIds) {
            RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.widget_microphone);
            Intent tapIntent = new Intent(context, VoiceWidgetActivity.class);
            tapIntent.setAction(ACTION_WIDGET_TAP);
            PendingIntent pendingIntent = PendingIntent.getActivity(context, 0, tapIntent, PendingIntent.FLAG_IMMUTABLE);
            views.setOnClickPendingIntent(R.id.widget_mic_button, pendingIntent);
            appWidgetManager.updateAppWidget(appWidgetId, views);
        }
    }

    @Override
    public void onEnabled(Context context) {
        // No background processing
    }

    @Override
    public void onDisabled(Context context) {
        // No background processing
    }
}
