package com.example.attendance.entity;

import java.util.Optional;

/** 勤務地の4値。画面の選択肢と DB の CHECK 制約（本社・支社・在宅・出張）に一致させる。 */
public enum WorkLocation {
    HEAD_OFFICE("本社"),
    BRANCH("支社"),
    REMOTE("在宅"),
    BUSINESS_TRIP("出張");

    private final String label;

    WorkLocation(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    /** 表示名（本社 など）から読む。4値以外は空。 */
    public static Optional<WorkLocation> fromLabel(String label) {
        if (label == null) {
            return Optional.empty();
        }
        String s = label.trim();
        for (WorkLocation w : values()) {
            if (w.label.equals(s)) {
                return Optional.of(w);
            }
        }
        return Optional.empty();
    }
}
