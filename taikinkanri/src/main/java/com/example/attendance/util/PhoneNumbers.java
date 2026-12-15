package com.example.attendance.util;

import java.text.Normalizer;

/** 電話番号の正規化（保存はハイフンなしの数字）と表示（ハイフン付き）。 */
public final class PhoneNumbers {

    private PhoneNumbers() {
    }

    /**
     * 入力を保存用の形にする。全角数字は半角に、ハイフン・空白は除去する。
     * 空なら null。
     */
    public static String normalize(String raw) {
        if (raw == null) {
            return null;
        }
        String s = Normalizer.normalize(raw, Normalizer.Form.NFKC).trim();
        s = s.replaceAll("[\\s\\-‐‑‒–—―ー－]", "");
        return s.isEmpty() ? null : s;
    }

    /** 保存用の値が 10〜11桁の数字か。 */
    public static boolean isValid(String digits) {
        return digits != null && digits.matches("^[0-9]{10,11}$");
    }

    /** 表示用（例: 09012345678 → 090-1234-5678）。未登録は「未登録」。 */
    public static String display(String digits) {
        if (digits == null || digits.isBlank()) {
            return "未登録";
        }
        if (digits.length() == 11) {
            return digits.substring(0, 3) + "-" + digits.substring(3, 7) + "-" + digits.substring(7);
        }
        if (digits.length() == 10) {
            if (digits.startsWith("03") || digits.startsWith("06")) {
                return digits.substring(0, 2) + "-" + digits.substring(2, 6) + "-" + digits.substring(6);
            }
            return digits.substring(0, 3) + "-" + digits.substring(3, 6) + "-" + digits.substring(6);
        }
        return digits;
    }
}
