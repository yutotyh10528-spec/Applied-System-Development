package com.example.attendance.dto.view;

/**
 * 月間合計（SCR-005 R-03・SCR-010 U-05）。退勤済みの勤怠を集計する。
 * 合計は日ごとの値（分未満切り捨て済み）の和とし、表の各行の合計と一致させる。
 */
public record MonthlySummary(
        String totalWork,
        int days,
        String totalBreak,
        long totalWorkMinutes,
        long totalBreakMinutes) {
}
