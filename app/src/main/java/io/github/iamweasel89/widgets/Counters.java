package io.github.iamweasel89.widgets;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.TrafficStats;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.AtomicFile;
import android.util.Log;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.TreeMap;

/**
 * Reads the running counters of the phone, one interface at a time, and keeps the marks made of them, in the program's own folder.
 *
 * <p>Why not TrafficStats.getMobileRxBytes() and getTotalRxBytes(), by the sources of Android 12 to 16: the first adds up only the
 * mobile networks that are on at the moment, so it falls when one goes off and jumps when it is back; the second adds up everything,
 * the tunnel of a VPN and the phone talking to itself included, so Wi-Fi taken as the difference counts a VPN twice. By interface the
 * bytes are those that went over the air, each once, as in Android's own count by the day.
 */
final class Counters {
    private static final String FILE = "recent.txt";
    // IPv4 over an IPv6-only network is counted on an interface of its own, by this name and the name of the carrier.
    private static final String CLAT = "v4-";

    private static Recent kept;

    private Counters() {}

    /** Reads the counters and adds a mark. {@code save} false: only in memory, for the live line with its many marks. */
    static synchronized Recent.Reading mark(Context context, boolean save) {
        AtomicFile file = new AtomicFile(new File(context.getNoBackupFilesDir(), FILE));
        if (kept == null) kept = load(file);
        Recent.Reading now = read(context, kept.names());
        kept.add(now);
        if (save) save(file, kept);
        return now;
    }

    static synchronized Recent.View view(Recent.Span live) {
        return (kept == null ? new Recent() : kept).view(live);
    }

    @SuppressWarnings("deprecation") // getAllNetworks: the callback that replaces it would have to live all the time.
    private static Recent.Reading read(Context context, Map<String, Recent.Net> met) {
        Map<String, Recent.Net> names = new TreeMap<>(met);
        ConnectivityManager networks = context.getSystemService(ConnectivityManager.class);
        for (Network network : networks.getAllNetworks()) {
            NetworkCapabilities can = networks.getNetworkCapabilities(network);
            LinkProperties link = networks.getLinkProperties(network);
            String name = link == null ? null : link.getInterfaceName();
            if (can == null || name == null) continue;
            Recent.Net net = Recent.Net.of(can.hasTransport(NetworkCapabilities.TRANSPORT_VPN), can.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR),
                    can.hasTransport(NetworkCapabilities.TRANSPORT_WIFI));
            names.putIfAbsent(name, net);
            names.putIfAbsent(CLAT + name, net);
        }
        Map<String, Recent.Counter> counters = new TreeMap<>();
        names.forEach((name, net) -> {
            long in = TrafficStats.getRxBytes(name);
            long out = TrafficStats.getTxBytes(name);
            if (in >= 0 && out >= 0) counters.put(name, new Recent.Counter(net, in + out));
        });
        // After the counters, so that it is never behind their sum.
        long total = TrafficStats.getTotalRxBytes() + TrafficStats.getTotalTxBytes();
        int boot = Settings.Global.getInt(context.getContentResolver(), Settings.Global.BOOT_COUNT, 0);
        return new Recent.Reading(boot, SystemClock.elapsedRealtime(), System.currentTimeMillis(), total, counters);
    }

    private static Recent load(AtomicFile file) {
        try {
            return Recent.read(new String(file.readFully(), StandardCharsets.UTF_8));
        } catch (IOException none) {
            return new Recent();
        }
    }

    private static void save(AtomicFile file, Recent recent) {
        FileOutputStream out = null;
        try {
            out = file.startWrite();
            out.write(recent.write().getBytes(StandardCharsets.UTF_8));
            file.finishWrite(out);
        } catch (IOException error) {
            // They stay in memory; the next mark tries again.
            Log.w("Counters", "The marks are not written: " + error.getMessage());
            if (out != null) file.failWrite(out);
        }
    }
}
