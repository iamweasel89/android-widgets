package io.github.iamweasel89.widgets;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * How much went through in the last minutes and hours. Android keeps its own count by the hour, so here are marks of the running
 * counters instead: the difference of two marks is what went between them. Only arithmetic: nothing of Android is touched.
 *
 * <p>The marks hold sums of our own, which only grow. The counters of the phone start from nothing with every boot, and come and go
 * with their networks; all of that is settled once, in {@link #add}, when a reading becomes a mark.
 */
final class Recent {
    static final long SECOND = 1000;
    static final long MINUTE = 60 * SECOND;
    static final long HOUR = 60 * MINUTE;
    static final long FIVE_MINUTES = 5 * MINUTE;
    static final long SIX_HOURS = 6 * HOUR;

    private static final String FORMAT = "recent 1";
    private static final long KEPT = 24 * HOUR;
    // Younger marks are all kept; older ones are needed no closer to each other than SPARSE.
    private static final long DENSE = 15 * MINUTE;
    private static final long SPARSE = 4 * MINUTE;
    // The edge of a span may miss a mark by this part of the span and still count as measured.
    private static final int SLACK = 5;
    // The scale of the bars: from 100 KB to 10 GB, each fifth of it is ten times more than the one before.
    private static final double LEAST = 1e5;
    static final int DECADES = 5;

    /** OTHER is a VPN, a cable and the like: looked at, so as not to take it for one of the first two. */
    enum Net {
        MOBILE, WIFI, OTHER;

        /** A VPN says that it is also Wi-Fi or mobile, by what carries it. The carrier has the same bytes already. */
        static Net of(boolean vpn, boolean cellular, boolean wifi) {
            return vpn ? OTHER : cellular ? MOBILE : wifi ? WIFI : OTHER;
        }
    }

    /** An interface of the phone: whose it is and how many bytes it has carried since the boot. */
    record Counter(Net net, long bytes) {}

    /**
     * The counters at one moment. {@code elapsed} runs since the boot, sleep included; {@code wall} is the clock on the screen;
     * {@code total} is all the interfaces together. A counter that could not be read is left out.
     */
    record Reading(int boot, long elapsed, long wall, long total, Map<String, Counter> counters) {}

    /** {@code sure} false: something between the mark before and this one may have been missed. */
    private record Mark(long at, long mobile, long wifi, boolean sure) {}

    /** {@code sure} false: an estimate, to be shown as one. */
    record Amount(long bytes, boolean sure) {}

    /** What went in the last {@code length}. Both null: there are no marks that old yet. */
    record Span(long length, Amount mobile, Amount wifi) {
        boolean known() {
            return mobile != null;
        }
    }

    /** All that the widget shows of it. {@code live} null: the live line sleeps. */
    record View(long wall, Span live, Span minutes, Span hour, Span hours) {}

    private final List<Mark> marks = new ArrayList<>();
    private Reading last;

    /** The interfaces met so far: a network that is off now may come back with its old count. */
    Map<String, Net> names() {
        Map<String, Net> names = new TreeMap<>();
        if (last != null) last.counters().forEach((name, counter) -> names.put(name, counter.net()));
        return names;
    }

    void add(Reading now) {
        if (last == null) {
            marks.add(new Mark(0, 0, 0, true));
            last = now;
            return;
        }
        boolean booted = now.boot() != last.boot() || now.elapsed() < last.elapsed();
        Mark before = marks.get(marks.size() - 1);
        long at;
        if (booted) {
            // What went between the last mark and the switching off is lost; what went since the boot is all in the counters.
            at = before.at() + Math.max(now.elapsed(), now.wall() - last.wall());
            before = new Mark(at - now.elapsed(), before.mobile(), before.wifi(), false);
            marks.add(before);
        } else {
            at = before.at() + now.elapsed() - last.elapsed();
        }

        // A counter seen before and grown since is plain. What is left of the total after those is the most that new ones may have brought.
        long rest = booted ? Long.MAX_VALUE : Math.max(0, now.total() - last.total());
        long[] came = new long[Net.values().length];
        Map<String, Counter> kept = new TreeMap<>();
        if (!booted) kept.putAll(last.counters());
        List<Counter> strange = new ArrayList<>();
        for (Map.Entry<String, Counter> one : now.counters().entrySet()) {
            Counter counter = one.getValue();
            Counter old = booted ? null : last.counters().get(one.getKey());
            kept.put(one.getKey(), counter);
            if (old == null || counter.bytes() < old.bytes()) {
                strange.add(counter);
                continue;
            }
            long grown = counter.bytes() - old.bytes();
            came[counter.net().ordinal()] += grown;
            rest = Math.max(0, rest - grown);
        }
        boolean sure = true;
        for (Counter counter : strange) {
            long grown = Math.min(counter.bytes(), rest);
            if (grown < counter.bytes()) sure = false;
            came[counter.net().ordinal()] += grown;
            rest -= grown;
        }
        marks.add(new Mark(at, before.mobile() + came[Net.MOBILE.ordinal()], before.wifi() + came[Net.WIFI.ordinal()], sure));
        last = new Reading(now.boot(), now.elapsed(), now.wall(), now.total(), kept);
        thin();
    }

    private void thin() {
        long now = marks.get(marks.size() - 1).at();
        List<Mark> kept = new ArrayList<>();
        boolean sure = true;
        for (Mark mark : marks) {
            if (now - mark.at() > KEPT) continue;
            sure &= mark.sure();
            boolean needed = kept.isEmpty() || now - mark.at() <= DENSE || mark.at() - kept.get(kept.size() - 1).at() >= SPARSE;
            if (!needed) continue;
            // A mark that is dropped leaves its doubt to the next one.
            kept.add(new Mark(mark.at(), mark.mobile(), mark.wifi(), sure));
            sure = true;
        }
        marks.clear();
        marks.addAll(kept);
    }

    /** What went in the last {@code length} before the last mark. */
    Span span(long length) {
        if (marks.isEmpty()) return new Span(length, null, null);
        Mark now = marks.get(marks.size() - 1);
        long start = now.at() - length;
        if (start < marks.get(0).at()) return new Span(length, null, null);
        int i = marks.size() - 1;
        boolean sure = true;
        while (marks.get(i).at() > start) sure &= marks.get(i--).sure();
        Mark from = marks.get(i);
        Mark to = marks.get(Math.min(i + 1, marks.size() - 1));
        long gap = to.at() - from.at();
        double part = gap == 0 ? 0 : (double) (start - from.at()) / gap;
        boolean near = Math.min(start - from.at(), to.at() - start) <= length / SLACK;
        return new Span(length, amount(now.mobile(), from.mobile(), to.mobile(), part, near, sure), amount(now.wifi(), from.wifi(), to.wifi(), part, near, sure));
    }

    // Between two marks it is not known when the bytes went: taken as even, and said so, unless there were none.
    private static Amount amount(long now, long from, long to, double part, boolean near, boolean sure) {
        return new Amount(now - from - Math.round((to - from) * part), sure && (near || to == from));
    }

    /** The same, but while the marks are younger than that, what there is: {@code length} says how long it is. */
    Span spanSoFar(long most) {
        if (marks.isEmpty()) return new Span(0, null, null);
        return span(Math.min(most, marks.get(marks.size() - 1).at() - marks.get(0).at()));
    }

    View view(Span live) {
        return new View(last == null ? 0 : last.wall(), live, span(FIVE_MINUTES), span(HOUR), span(SIX_HOURS));
    }

    int size() {
        return marks.size();
    }

    /** From 0 to 1 along the logarithmic scale. Anything above nothing is seen. */
    static float share(long bytes) {
        if (bytes <= 0) return 0;
        return (float) Math.max(0.04, Math.min(1, Math.log10(bytes / LEAST) / DECADES));
    }

    String write() {
        StringBuilder out = new StringBuilder(FORMAT).append('\n');
        if (last == null) return out.toString();
        out.append("last ").append(last.boot()).append(' ').append(last.elapsed()).append(' ').append(last.wall()).append(' ').append(last.total()).append('\n');
        last.counters().forEach((name, counter) -> out.append("net ").append(name).append(' ').append(counter.net()).append(' ').append(counter.bytes()).append('\n'));
        for (Mark mark : marks) out.append("mark ").append(mark.at()).append(' ').append(mark.mobile()).append(' ').append(mark.wifi()).append(' ').append(mark.sure() ? 1 : 0).append('\n');
        return out.toString();
    }

    /** Spoiled or of another version: it starts anew, and the widget says that it is still counting. */
    static Recent read(String text) {
        Recent read = new Recent();
        try {
            String[] lines = text.split("\n");
            if (!lines[0].equals(FORMAT)) return new Recent();
            Map<String, Counter> counters = new TreeMap<>();
            Reading last = null;
            for (int i = 1; i < lines.length; i++) {
                String[] part = lines[i].split(" ");
                switch (part[0]) {
                    case "last" -> last = new Reading(Integer.parseInt(part[1]), Long.parseLong(part[2]), Long.parseLong(part[3]), Long.parseLong(part[4]), counters);
                    case "net" -> counters.put(part[1], new Counter(Net.valueOf(part[2]), Long.parseLong(part[3])));
                    case "mark" -> read.marks.add(new Mark(Long.parseLong(part[1]), Long.parseLong(part[2]), Long.parseLong(part[3]), part[4].equals("1")));
                    default -> throw new IllegalArgumentException(part[0]);
                }
            }
            if (last == null || read.marks.isEmpty()) return new Recent();
            read.last = last;
            return read;
        } catch (IllegalArgumentException | ArrayIndexOutOfBoundsException spoiled) {
            return new Recent();
        }
    }
}
