package io.github.iamweasel89.widgets;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Color;

import org.json.JSONException;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.LocalDate;
import java.time.LocalTime;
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

    private final Context context = RuntimeEnvironment.getApplication();

    @Test
    public void saysAmountsAsTheOperatorsDo() {
        assertArrayEquals(new String[] {"0", "МБ"}, Traffic.say(0));
        assertArrayEquals(new String[] {"999", "МБ"}, Traffic.say(999_400_000L));
        assertArrayEquals(new String[] {"1,00", "ГБ"}, Traffic.say(999_600_000L));
        assertArrayEquals(new String[] {"9,99", "ГБ"}, Traffic.say(9_994_000_000L));
        assertArrayEquals(new String[] {"38,7", "ГБ"}, Traffic.say(38_700_000_000L));
        assertArrayEquals(new String[] {"120", "ГБ"}, Traffic.say(120_000_000_000L));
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
        List<String> known = List.of("android.permission.PACKAGE_USAGE_STATS", "android.permission.INTERNET", "android.permission.REQUEST_INSTALL_PACKAGES",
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
    public void saysItAloudToo() {
        assertEquals("Сегодня 1,24 ГБ. Shizuku стоит", TrafficWidget.describe(USUAL, ShizukuState.STOPPED));
        assertEquals("Нет доступа к счёту трафика", TrafficWidget.describe(Traffic.Report.closed(TODAY), ShizukuState.ABSENT));
    }

    @Test
    public void drawsItselfInEveryState() throws Exception {
        Traffic.Report nothing = new Traffic.Report(true, TODAY, new long[7], new long[7], 0, 0);
        face("usual", 380, 200, USUAL, ShizukuState.RUNNING);
        face("stopped", 380, 200, USUAL, ShizukuState.STOPPED);
        face("no-shizuku", 380, 200, USUAL, ShizukuState.ABSENT);
        face("closed", 380, 200, Traffic.Report.closed(TODAY), ShizukuState.RUNNING);
        face("nothing-yet", 380, 200, nothing, ShizukuState.RUNNING);
        face("small", 200, 130, USUAL, ShizukuState.STOPPED);
        face("tall", 380, 330, USUAL, ShizukuState.RUNNING);
    }

    private void face(String name, int width, int height, Traffic.Report traffic, ShizukuState shizuku) throws Exception {
        float density = 2.5f;
        Bitmap page = new Face(Look.of(context), density).draw(Math.round(width * density), Math.round(height * density), traffic, shizuku, LocalTime.of(3, 54));
        assertEquals("the panel of today", Color.YELLOW, page.getPixel(12, page.getHeight() / 2));
        File folder = new File("build/faces");
        folder.mkdirs();
        try (FileOutputStream out = new FileOutputStream(new File(folder, name + ".png"))) {
            page.compress(Bitmap.CompressFormat.PNG, 100, out);
        }
    }
}
