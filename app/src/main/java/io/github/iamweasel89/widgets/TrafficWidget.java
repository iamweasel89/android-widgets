package io.github.iamweasel89.widgets;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.util.Log;
import android.widget.RemoteViews;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;

/** The widget: drawn anew every half an hour, at a touch, and when its size changes. Between that nothing of it runs. */
public final class TrafficWidget extends AppWidgetProvider {
    @Override
    public void onUpdate(Context context, AppWidgetManager manager, int[] ids) {
        refresh(context, manager, ids);
    }

    @Override
    public void onAppWidgetOptionsChanged(Context context, AppWidgetManager manager, int id, Bundle options) {
        refresh(context, manager, new int[] {id});
    }

    /** Tells the widgets that stand on the screen to draw themselves again. */
    static void refreshAll(Context context) {
        context.sendBroadcast(updateOf(context));
    }

    private static Intent updateOf(Context context) {
        int[] ids = AppWidgetManager.getInstance(context).getAppWidgetIds(new ComponentName(context, TrafficWidget.class));
        return new Intent(context, TrafficWidget.class).setAction(AppWidgetManager.ACTION_APPWIDGET_UPDATE).putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids);
    }

    private void refresh(Context context, AppWidgetManager manager, int[] ids) {
        PendingResult result = goAsync();
        new Thread(() -> {
            try {
                Traffic.Report traffic = Traffic.read(context, LocalDate.now(), ZoneId.systemDefault());
                ShizukuState shizuku = ShizukuState.now(context);
                for (int id : ids) manager.updateAppWidget(id, view(context, manager.getAppWidgetOptions(id), traffic, shizuku));
            } catch (RuntimeException error) {
                // The picture that was there stays, with its old time on it.
                Log.e("TrafficWidget", "Not drawn", error);
            } finally {
                result.finish();
            }
        }, "traffic-widget").start();
    }

    private static RemoteViews view(Context context, Bundle options, Traffic.Report traffic, ShizukuState shizuku) {
        float density = context.getResources().getDisplayMetrics().density;
        // Standing: the least width and the greatest height are the real ones.
        int width = Math.max(180, options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 320));
        int height = Math.max(100, options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 170));
        RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.widget);
        views.setImageViewBitmap(R.id.face, new Face(Look.of(context), density).draw(Math.round(width * density), Math.round(height * density), traffic, shizuku, LocalTime.now()));
        views.setContentDescription(R.id.face, describe(traffic, shizuku));

        PendingIntent again = traffic.access()
                ? PendingIntent.getBroadcast(context, 1, updateOf(context), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE)
                : PendingIntent.getActivity(context, 2, new Intent(context, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        views.setOnClickPendingIntent(R.id.refresh, again);
        Intent open = context.getPackageManager().getLaunchIntentForPackage(ShizukuState.PACKAGE);
        views.setOnClickPendingIntent(R.id.shizuku, shizuku == ShizukuState.STOPPED && open != null ? PendingIntent.getActivity(context, 3, open, PendingIntent.FLAG_IMMUTABLE) : again);
        return views;
    }

    static String describe(Traffic.Report traffic, ShizukuState shizuku) {
        String count = traffic.access() ? "Сегодня " + String.join(" ", Traffic.say(traffic.todayAll())) : "Нет доступа к счёту трафика";
        return count + switch (shizuku) {
            case RUNNING -> ". Shizuku работает";
            case STOPPED -> ". Shizuku стоит";
            case ABSENT -> "";
        };
    }
}
