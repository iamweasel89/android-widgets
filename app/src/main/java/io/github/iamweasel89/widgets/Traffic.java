package io.github.iamweasel89.widgets;

import android.app.AppOpsManager;
import android.app.usage.NetworkStats;
import android.app.usage.NetworkStatsManager;
import android.content.Context;
import android.net.ConnectivityManager;
import android.os.Process;
import android.os.RemoteException;
import android.util.Log;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Locale;

/** How much went through the phone, by its own count: received and sent together, mobile and Wi-Fi apart. */
public final class Traffic {
    static final int DAYS = 7;

    /** The last of the days is today. {@code access} false: the owner has not allowed it yet, and the numbers mean nothing. */
    public record Report(boolean access, LocalDate today, long[] mobile, long[] wifi, long monthMobile, long monthWifi) {
        long todayAll() {
            return mobile[DAYS - 1] + wifi[DAYS - 1];
        }

        static Report closed(LocalDate today) {
            return new Report(false, today, new long[DAYS], new long[DAYS], 0, 0);
        }
    }

    private Traffic() {}

    static boolean allowed(Context context) {
        int mode = context.getSystemService(AppOpsManager.class).unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.getPackageName());
        return mode == AppOpsManager.MODE_ALLOWED;
    }

    static Report read(Context context, LocalDate today, ZoneId zone) {
        if (!allowed(context)) return Report.closed(today);
        NetworkStatsManager stats = context.getSystemService(NetworkStatsManager.class);
        long[] mobile = new long[DAYS];
        long[] wifi = new long[DAYS];
        try {
            for (int i = 0; i < DAYS; i++) {
                LocalDate day = today.minusDays(DAYS - 1 - i);
                mobile[i] = between(stats, ConnectivityManager.TYPE_MOBILE, day, day.plusDays(1), zone);
                wifi[i] = between(stats, ConnectivityManager.TYPE_WIFI, day, day.plusDays(1), zone);
            }
            LocalDate first = today.withDayOfMonth(1);
            return new Report(true, today, mobile, wifi,
                    between(stats, ConnectivityManager.TYPE_MOBILE, first, today.plusDays(1), zone),
                    between(stats, ConnectivityManager.TYPE_WIFI, first, today.plusDays(1), zone));
        } catch (RemoteException | SecurityException error) {
            Log.w("Traffic", "The count of the phone cannot be read: " + error.getMessage());
            return Report.closed(today);
        }
    }

    private static long between(NetworkStatsManager stats, int type, LocalDate from, LocalDate to, ZoneId zone) throws RemoteException {
        // No number of a subscriber: since Android 10 this means all the SIM cards together.
        NetworkStats.Bucket all = stats.querySummaryForDevice(type, null, from.atStartOfDay(zone).toInstant().toEpochMilli(), to.atStartOfDay(zone).toInstant().toEpochMilli());
        return all == null ? 0 : all.getRxBytes() + all.getTxBytes();
    }

    /** Thousands and not 1024, as Android and the operators count. Two parts: the number and what it is of. */
    static String[] say(long bytes) {
        double mega = bytes / 1e6;
        if (mega < 999.5) return new String[] {String.valueOf(Math.round(mega)), "МБ"};
        double giga = bytes / 1e9;
        return new String[] {String.format(Locale.ROOT, giga < 9.995 ? "%.2f" : giga < 99.95 ? "%.1f" : "%.0f", giga).replace('.', ','), "ГБ"};
    }

    /** The same for the last minutes, where tenths of a megabyte matter: next to nothing is not told as nothing. */
    static String[] sayLittle(long bytes) {
        double mega = bytes / 1e6;
        if (bytes <= 0 || mega >= 9.95) return say(Math.max(0, bytes));
        return new String[] {mega < 0.05 ? "<0,1" : String.format(Locale.ROOT, "%.1f", mega).replace('.', ','), "МБ"};
    }
}
