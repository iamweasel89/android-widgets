package io.github.iamweasel89.widgets;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;

import java.io.File;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * Draws the widget: today large on the left, seven days and the month on the right, Shizuku below. Words that have no room get
 * narrower letters, then a shorter wording written beforehand; they are never cut. Colours and sizes come from the look.
 */
final class Face {
    private static final String FONT = "/system/fonts/RobotoFlex-Regular.ttf";
    private static final Locale RUSSIAN = Locale.forLanguageTag("ru");
    private static final String[] DAY = {"пн", "вт", "ср", "чт", "пт", "сб", "вс"};
    private static final int WIDEST = 100;
    private static final int NARROWEST = 25;
    // Down to here letters may be narrowed before a shorter wording is taken.
    private static final int STILL_FINE = 75;
    // Lower than this the seven days say nothing.
    private static final float LOWEST_WEEK = 44;

    private final Look look;
    private final float dp;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    private Canvas canvas;

    Face(Look look, float density) {
        this.look = look;
        this.dp = density;
        File font = new File(FONT);
        ink.setTypeface(font.exists() ? Typeface.createFromFile(font) : Typeface.create("sans-serif-condensed", Typeface.BOLD));
    }

    Bitmap draw(int width, int height, Traffic.Report traffic, ShizukuState shizuku, LocalTime at) {
        Bitmap page = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        canvas = new Canvas(page);
        RectF all = new RectF(0, 0, width, height);
        float corner = size("corner");
        Path outline = new Path();
        outline.addRoundRect(all, corner, corner, Path.Direction.CW);
        canvas.clipPath(outline);
        canvas.drawColor(look.color("role.ground"));

        float strip = shizuku == ShizukuState.ABSENT ? 0 : size("strip");
        float bottom = height - strip;
        float left = Math.round(width * 0.4f);
        today(new RectF(0, 0, left, bottom), traffic, at);
        RectF right = new RectF(left + size("pad"), size("pad") * 0.8f, width - size("pad"), bottom - size("pad") * 0.6f);
        if (traffic.access()) {
            float rows = size("row") * 2.5f;
            RectF days = new RectF(right.left, right.top, right.right, right.bottom - rows - size("gap"));
            boolean seen = days.height() >= LOWEST_WEEK * dp;
            if (seen) week(days, traffic);
            float top = seen ? right.bottom - rows : right.centerY() - rows / 2;
            month(new RectF(right.left, top, right.right, top + rows), traffic);
        } else {
            rows(right, "Нажми", "и открой", "доступ");
        }
        if (strip > 0) shizuku(new RectF(0, bottom, width, height), shizuku);
        return page;
    }

    private void today(RectF box, Traffic.Report traffic, LocalTime at) {
        fill.setColor(look.color("role.today"));
        canvas.drawRect(box, fill);
        int color = look.color("role.ink-on-today");
        float pad = size("pad");
        float small = size("small");
        float room = box.width() - pad * 2;
        text("сегодня", box.left + pad, box.top + pad * 0.7f + small, room, small, 600, color, false);
        String[] said = traffic.access() ? Traffic.say(traffic.todayAll()) : new String[] {"—", ""};
        // The number takes all that is left between the word above and the unit below.
        float unit = box.bottom - pad * 0.8f;
        float top = box.top + pad * 0.7f + small + size("gap") * 1.2f;
        float digits = Math.min((unit - small - size("gap") * 0.9f - top) / 0.72f, room);
        text(said[0], box.left + pad, unit - small - size("gap") * 0.9f, room, digits, 800, color, false);
        text(said[1], box.left + pad, unit, room * 0.4f, small, 700, color, false);
        text(at.format(DateTimeFormatter.ofPattern("HH:mm")), box.right - pad, unit, room * 0.5f, small, 500, color, true);
    }

    private void week(RectF box, Traffic.Report traffic) {
        float small = size("small") * 0.8f;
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
        float words = (box.right - from) * 0.56f;
        text(fitting(words, row * 0.85f, 500, what + ", " + month, what), from, line, words, row * 0.85f, 500, look.color("role.ink"), false);
        text(said[0] + " " + said[1], box.right, line, (box.right - from) * 0.4f, row, 800, look.color("role.ink"), true);
    }

    private void shizuku(RectF box, ShizukuState state) {
        boolean stopped = state == ShizukuState.STOPPED;
        fill.setColor(look.color(stopped ? "role.alarm" : "role.ground"));
        canvas.drawRect(box, fill);
        fill.setColor(look.color(stopped ? "role.ground" : "role.line"));
        canvas.drawRect(box.left, box.top, box.right, box.top + (stopped ? 3 : 1) * dp, fill);
        int color = look.color(stopped ? "role.ink-on-alarm" : "role.ink");
        float pad = size("pad");
        float middle = box.centerY() + dp;
        float mark = size("small") * 0.6f;
        fill.setColor(color);
        if (stopped) {
            // Two bars, as a pause: it is told by the shape and not by the colour alone.
            canvas.drawRect(pad, middle - mark * 0.6f, pad + mark * 0.38f, middle + mark * 0.6f, fill);
            canvas.drawRect(pad + mark * 0.75f, middle - mark * 0.6f, pad + mark * 1.13f, middle + mark * 0.6f, fill);
        } else {
            canvas.drawCircle(pad + mark * 0.55f, middle, mark * 0.55f, fill);
        }
        float from = pad + mark + size("gap") * 1.2f;
        float room = box.right - pad - from;
        float height = size("row") * 0.95f;
        String words = stopped ? fitting(room, height, 600, "Shizuku стоит. Нажми, чтобы открыть", "Shizuku стоит. Нажми", "Shizuku стоит") : "Shizuku работает";
        text(words, from, middle + size("row") * 0.33f, room, height, 600, color, false);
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
