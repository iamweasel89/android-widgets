package io.github.iamweasel89.widgets;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Map;
import java.util.TreeMap;

/** The arithmetic of the last minutes and hours, without Android. */
public class RecentTest {
    private static final long MB = 1_000_000;
    private static final long WALL = 1_800_000_000_000L;

    private final Recent recent = new Recent();

    /** Minutes since the boot; what each interface has carried, in megabytes: "rmnet0" is mobile, "wlan0" Wi-Fi, "tun0" a VPN. */
    private static Recent.Reading at(int boot, double minute, long total, Object... counters) {
        Map<String, Recent.Counter> all = new TreeMap<>();
        for (int i = 0; i < counters.length; i += 2) {
            String name = (String) counters[i];
            Recent.Net net = name.contains("rmnet") ? Recent.Net.MOBILE : name.contains("wlan") ? Recent.Net.WIFI : Recent.Net.OTHER;
            all.put(name, new Recent.Counter(net, ((Number) counters[i + 1]).longValue() * MB));
        }
        return new Recent.Reading(boot, Math.round(minute * Recent.MINUTE), WALL + boot * Recent.HOUR + Math.round(minute * Recent.MINUTE), total * MB, all);
    }

    private static void is(Recent.Span span, double mobile, double wifi, boolean sure) {
        assertTrue("known", span.known());
        assertEquals("mobile", mobile, span.mobile().bytes() / (double) MB, 0.01);
        assertEquals("wifi", wifi, span.wifi().bytes() / (double) MB, 0.01);
        assertEquals("sure", sure, span.mobile().sure() && span.wifi().sure());
    }

    @Test
    public void countsBetweenMarksAndSaysWhenThereAreTooFew() {
        assertFalse("no marks at all", recent.span(Recent.FIVE_MINUTES).known());
        recent.add(at(1, 100, 900, "rmnet0", 300, "wlan0", 600));
        assertFalse("what was before the first mark is not ours", recent.span(Recent.FIVE_MINUTES).known());
        recent.add(at(1, 104, 910, "rmnet0", 301, "wlan0", 609));
        assertFalse(recent.span(Recent.FIVE_MINUTES).known());
        recent.add(at(1, 105, 912, "rmnet0", 302, "wlan0", 610));
        is(recent.span(Recent.FIVE_MINUTES), 2, 10, true);
        assertFalse("an hour is not gathered yet", recent.span(Recent.HOUR).known());
        recent.add(at(1, 110, 915, "rmnet0", 305, "wlan0", 610));
        is(recent.span(Recent.FIVE_MINUTES), 3, 0, true);
    }

    @Test
    public void saysAnEstimateWhenTheEdgeFallsBetweenDistantMarks() {
        recent.add(at(1, 0, 0, "rmnet0", 0, "wlan0", 0));
        recent.add(at(1, 60, 120, "rmnet0", 120, "wlan0", 0));
        Recent.Span five = recent.span(Recent.FIVE_MINUTES);
        assertEquals(10 * MB, five.mobile().bytes());
        assertFalse("when in that hour, nobody knows", five.mobile().sure());
        assertTrue("there was none at all in that hour", five.wifi().sure());
        is(recent.span(Recent.HOUR), 120, 0, true);
        recent.add(at(1, 62, 121, "rmnet0", 121, "wlan0", 0));
        is(recent.span(Recent.FIVE_MINUTES), 1 + 120 * 3 / 60.0, 0, false);
    }

    @Test
    public void aMarkAFewSecondsAsideIsStillMeasured() {
        recent.add(at(1, 0, 0, "rmnet0", 0));
        recent.add(at(1, 5.5, 50, "rmnet0", 50));
        assertTrue(recent.span(Recent.FIVE_MINUTES).mobile().sure());
        recent.add(at(1, 8.5, 60, "rmnet0", 60));
        assertFalse("the edge is at 3:30, far from both", recent.span(Recent.FIVE_MINUTES).mobile().sure());
    }

    @Test
    public void countsThroughAReboot() {
        recent.add(at(1, 500, 900, "rmnet0", 300, "wlan0", 600));
        recent.add(at(1, 505, 905, "rmnet0", 305, "wlan0", 600));
        // The next boot: half an hour later by the clock, 20 minutes of it running; the counters are from nothing.
        recent.add(new Recent.Reading(2, 20 * Recent.MINUTE, WALL + Recent.HOUR + 505 * Recent.MINUTE + 30 * Recent.MINUTE, 47 * MB,
                Map.of("rmnet0", new Recent.Counter(Recent.Net.MOBILE, 7 * MB), "wlan0", new Recent.Counter(Recent.Net.WIFI, 40 * MB))));
        is(recent.span(30 * Recent.MINUTE), 7, 40, false);
        recent.add(at(2, 25, 49, "rmnet0", 9, "wlan0", 40));
        is(recent.span(Recent.FIVE_MINUTES), 2, 0, true);
        is(recent.span(25 * Recent.MINUTE), 9, 40, true);
        assertFalse("what went before the switching off may be lost", recent.span(40 * Recent.MINUTE).mobile().sure());
    }

    @Test
    public void aRebootIsSeenByTheTimeToo() {
        recent.add(at(0, 500, 900, "rmnet0", 300));
        recent.add(at(0, 10, 5, "rmnet0", 5));
        is(recent.span(10 * Recent.MINUTE), 5, 0, true);
    }

    @Test
    public void aClockSetBackBreaksNothing() {
        recent.add(at(1, 500, 900, "rmnet0", 300));
        recent.add(new Recent.Reading(2, 3 * Recent.MINUTE, 0, 4 * MB, Map.of("rmnet0", new Recent.Counter(Recent.Net.MOBILE, 4 * MB))));
        recent.add(new Recent.Reading(2, 8 * Recent.MINUTE, WALL, 6 * MB, Map.of("rmnet0", new Recent.Counter(Recent.Net.MOBILE, 6 * MB))));
        is(recent.span(Recent.FIVE_MINUTES), 2, 0, true);
    }

    @Test
    public void aVpnIsNotCountedTwice() {
        assertEquals(Recent.Net.OTHER, Recent.Net.of(true, false, true));
        assertEquals(Recent.Net.OTHER, Recent.Net.of(true, true, false));
        assertEquals(Recent.Net.MOBILE, Recent.Net.of(false, true, false));
        assertEquals(Recent.Net.WIFI, Recent.Net.of(false, false, true));
        recent.add(at(1, 0, 200, "wlan0", 100, "tun0", 100));
        // 50 through the tunnel go over Wi-Fi as 53: the total has both.
        recent.add(at(1, 5, 303, "wlan0", 153, "tun0", 150));
        is(recent.span(Recent.FIVE_MINUTES), 0, 53, true);
    }

    @Test
    public void aNetworkThatGoesOffAndComesBackBringsNoJump() {
        recent.add(at(1, 0, 900, "rmnet0", 500, "wlan0", 400));
        recent.add(at(1, 5, 910, "wlan0", 410));
        recent.add(at(1, 10, 922, "rmnet0", 502, "wlan0", 420));
        is(recent.span(Recent.FIVE_MINUTES), 2, 10, true);
        is(recent.span(10 * Recent.MINUTE), 2, 20, true);
    }

    @Test
    public void aNetworkMetForTheFirstTimeBringsNoMoreThanTheTotalGrew() {
        recent.add(at(1, 0, 900, "wlan0", 400));
        recent.add(at(1, 5, 913, "wlan0", 403, "rmnet0", 10));
        is(recent.span(Recent.FIVE_MINUTES), 10, 3, true);
        // This one was used long before the first mark: 490 of its megabytes are old.
        recent.add(at(1, 10, 925, "wlan0", 405, "rmnet0", 10, "rmnet1", 490));
        is(recent.span(Recent.FIVE_MINUTES), 10, 2, false);
    }

    @Test
    public void keepsADayAndNoMore() {
        for (int i = 0; i <= 3 * 24 * 60; i++) recent.add(at(1, i, i * 2L, "rmnet0", i, "wlan0", i));
        assertTrue("" + recent.size(), recent.size() < 400);
        is(recent.span(Recent.FIVE_MINUTES), 5, 5, true);
        is(recent.span(Recent.HOUR), 60, 60, true);
        is(recent.span(Recent.SIX_HOURS), 360, 360, true);
    }

    @Test
    public void aDroppedMarkLeavesItsDoubt() {
        recent.add(at(1, 0, 0, "wlan0", 0));
        recent.add(at(1, 1, 5, "wlan0", 0, "rmnet1", 400));
        for (int i = 2; i <= 60; i++) recent.add(at(1, i, 5, "wlan0", 0, "rmnet1", 400));
        assertFalse(recent.span(Recent.HOUR).mobile().sure());
        assertTrue(recent.span(50 * Recent.MINUTE).mobile().sure());
    }

    @Test
    public void theLiveLineSaysHowLongItIs() {
        long second = Recent.SECOND;
        for (int i = 0; i <= 20; i++) {
            recent.add(new Recent.Reading(1, i * 3 * second, WALL, i * MB, Map.of("wlan0", new Recent.Counter(Recent.Net.WIFI, i * MB))));
            Recent.Span span = recent.spanSoFar(30 * second);
            assertEquals(Math.min(i * 3, 30) * second, span.length());
            assertEquals(Math.min(i, 10) * MB, span.wifi().bytes());
            assertTrue(span.wifi().sure());
        }
    }

    @Test
    public void isTheSameAfterTheFile() {
        recent.add(at(1, 0, 900, "rmnet0", 500, "wlan0", 400));
        recent.add(at(1, 5, 910, "rmnet0", 501, "wlan0", 409, "tun0", 3));
        Recent read = Recent.read(recent.write());
        assertEquals(recent.write(), read.write());
        read.add(at(1, 10, 920, "rmnet0", 503, "wlan0", 417, "tun0", 3));
        is(read.span(Recent.FIVE_MINUTES), 2, 8, true);
        for (String spoiled : new String[] {"", "recent 1", "recent 0\nlast 1 2 3 4", recent.write().substring(0, 60), "recent 1\nlast 1 2\n", "recent 1\nnet a WIFI x\n", "\u0000\u0001"}) {
            assertEquals(spoiled, 0, Recent.read(spoiled).size());
        }
    }

    @Test
    public void theScaleIsLogarithmic() {
        assertEquals(0, Recent.share(0), 0);
        assertEquals("next to nothing is still seen", 0.04, Recent.share(1), 1e-6);
        assertEquals(0.2, Recent.share(MB), 1e-6);
        assertEquals(0.4, Recent.share(10 * MB), 1e-6);
        assertEquals(0.8, Recent.share(1000 * MB), 1e-6);
        assertEquals(1, Recent.share(50_000 * MB), 0);
    }
}
