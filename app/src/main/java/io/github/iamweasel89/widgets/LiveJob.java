package io.github.iamweasel89.widgets;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.os.PowerManager;
import android.os.SystemClock;
import android.util.Log;

/**
 * The live line: for five minutes after a touch the widget is drawn anew every few seconds with what went in the last thirty. Falls
 * asleep by itself, and at once when the screen goes dark. A job, because Android freezes a program that has nothing of the kind.
 */
public final class LiveJob extends JobService {
    static final long WINDOW = 30 * Recent.SECOND;
    private static final long AWAKE = 5 * Recent.MINUTE;
    private static final long STEP = 3 * Recent.SECOND;
    // The marks go to the file, and the count by the day is asked again, only so often.
    private static final long SETTLE = 30 * Recent.SECOND;
    private static final int ID = 1;

    private static final Object LOCK = new Object();
    // The running one; a touch meanwhile only gives it more time.
    private static LiveJob running;
    private static long until;

    private boolean stopped;

    static void start(Context context) {
        synchronized (LOCK) {
            until = SystemClock.elapsedRealtime() + AWAKE;
            if (running != null) return;
        }
        JobScheduler jobs = context.getSystemService(JobScheduler.class);
        // Out of the day's share of quick jobs: an ordinary one starts a little later.
        if (jobs.schedule(job(context, true)) != JobScheduler.RESULT_SUCCESS) jobs.schedule(job(context, false));
    }

    static JobInfo job(Context context, boolean quick) {
        return new JobInfo.Builder(ID, new ComponentName(context, LiveJob.class)).setExpedited(quick).build();
    }

    @Override
    public boolean onStartJob(JobParameters job) {
        synchronized (LOCK) {
            running = this;
        }
        new Thread(() -> {
            try {
                live();
            } catch (RuntimeException error) {
                Log.e("LiveJob", "The live line has stopped", error);
            } finally {
                synchronized (LOCK) {
                    if (running == this) running = null;
                }
                TrafficWidget.draw(this, null, true);
                jobFinished(job, false);
            }
        }, "live").start();
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters job) {
        synchronized (LOCK) {
            stopped = true;
            LOCK.notifyAll();
        }
        return false;
    }

    private void live() {
        PowerManager power = getSystemService(PowerManager.class);
        Recent line = new Recent();
        long settled = SystemClock.elapsedRealtime();
        while (power.isInteractive()) {
            long now = SystemClock.elapsedRealtime();
            boolean settle = now - settled >= SETTLE;
            if (settle) settled = now;
            line.add(Counters.mark(this, settle));
            TrafficWidget.draw(this, line.spanSoFar(WINDOW), settle);
            if (!rest()) break;
        }
        Counters.mark(this, true);
    }

    /** False: it is time to sleep. */
    private boolean rest() {
        synchronized (LOCK) {
            long end = SystemClock.elapsedRealtime() + STEP;
            while (!stopped) {
                long now = SystemClock.elapsedRealtime();
                if (now >= until) {
                    // From here a touch begins anew.
                    if (running == this) running = null;
                    return false;
                }
                if (now >= end) return true;
                try {
                    LOCK.wait(end - now);
                } catch (InterruptedException stop) {
                    return false;
                }
            }
            return false;
        }
    }
}
