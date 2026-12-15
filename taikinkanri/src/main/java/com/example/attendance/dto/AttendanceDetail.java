package com.example.attendance.dto;

import java.util.List;

/**
 * 勤怠の詳細（API-19 の応答、OpenAPI: AttendanceDetail）。
 *
 * @param workMinutes  実労働時間（分）。未退勤は null
 * @param breakMinutes 総休憩時間（分）
 */
public record AttendanceDetail(
        Long attendanceId,
        String workDate,
        String clockInAt,
        String clockOutAt,
        String workLocation,
        Long workMinutes,
        long breakMinutes,
        Long version,
        List<BreakTime> breaks) {
}
