package com.example.attendance.dto;

import java.util.List;

/**
 * 管理者による勤怠の修正（API-19、OpenAPI: AdminAttendanceUpdateRequest）。
 * 日時の形式・前後関係・休憩の重複はサービスで検証する（E-VAL-002／E-VAL-004／E-ATT-005）。
 *
 * @param clockInAt    出勤日時（必須）
 * @param clockOutAt   退勤日時（null は勤務中）
 * @param workLocation 勤務地（必須）
 * @param breaks       休憩の一覧（必須。休憩なしは空配列）
 * @param version      取得時点の版（楽観ロック）
 */
public record AdminAttendanceUpdateRequest(
        String clockInAt,
        String clockOutAt,
        String workLocation,
        List<BreakTime> breaks,
        Long version) {
}
