package com.example.attendance.controller;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.regex.Pattern;

/**
 * 画面のクエリパラメータの検証（OP-12 ステップ4）。
 * 形式が正しくない・未来の指定は、当月（当日）の表示に戻してメッセージを出す。
 */
final class RequestParams {

    /** 戻り先として受け付ける画面内のURL（オープンリダイレクトを防ぐ）。 */
    private static final Pattern RETURN_TO = Pattern.compile(
            "^/admin/(attendance|users/\\d+/attendance)(\\?[A-Za-z0-9=&%_.\\-]*)?$");
    private static final Pattern QUERY = Pattern.compile("^[A-Za-z0-9=&%_.\\-]*$");

    private RequestParams() {
    }

    /** 検証の結果（値とエラーメッセージ）。 */
    record Parsed<T>(T value, String error) {
    }

    static Parsed<YearMonth> month(String raw, YearMonth current) {
        if (raw == null || raw.isBlank()) {
            return new Parsed<>(current, null);
        }
        if (!raw.trim().matches("^\\d{4}-\\d{2}$")) {
            return new Parsed<>(current, "年月の形式が正しくありません");
        }
        try {
            YearMonth ym = YearMonth.parse(raw.trim());
            if (ym.isAfter(current)) {
                return new Parsed<>(current, "未来の月は表示できません");
            }
            return new Parsed<>(ym, null);
        } catch (DateTimeParseException e) {
            return new Parsed<>(current, "年月の形式が正しくありません");
        }
    }

    static Parsed<LocalDate> date(String raw, LocalDate today, boolean allowFuture) {
        if (raw == null || raw.isBlank()) {
            return new Parsed<>(today, null);
        }
        if (!raw.trim().matches("^\\d{4}-\\d{2}-\\d{2}$")) {
            return new Parsed<>(today, "日付の形式が正しくありません");
        }
        try {
            LocalDate d = LocalDate.parse(raw.trim());
            if (!allowFuture && d.isAfter(today)) {
                return new Parsed<>(today, "未来の日付は表示できません");
            }
            return new Parsed<>(d, null);
        } catch (DateTimeParseException e) {
            return new Parsed<>(today, "日付の形式が正しくありません");
        }
    }

    static Long parseLong(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return Long.valueOf(raw.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    static int parsePage(String raw) {
        Long v = parseLong(raw);
        if (v == null || v < 1 || v > 100_000) {
            return 1;
        }
        return v.intValue();
    }

    /** 戻り先のURL（画面内の一覧・詳細だけ）。不正なら既定値。 */
    static String safeReturnTo(String raw, String fallback) {
        if (raw != null && raw.length() <= 500 && RETURN_TO.matcher(raw).matches()) {
            return raw;
        }
        return fallback;
    }

    /** 一覧の絞り込み条件（クエリ文字列）。不正なら空。 */
    static String safeQuery(String raw) {
        if (raw != null && raw.length() <= 300 && QUERY.matcher(raw).matches()) {
            return raw;
        }
        return "";
    }
}
