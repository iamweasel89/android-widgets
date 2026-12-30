package io.github.iamweasel89.widgets;

import android.content.Context;
import android.content.pm.PackageManager;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import rikka.shizuku.Shizuku;

/** Whether Shizuku is alive. It is only looked at: no rights are asked of it. */
public enum ShizukuState {
    RUNNING, STOPPED, ABSENT;

    static final String PACKAGE = "moe.shizuku.privileged.api";
    // A program that has just been woken hears from Shizuku a moment later.
    private static final long WAIT_MS = 1500;

    /** Not on the main thread: it may wait. */
    static ShizukuState now(Context context) {
        try {
            context.getPackageManager().getPackageInfo(PACKAGE, 0);
        } catch (PackageManager.NameNotFoundException gone) {
            return ABSENT;
        }
        if (Shizuku.pingBinder()) return RUNNING;
        CountDownLatch heard = new CountDownLatch(1);
        Shizuku.OnBinderReceivedListener listener = heard::countDown;
        Shizuku.addBinderReceivedListenerSticky(listener);
        try {
            heard.await(WAIT_MS, TimeUnit.MILLISECONDS);
        } catch (InterruptedException stop) {
            Thread.currentThread().interrupt();
        } finally {
            Shizuku.removeBinderReceivedListener(listener);
        }
        return Shizuku.pingBinder() ? RUNNING : STOPPED;
    }
}
