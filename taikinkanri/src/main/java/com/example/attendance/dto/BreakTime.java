package com.example.attendance.dto;

/**
 * 休憩の区間（OpenAPI: BreakTime）。日時は ISO-8601（+09:00）。
 *
 * @param breakStartAt 休憩開始日時
 * @param breakEndAt   休憩終了日時（null は休憩中）
 */
public record BreakTime(String breakStartAt, String breakEndAt) {
}
