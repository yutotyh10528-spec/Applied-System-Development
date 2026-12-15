package com.example.attendance.util;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.TextStyle;
import java.time.temporal.ChronoUnit;
import java.util.Locale;

/**
 * 画面・JSON の日時の表記（基本設計 9.3）。
 * <ul>
 *   <li>時刻: HH:mm（JST）</li>
 *   <li>労働時間・休憩時間: H:mm（分未満は切り捨て済みの分を渡す）</li>
 *   <li>JSON の日時: ISO-8601（+09:00）</li>
 * </ul>
 */
public final class TimeFormats {

    private static final DateTimeFormatter HH_MM = DateTimeFormatter.ofPattern("HH:mm");
    private static final DateTimeFormatter H_MM = DateTimeFormatter.ofPattern("H:mm");
    private static final DateTimeFormatter M_D_HH_MM = DateTimeFormatter.ofPattern("M/d HH:mm");
    private static final DateTimeFormatter LOCAL_INPUT = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss");
    private static final DateTimeFormatter ISO_OFFSET = DateTimeFormatter.ISO_OFFSET_DATE_TIME;

    private TimeFormats() {
    }

    /** 時刻（HH:mm）。null は「—」。 */
    public static String time(Instant instant) {
        return instant == null ? "—" : zoned(instant).format(HH_MM);
    }

    /** 時刻（H:mm）。メッセージ用（例: 出勤を記録しました（9:00））。 */
    public static String shortTime(Instant instant) {
        return zoned(instant).format(H_MM);
    }

    /**
     * 勤務日を基準にした時刻。翌日は「翌02:00」、それ以降は「M/d HH:mm」。
     */
    public static String timeOnWorkDate(Instant instant, LocalDate workDate) {
        if (instant == null) {
            return "—";
        }
        ZonedDateTime z = zoned(instant);
        long days = ChronoUnit.DAYS.between(workDate, z.toLocalDate());
        if (days == 0) {
            return z.format(HH_MM);
        }
        if (days == 1) {
            return "翌" + z.format(HH_MM);
        }
        return z.format(M_D_HH_MM);
    }

    /** 分を H:mm にする（例: 480 → 8:00、9630 → 160:30）。 */
    public static String duration(long minutes) {
        long m = Math.max(0, minutes);
        return String.format("%d:%02d", m / 60, m % 60);
    }

    /** JSON 用の ISO-8601（+09:00、秒まで）。 */
    public static String iso(Instant instant) {
        if (instant == null) {
            return null;
        }
        return OffsetDateTime.ofInstant(instant, JstClock.ZONE).truncatedTo(ChronoUnit.SECONDS).format(ISO_OFFSET);
    }

    /** datetime-local の入力欄用（yyyy-MM-ddTHH:mm:ss、JST）。 */
    public static String localInput(Instant instant) {
        if (instant == null) {
            return "";
        }
        return zoned(instant).truncatedTo(ChronoUnit.SECONDS).format(LOCAL_INPUT);
    }

    /**
     * 日時の文字列を読む。オフセット付き（2026-11-19T09:00:00+09:00）を優先し、
     * オフセットがなければ JST とみなす。読めなければ null。
     */
    public static Instant parseDateTime(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        String s = text.trim();
        try {
            return OffsetDateTime.parse(s, ISO_OFFSET).toInstant();
        } catch (DateTimeParseException ignored) {
            // オフセットなしを試す
        }
        try {
            return LocalDateTime.parse(s).atZone(JstClock.ZONE).toInstant();
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    /** 日付の見出し（例: 10月1日（水））。 */
    public static String monthDay(LocalDate date) {
        String dow = date.getDayOfWeek().getDisplayName(TextStyle.SHORT, Locale.JAPANESE);
        return date.getMonthValue() + "月" + date.getDayOfMonth() + "日（" + dow + "）";
    }

    /** 日付の見出し（例: 2026年11月19日（木））。 */
    public static String fullDate(LocalDate date) {
        return date.getYear() + "年" + monthDay(date);
    }

    public static ZonedDateTime zoned(Instant instant) {
        return ZonedDateTime.ofInstant(instant, JstClock.ZONE);
    }

    public static LocalDate dateOf(Instant instant) {
        return zoned(instant).toLocalDate();
    }
}
