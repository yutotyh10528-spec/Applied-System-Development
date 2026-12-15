package com.example.attendance.util;

import java.util.List;
import java.util.Locale;

/**
 * 社員全員の一覧（SCR-009 SA-03）の「名前行」の判定。
 * <p>ユーザー名は英数字と ._- のため、ローマ字の頭文字から五十音の行を決める
 * （例: taro → た、sato → さ、chiaki → た）。英字以外で始まる名前は「全て」だけに含まれる。</p>
 */
public final class NameRows {

    /** 選択肢（「全て」は空文字で表す）。 */
    public static final List<String> ROWS = List.of("あ", "か", "さ", "た", "な", "は", "ま", "や", "ら", "わ");

    private NameRows() {
    }

    /** 名前行（あ〜わ）。判定できなければ null。 */
    public static String rowOf(String username) {
        if (username == null || username.isEmpty()) {
            return null;
        }
        String s = username.toLowerCase(Locale.ROOT);
        if (s.startsWith("ch")) {
            return "た";
        }
        return switch (s.charAt(0)) {
            case 'a', 'i', 'u', 'e', 'o', 'v' -> "あ";
            case 'k', 'g', 'c', 'q' -> "か";
            case 's', 'z', 'j' -> "さ";
            case 't', 'd' -> "た";
            case 'n' -> "な";
            case 'h', 'b', 'p', 'f' -> "は";
            case 'm' -> "ま";
            case 'y' -> "や";
            case 'r', 'l' -> "ら";
            case 'w' -> "わ";
            default -> null;
        };
    }

    public static boolean isValidRow(String row) {
        return row != null && ROWS.contains(row);
    }
}
