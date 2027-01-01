package io.github.iamweasel89.widgets;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;

import java.io.File;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Draws the widget: on the left today, and under it what went in the last minutes and hours, mobile and Wi-Fi apart, each with a bar on a
 * logarithmic scale; on the right seven days and the month. A narrow one has no seven days, and the month is a line among the others.
 * Shizuku takes a line of its own only when it has stopped. Words that have no room get narrower letters, then a shorter wording
 * written beforehand; they are never cut. Colours and sizes come from the look.
 */
final class Face {
    private static final String FONT = "/system/fonts/RobotoFlex-Regular.ttf";
    private static final Locale RUSSIAN = Locale.forLanguageTag("ru");
    private static final String[] DAY = {"п", "в", "с", "ч", "п", "с", "в"};
    private static final int WIDEST = 100;
    private static final int NARROWEST = 25;
    // Down to here letters may be narrowed before a shorter wording is taken.
    private static final int STILL_FINE = 75;
    // Lower than this the seven days say nothing.
    private static final float LOWEST_WEEK = 44;
    // Narrower than this there is no place for the seven days beside the table.
    private static final float ROOMY = 270;
    // A lower line of the table is not read on the go: rather fewer lines.
    private static final float LOWEST_LINE = 20;
    private static final float HIGHEST_LINE = 54;

    private final Look look;
    private final float dp;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    private Canvas canvas;

    /** A line of the table: two amounts, or words when there are none. */
    private record Line(String name, Recent.Amount mobile, Recent.Amount wifi, String words) {
        static Line of(String name, Recent.Span span) {
            return new Line(name, span.mobile(), span.wifi(), span.known() ? null : "ещё считаю");
        }
    }

    /** The colours of the table: it stands on the yellow panel or on the dark ground. */
    private record Inks(int ink, int quiet, int mobile, int wifi, int track) {}

    Face(Look look, float density) {
        this.look = look;
        this.dp = density;
        File font = new File(FONT);
        ink.setTypeface(font.exists() ? Typeface.createFromFile(font) : Typeface.create("sans-serif-condensed", Typeface.BOLD));
    }

    Bitmap draw(int width, int height, Traffic.Report traffic, Recent.View recent, ShizukuState shizuku) {
        Bitmap page = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        canvas = new Canvas(page);
        RectF all = new RectF(0, 0, width, height);
        float corner = size("corner");
        Path outline = new Path();
        outline.addRoundRect(all, corner, corner, Path.Direction.CW);
        canvas.clipPath(outline);
        canvas.drawColor(look.color("role.ground"));

        float strip = shizuku == ShizukuState.STOPPED ? size("strip") : 0;
        float bottom = height - strip;
        boolean roomy = width >= ROOMY * dp;
        float left = Math.round(width * (roomy ? 0.54f : 0.4f));
        RectF panel = new RectF(0, 0, left, bottom);
        fill.setColor(look.color("role.today"));
        canvas.drawRect(panel, fill);
        if (roomy) today(panel, traffic, recent, shizuku);
        else todayNarrow(panel, traffic, recent, shizuku);
        RectF right = new RectF(left + size("pad"), size("pad") * 0.8f, width - size("pad"), bottom - size("pad") * 0.6f);
        if (!traffic.access()) {
            rows(right, "Нажми", "и открой", "доступ");
        } else if (!roomy) {
            right.left = left + size("gap");
            right.right = width - size("gap");
            Line month = new Line(traffic.today().format(DateTimeFormatter.ofPattern("LLL", RUSSIAN)).replace(".", ""), new Recent.Amount(traffic.monthMobile(), true), new Recent.Amount(traffic.monthWifi(), true), null);
            table(right, recent, month, new Inks(look.color("role.ink"), look.color("role.quiet"), look.color("role.mobile"), look.color("role.wifi"), look.color("role.line")));
        } else {
            float rows = size("row") * 2.3f;
            RectF days = new RectF(right.left, right.top, right.right, right.bottom - rows - size("gap"));
            boolean seen = days.height() >= LOWEST_WEEK * dp;
            if (seen) week(days, traffic);
            float top = seen ? right.bottom - rows : right.centerY() - rows / 2;
            month(new RectF(right.left, top, right.right, top + rows), traffic);
        }
        if (strip > 0) stopped(new RectF(0, bottom, width, height));
        return page;
    }

    private void today(RectF box, Traffic.Report traffic, Recent.View recent, ShizukuState shizuku) {
        int color = look.color("role.ink-on-today");
        float small = size("small");
        float from = box.left + size("pad");
        float to = box.right - size("pad");
        float room = to - from;
        float line = box.top + size("pad") * 0.7f + small * 0.8f;
        text("сегодня", from, line, room * 0.48f, small, 600, color, false);
        text(time(recent), to, line, room * 0.48f, small, 600, color, true);
        String[] said = traffic.access() ? Traffic.say(traffic.todayAll()) : new String[] {"—", ""};
        float digits = Math.min(size("number"), box.height() * 0.22f);
        line += size("gap") * 0.9f + digits * 0.72f;
        text(said[0], from, line, room * 0.5f, digits, 800, color, false);
        text(said[1], from + ink.measureText(said[0]) + size("gap") * 0.6f, line, room * 0.16f, small, 700, color, false);
        if (shizuku == ShizukuState.RUNNING) works(to, line, room * 0.34f, color);
        table(new RectF(from, line + size("gap") * 1.1f, to, box.bottom - size("pad") * 0.6f), recent, null,
                new Inks(color, look.color("role.quiet-on-today"), color, look.color("role.wifi"), look.color("role.track-on-today")));
    }

    private void todayNarrow(RectF box, Traffic.Report traffic, Recent.View recent, ShizukuState shizuku) {
        int color = look.color("role.ink-on-today");
        float small = Math.min(size("small"), box.height() * 0.17f);
        float from = box.left + size("gap") * 1.2f;
        float to = box.right - size("gap");
        float room = to - from;
        float top = box.top + size("pad") * 0.7f + small * 0.8f;
        text("сегодня", from, top, room, small, 600, color, false);
        float line = box.bottom - size("pad") * 0.7f;
        text(time(recent), from, line, room, small, 600, color, false);
        line -= small * 1.25f;
        if (shizuku == ShizukuState.RUNNING && box.height() > 110 * dp) {
            works(to, line, room, color);
            line -= small * 1.25f;
        }
        String[] said = traffic.access() ? Traffic.say(traffic.todayAll()) : new String[] {"—", ""};
        text(said[1], from, line, room, small, 700, color, false);
        line -= small * 1.05f;
        text(said[0], from, line, room, Math.min((line - top - size("gap") * 0.6f) / 0.72f, size("number")), 800, color, false);
    }

    /** What moment the numbers are of: the widget stands still between its pictures. */
    private static String time(Recent.View recent) {
        return "на " + DateTimeFormatter.ofPattern("H:mm").format(Instant.ofEpochMilli(recent.wall()).atZone(ZoneId.systemDefault()));
    }

    // A dot and the name, ending at the given place.
    private void works(float to, float line, float room, int color) {
        float words = size("tiny");
        text("Shizuku", to, line, room - words * 0.8f, words, 600, color, true);
        fill.setColor(color);
        canvas.drawCircle(to - ink.measureText("Shizuku") - words * 0.45f, line - words * 0.33f, words * 0.22f, fill);
    }

    private void table(RectF box, Recent.View recent, Line month, Inks inks) {
        boolean awake = recent.live() != null;
        Line live = !awake ? new Line("30 с", null, null, "коснись") : Line.of(Math.max(1, Math.round(recent.live().length() / 1000f)) + " с", recent.live());
        boolean narrow = month != null;
        Line minutes = Line.of(narrow ? "5 м" : "5 мин", recent.minutes());
        Line hour = Line.of("час", recent.hour());
        Line hours = Line.of("6 ч", recent.hours());
        List<Line> lines = new ArrayList<>(List.of(live, minutes, hour, hours));
        if (narrow) lines.add(month);
        // What goes first when there is no room.
        List<Line> spare = new ArrayList<>(awake ? List.of(hours, hour, live) : List.of(live, hours, hour));
        float head = size("tiny");
        while (!spare.isEmpty() && (box.height() - head) / lines.size() < LOWEST_LINE * dp) lines.remove(spare.remove(0));

        float high = Math.min((box.height() - head) / lines.size(), HIGHEST_LINE * dp);
        float gap = narrow ? size("gap") * 0.7f : size("gap");
        float names = box.width() * (narrow ? 0.22f : 0.25f);
        float cell = (box.width() - names - gap) / 2;
        float letters = Math.min(Math.max(size("small") * 1.1f, cell * 0.34f), high * 0.66f);
        float mobile = box.left + names;
        float wifi = mobile + cell + gap;
        text("моб.", mobile, box.top + head * 0.7f, cell, head, 600, inks.ink, false);
        text("Wi-Fi", wifi, box.top + head * 0.7f, cell, head, 600, inks.ink, false);
        float top = box.top + head;
        for (Line one : lines) {
            float line = top + high * 0.14f + letters * 0.72f;
            boolean asleep = one == live && !awake;
            text(one.name, box.left, line, names - gap * 0.5f, letters * 0.95f, one == live && awake ? 800 : 600, asleep ? inks.quiet : inks.ink, false);
            if (one.words != null) {
                text(one.words, mobile, line, cell * 2 + gap, letters * 0.95f, 500, inks.quiet, false);
            } else {
                amount(mobile, line, cell, high, letters, one.mobile, inks, inks.mobile);
                amount(wifi, line, cell, high, letters, one.wifi, inks, inks.wifi);
            }
            top += high;
        }
    }

    // The number with its unit, and under it the bar: every mark on it is ten times more, from 100 KB at the left to 10 GB at the right.
    private void amount(float from, float line, float room, float high, float letters, Recent.Amount amount, Inks inks, int color) {
        String[] said = Traffic.sayLittle(amount.bytes());
        String number = amount.sure() ? said[0] : "≈" + said[0].replace("<", "");
        text(number, from, line, room * 0.66f, letters, 800, inks.ink, false);
        float unit = from + ink.measureText(number) + letters * 0.15f;
        text(said[1], unit, line, from + room - unit, letters * 0.72f, 600, inks.ink, false);
        float thick = Math.min(size("bar"), high * 0.18f);
        float top = line + high * 0.1f;
        float share = Recent.share(amount.bytes());
        for (int i = 0; i < Recent.DECADES; i++) {
            float left = from + room * i / Recent.DECADES;
            float right = from + room * (i + 1) / Recent.DECADES - (i == Recent.DECADES - 1 ? 0 : 1.5f * dp);
            fill.setColor(inks.track);
            canvas.drawRect(left, top, right, top + thick, fill);
            fill.setColor(color);
            canvas.drawRect(left, top, Math.max(left, Math.min(right, from + room * share)), top + thick, fill);
        }
    }

    private void week(RectF box, Traffic.Report traffic) {
        float small = size("small");
        float floor = box.bottom - small * 1.35f;
        long most = 1;
        for (int i = 0; i < Traffic.DAYS; i++) most = Math.max(most, traffic.mobile()[i] + traffic.wifi()[i]);
        float step = box.width() / Traffic.DAYS;
        float bar = step * 0.62f;
        for (int i = 0; i < Traffic.DAYS; i++) {
            float x = box.left + step * i + (step - bar) / 2;
            float mobile = (floor - box.top) * traffic.mobile()[i] / most;
            float wifi = (floor - box.top) * traffic.wifi()[i] / most;
            fill.setColor(look.color("role.wifi"));
            canvas.drawRect(x, floor - mobile - wifi, x + bar, floor - mobile, fill);
            fill.setColor(look.color("role.mobile"));
            canvas.drawRect(x, floor - mobile, x + bar, floor, fill);
            boolean last = i == Traffic.DAYS - 1;
            LocalDate day = traffic.today().minusDays(Traffic.DAYS - 1 - i);
            String name = DAY[day.getDayOfWeek().getValue() - 1];
            ink.setTextAlign(Paint.Align.CENTER);
            text(name, x + bar / 2, box.bottom, step, small, last ? 800 : 500, look.color(last ? "role.ink" : "role.quiet"), null);
        }
        fill.setColor(look.color("role.line"));
        canvas.drawRect(box.left, floor, box.right, floor + dp, fill);
    }

    private void month(RectF box, Traffic.Report traffic) {
        String name = traffic.today().format(DateTimeFormatter.ofPattern("LLLL", RUSSIAN));
        // The squares have the colours of the bars, so the two rows are their legend too.
        pair(box, box.top + size("row") * 0.95f, "моб.", name, traffic.monthMobile(), "role.mobile");
        pair(box, box.bottom - size("row") * 0.15f, "Wi-Fi", name, traffic.monthWifi(), "role.wifi");
    }

    // A square of the colour of its bars, what it is, and how much of it there was since the first of the month.
    private void pair(RectF box, float line, String what, String month, long bytes, String color) {
        float row = size("row");
        float square = row * 0.55f;
        fill.setColor(look.color(color));
        canvas.drawRect(box.left, line - square, box.left + square, line, fill);
        float from = box.left + square + size("gap");
        String[] said = Traffic.say(bytes);
        float words = (box.right - from) * 0.4f;
        text(fitting(words, row * 0.85f, 500, what + ", " + month, what), from, line, words, row * 0.85f, 500, look.color("role.ink"), false);
        text(said[0] + " " + said[1], box.right, line, (box.right - from) * 0.57f, row, 800, look.color("role.ink"), true);
    }

    private void stopped(RectF box) {
        fill.setColor(look.color("role.alarm"));
        canvas.drawRect(box, fill);
        fill.setColor(look.color("role.ground"));
        canvas.drawRect(box.left, box.top, box.right, box.top + 3 * dp, fill);
        int color = look.color("role.ink-on-alarm");
        float pad = size("pad");
        float middle = box.centerY() + dp;
        float mark = size("small") * 0.6f;
        fill.setColor(color);
        // Two bars, as a pause: it is told by the shape and not by the colour alone.
        canvas.drawRect(pad, middle - mark * 0.6f, pad + mark * 0.38f, middle + mark * 0.6f, fill);
        canvas.drawRect(pad + mark * 0.75f, middle - mark * 0.6f, pad + mark * 1.13f, middle + mark * 0.6f, fill);
        float from = pad + mark + size("gap") * 1.2f;
        float room = box.right - pad - from;
        float height = size("row") * 0.9f;
        text(fitting(room, height, 600, "Shizuku стоит. Открыть", "Shizuku стоит"), from, middle + height * 0.35f, room, height, 600, color, false);
    }

    // The button of the owner: words in rows, large, from the left.
    private void rows(RectF box, String... words) {
        float line = box.height() / words.length;
        for (int i = 0; i < words.length; i++) text(words[i], box.left, box.top + line * (i + 0.8f), box.width(), line * 0.85f, 650, look.color("role.ink"), false);
    }

    /** The first wording that has room without letters too narrow; the last one when none has. */
    private String fitting(float room, float height, int weight, String... wordings) {
        ink.setTextSize(height);
        ink.setFontVariationSettings("'wdth' " + STILL_FINE + ", 'wght' " + weight);
        for (String words : wordings) if (ink.measureText(words) <= room) return words;
        return wordings[wordings.length - 1];
    }

    private void text(String words, float x, float line, float room, float height, int weight, int color, Boolean fromRight) {
        if (fromRight != null) ink.setTextAlign(fromRight ? Paint.Align.RIGHT : Paint.Align.LEFT);
        ink.setColor(color);
        ink.setTextSize(height);
        for (int width = WIDEST; width >= NARROWEST; width -= 5) {
            ink.setFontVariationSettings("'wdth' " + width + ", 'wght' " + weight);
            if (ink.measureText(words) <= room) break;
        }
        // The narrowest letters are still too wide: only then smaller.
        float wide = ink.measureText(words);
        if (wide > room) ink.setTextSize(height * room / wide);
        canvas.drawText(words, x, line, ink);
    }

    private float size(String name) {
        return look.size("size." + name) * dp;
    }
}
