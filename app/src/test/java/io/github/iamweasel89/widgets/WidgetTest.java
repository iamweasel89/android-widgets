package io.github.iamweasel89.widgets;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import android.app.AlarmManager;
import android.app.job.JobInfo;
import android.appwidget.AppWidgetManager;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Color;

import org.json.JSONException;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowAlarmManager;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;

/** The words, the look, and the face itself: it is drawn into build/faces to be looked at. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class WidgetTest {
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 30);
    // Invented numbers.
    private static final Traffic.Report USUAL = new Traffic.Report(true, TODAY,
            new long[] {210_000_000L, 90_000_000L, 480_000_000L, 30_000_000L, 350_000_000L, 120_000_000L, 260_000_000L},
            new long[] {900_000_000L, 1_400_000_000L, 300_000_000L, 2_100_000_000L, 700_000_000L, 1_100_000_000L, 980_000_000L},
            6_240_000_000L, 38_700_000_000L);

    private static final Recent.View RECENT = recent(null, span(Recent.FIVE_MINUTES, 300_000, true, 42_000_000, true), span(Recent.HOUR, 18_400_000, true, 365_000_000, true),
            span(Recent.SIX_HOURS, 96_000_000, true, 1_240_000_000, true));
    private static final Recent.View EARLY = recent(null, span(Recent.FIVE_MINUTES, 0, true, 2_300_000, true), none(Recent.HOUR), none(Recent.SIX_HOURS));
    private static final Recent.View ROUGH = recent(null, span(Recent.FIVE_MINUTES, 1_900_000, false, 0, true), span(Recent.HOUR, 128_000_000, false, 20_000, false),
            span(Recent.SIX_HOURS, 12_800_000_000L, true, 888_000_000, false));

    private static Recent.Span span(long length, long mobile, boolean mobileSure, long wifi, boolean wifiSure) {
        return new Recent.Span(length, new Recent.Amount(mobile, mobileSure), new Recent.Amount(wifi, wifiSure));
    }

    private static Recent.Span none(long length) {
        return new Recent.Span(length, null, null);
    }

    private static Recent.View recent(Recent.Span live, Recent.Span minutes, Recent.Span hour, Recent.Span hours) {
        return new Recent.View(TODAY.atTime(LocalTime.of(18, 45)).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(), live, minutes, hour, hours);
    }

    private static Recent.View live(long seconds) {
        return recent(span(seconds * Recent.SECOND, 120_000, true, 6_800_000, true), RECENT.minutes(), RECENT.hour(), RECENT.hours());
    }

    private final Context context = RuntimeEnvironment.getApplication();

    @Test
    public void saysAmountsAsTheOperatorsDo() {
        assertArrayEquals(new String[] {"0", "МБ"}, Traffic.say(0));
        assertArrayEquals(new String[] {"999", "МБ"}, Traffic.say(999_400_000L));
        assertArrayEquals(new String[] {"1,00", "ГБ"}, Traffic.say(999_600_000L));
        assertArrayEquals(new String[] {"9,99", "ГБ"}, Traffic.say(9_994_000_000L));
        assertArrayEquals(new String[] {"38,7", "ГБ"}, Traffic.say(38_700_000_000L));
        assertArrayEquals(new String[] {"120", "ГБ"}, Traffic.say(120_000_000_000L));
        assertArrayEquals(new String[] {"0", "МБ"}, Traffic.sayLittle(0));
        assertArrayEquals(new String[] {"<0,1", "МБ"}, Traffic.sayLittle(1));
        assertArrayEquals(new String[] {"0,3", "МБ"}, Traffic.sayLittle(300_000));
        assertArrayEquals(new String[] {"9,9", "МБ"}, Traffic.sayLittle(9_940_000));
        assertArrayEquals(new String[] {"10", "МБ"}, Traffic.sayLittle(9_960_000));
        assertArrayEquals(new String[] {"1,24", "ГБ"}, Traffic.sayLittle(1_240_000_000));
    }

    @Test
    public void theLookOnThePhoneWinsAndASpoiledOneDoesNoHarm() throws Exception {
        assertEquals(Color.YELLOW, Look.of(context).color("role.today"));
        File own = new File(context.getExternalFilesDir(null), Look.FILE);
        Files.write(own.toPath(), "{\"raw\":{\"red\":{\"$value\":{\"hex\":\"#ff0000\"}}},\"role\":{\"today\":{\"$value\":\"{raw.red}\"},\"ink\":{\"$value\":\"{role.ink}\"},\"line\":{\"$value\":{\"hex\":\"beige?\"}}},\"size\":{\"pad\":{\"$value\":{\"value\":9000}}}}".getBytes(StandardCharsets.UTF_8));
        Look look = Look.of(context);
        assertEquals(Color.RED, look.color("role.today"));
        assertEquals("a circle", Color.YELLOW, look.color("role.ink"));
        assertEquals("no colour", Color.parseColor("#535314"), look.color("role.line"));
        assertEquals("too large", 14, look.size("size.pad"), 0);
        Files.write(own.toPath(), "{\"raw\":".getBytes(StandardCharsets.UTF_8));
        assertEquals(Color.YELLOW, Look.of(context).color("role.today"));
    }

    @Test
    public void asksForNothingMoreThanItNeeds() throws Exception {
        String[] asked = context.getPackageManager().getPackageInfo(context.getPackageName(), PackageManager.GET_PERMISSIONS).requestedPermissions;
        List<String> known = List.of("android.permission.PACKAGE_USAGE_STATS", "android.permission.INTERNET", "android.permission.ACCESS_NETWORK_STATE", "android.permission.REQUEST_INSTALL_PACKAGES",
                "android.permission.UPDATE_PACKAGES_WITHOUT_USER_ACTION", "moe.shizuku.manager.permission.API_V23");
        for (String one : asked) assertTrue(one, known.contains(one));
    }

    @Test
    public void takesOnlyAReleaseThatSaysWhatItIs() throws Exception {
        String sha = "ab".repeat(32);
        Updater.Release release = Updater.Release.read("{\"version\":7,\"name\":\"0.2\",\"bytes\":2500000,\"sha256\":\"" + sha + "\"}");
        assertEquals(7, release.version());
        for (String wrong : new String[] {"", "<html>", "{}", "{\"version\":7,\"name\":\"0.2\",\"bytes\":0,\"sha256\":\"" + sha + "\"}", "{\"version\":7,\"name\":\"0.2\",\"bytes\":9,\"sha256\":\"short\"}"}) {
            assertThrows(wrong, JSONException.class, () -> Updater.Release.read(wrong));
        }
        assertEquals("00ff10", Updater.hex(new byte[] {0, -1, 16}));
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        assertThrows("longer than promised", IOException.class, () -> Updater.copy(new ByteArrayInputStream(new byte[11]), out, 10));
        assertFalse("built without an address there is no button", Updater.possible() && BuildConfig.UPDATE_FROM.isEmpty());
    }

    @Test
    @Config(sdk = {31, 35})
    public void theMarksDoNotWakeThePhoneAndTheLiveLineIsAJobAndroidAccepts() {
        new TrafficWidget().onReceive(context, new android.content.Intent(AppWidgetManager.ACTION_APPWIDGET_UPDATE).putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, new int[] {1}));
        ShadowAlarmManager.ScheduledAlarm alarm = Shadows.shadowOf(context.getSystemService(AlarmManager.class)).peekNextScheduledAlarm();
        assertEquals(AlarmManager.ELAPSED_REALTIME, alarm.getType());
        assertEquals(Recent.FIVE_MINUTES, alarm.getIntervalMillis());
        JobInfo job = LiveJob.job(context, true);
        assertTrue(job.isExpedited());
        assertFalse(LiveJob.job(context, false).isExpedited());
    }

    @Test
    public void readsTheCountersAndKeepsThem() {
        Recent.Reading first = Counters.mark(context, true);
        Counters.mark(context, true);
        assertTrue(new File(context.getNoBackupFilesDir(), "recent.txt").length() > 0);
        assertFalse("nothing is known yet, and it is said", Counters.view(null).minutes().known());
        assertTrue(Counters.view(null).wall() >= first.wall());
    }

    @Test
    public void saysItAloudToo() {
        assertEquals("Сегодня 1,24 ГБ. За 5 минут мобильная 0,3 МБ, Wi-Fi 42 МБ. За час мобильная 18 МБ, Wi-Fi 365 МБ. За 6 часов мобильная 96 МБ, Wi-Fi 1,24 ГБ. Shizuku стоит",
                TrafficWidget.describe(USUAL, RECENT, ShizukuState.STOPPED));
        assertEquals("Нет доступа к счёту трафика. За 5 минут мобильная 0 МБ, Wi-Fi 2,3 МБ. За час ещё считаю. За 6 часов ещё считаю",
                TrafficWidget.describe(Traffic.Report.closed(TODAY), EARLY, ShizukuState.ABSENT));
    }

    @Test
    public void drawsItselfInEveryState() throws Exception {
        Traffic.Report nothing = new Traffic.Report(true, TODAY, new long[7], new long[7], 0, 0);
        Recent.View fresh = recent(null, none(Recent.FIVE_MINUTES), none(Recent.HOUR), none(Recent.SIX_HOURS));
        face("usual", 380, 200, USUAL, RECENT, ShizukuState.RUNNING);
        face("live", 380, 200, USUAL, live(30), ShizukuState.RUNNING);
        face("live-begins", 380, 200, USUAL, live(12), ShizukuState.ABSENT);
        face("stopped", 380, 200, USUAL, RECENT, ShizukuState.STOPPED);
        face("stopped-live", 380, 200, USUAL, live(30), ShizukuState.STOPPED);
        face("still-counting", 380, 200, USUAL, EARLY, ShizukuState.RUNNING);
        face("about", 380, 200, USUAL, ROUGH, ShizukuState.RUNNING);
        face("closed", 380, 200, Traffic.Report.closed(TODAY), EARLY, ShizukuState.RUNNING);
        face("nothing-yet", 380, 200, nothing, fresh, ShizukuState.RUNNING);
        face("usual-320x170", 320, 170, USUAL, RECENT, ShizukuState.RUNNING);
        face("stopped-320x170", 320, 170, USUAL, live(30), ShizukuState.STOPPED);
        face("small", 200, 130, USUAL, RECENT, ShizukuState.RUNNING);
        face("small-stopped", 200, 130, USUAL, ROUGH, ShizukuState.STOPPED);
        face("least", 180, 100, USUAL, live(30), ShizukuState.RUNNING);
        face("tall", 380, 330, USUAL, RECENT, ShizukuState.RUNNING);
        face("narrow-tall", 200, 260, USUAL, live(30), ShizukuState.RUNNING);
    }

    private void face(String name, int width, int height, Traffic.Report traffic, Recent.View recent, ShizukuState shizuku) throws Exception {
        float density = 2.5f;
        Bitmap page = new Face(Look.of(context), density).draw(Math.round(width * density), Math.round(height * density), traffic, recent, shizuku);
        assertEquals("the panel of today", Color.YELLOW, page.getPixel(6, page.getHeight() / 2));
        File folder = new File("build/faces");
        folder.mkdirs();
        try (FileOutputStream out = new FileOutputStream(new File(folder, name + ".png"))) {
            page.compress(Bitmap.CompressFormat.PNG, 100, out);
        }
    }
}
