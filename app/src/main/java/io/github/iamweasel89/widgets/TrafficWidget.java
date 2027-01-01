package io.github.iamweasel89.widgets;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.SystemClock;
import android.util.Log;
import android.widget.RemoteViews;

import java.time.LocalDate;
import java.time.ZoneId;

/**
 * The widget: a mark of the counters and a new picture every five minutes while the phone is awake anyway, and at a touch, which also
 * wakes the live line. A sleeping phone is not woken: the counters go on by themselves, and the overdue mark is made when it wakes.
 */
public final class TrafficWidget extends AppWidgetProvider {
    private static final String TICK = "io.github.iamweasel89.widgets.TICK";
    private static final String TOUCH = "io.github.iamweasel89.widgets.TOUCH";

    // The last answers of Android and of Shizuku: too dear to ask for every step of the live line.
    private static Traffic.Report traffic;
    private static ShizukuState shizuku;
    private static Recent.Span live;

    @Override
    public void onReceive(Context context, Intent intent) {
        if (TOUCH.equals(intent.getAction())) {
            LiveJob.start(context);
            refresh(context);
        } else if (TICK.equals(intent.getAction())) {
            refresh(context);
        } else {
            super.onReceive(context, intent);
        }
    }

    /** Also after a boot, an update of the program and once a day: the marks are set going again, if anything has stopped them. */
    @Override
    public void onUpdate(Context context, AppWidgetManager manager, int[] ids) {
        context.getSystemService(AlarmManager.class).setInexactRepeating(AlarmManager.ELAPSED_REALTIME, SystemClock.elapsedRealtime() + Recent.FIVE_MINUTES,
                Recent.FIVE_MINUTES, broadcast(context, TICK));
        refresh(context);
    }

    @Override
    public void onAppWidgetOptionsChanged(Context context, AppWidgetManager manager, int id, Bundle options) {
        refresh(context);
    }

    @Override
    public void onDisabled(Context context) {
        context.getSystemService(AlarmManager.class).cancel(broadcast(context, TICK));
    }

    /** Tells the widgets that stand on the screen to draw themselves again. */
    static void refreshAll(Context context) {
        int[] ids = ids(context);
        if (ids.length == 0) return;
        context.sendBroadcast(new Intent(context, TrafficWidget.class).setAction(AppWidgetManager.ACTION_APPWIDGET_UPDATE).putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids));
    }

    private static int[] ids(Context context) {
        return AppWidgetManager.getInstance(context).getAppWidgetIds(new ComponentName(context, TrafficWidget.class));
    }

    private static PendingIntent broadcast(Context context, String action) {
        return PendingIntent.getBroadcast(context, 1, new Intent(context, TrafficWidget.class).setAction(action), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private void refresh(Context context) {
        PendingResult result = goAsync();
        new Thread(() -> {
            try {
                Counters.mark(context, true);
                draw(context, true);
            } catch (RuntimeException error) {
                // The picture that was there stays.
                Log.e("TrafficWidget", "Not drawn", error);
            } finally {
                result.finish();
            }
        }, "traffic-widget").start();
    }

    /** With the live line as it is to be now; null: it sleeps. */
    static synchronized void draw(Context context, Recent.Span line, boolean ask) {
        live = line;
        draw(context, ask);
    }

    /** From the last mark. {@code ask} false: the days and Shizuku as they were the last time. */
    private static synchronized void draw(Context context, boolean ask) {
        if (ask || traffic == null) {
            traffic = Traffic.read(context, LocalDate.now(), ZoneId.systemDefault());
            shizuku = ShizukuState.now(context);
        }
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        Recent.View recent = Counters.view(live);
        for (int id : ids(context)) manager.updateAppWidget(id, view(context, manager.getAppWidgetOptions(id), traffic, recent, shizuku));
    }

    private static RemoteViews view(Context context, Bundle options, Traffic.Report traffic, Recent.View recent, ShizukuState shizuku) {
        float density = context.getResources().getDisplayMetrics().density;
        // Standing: the least width and the greatest height are the real ones.
        int width = Math.max(180, options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 320));
        int height = Math.max(100, options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 170));
        RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.widget);
        views.setImageViewBitmap(R.id.face, new Face(Look.of(context), density).draw(Math.round(width * density), Math.round(height * density), traffic, recent, shizuku));
        views.setContentDescription(R.id.face, describe(traffic, recent, shizuku));

        PendingIntent again = traffic.access() ? broadcast(context, TOUCH)
                : PendingIntent.getActivity(context, 2, new Intent(context, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        views.setOnClickPendingIntent(R.id.refresh, again);
        Intent open = context.getPackageManager().getLaunchIntentForPackage(ShizukuState.PACKAGE);
        views.setOnClickPendingIntent(R.id.shizuku, shizuku == ShizukuState.STOPPED && open != null ? PendingIntent.getActivity(context, 3, open, PendingIntent.FLAG_IMMUTABLE) : again);
        return views;
    }

    static String describe(Traffic.Report traffic, Recent.View recent, ShizukuState shizuku) {
        String count = traffic.access() ? "Сегодня " + String.join(" ", Traffic.say(traffic.todayAll())) : "Нет доступа к счёту трафика";
        return count + aloud(". За 5 минут", recent.minutes()) + aloud(". За час", recent.hour()) + aloud(". За 6 часов", recent.hours()) + switch (shizuku) {
            case RUNNING -> ". Shizuku работает";
            case STOPPED -> ". Shizuku стоит";
            case ABSENT -> "";
        };
    }

    private static String aloud(String when, Recent.Span span) {
        return span.known() ? when + " мобильная" + aloud(span.mobile()) + ", Wi-Fi" + aloud(span.wifi()) : when + " ещё считаю";
    }

    private static String aloud(Recent.Amount amount) {
        return (amount.sure() ? " " : " примерно ") + String.join(" ", Traffic.sayLittle(amount.bytes()));
    }
}
