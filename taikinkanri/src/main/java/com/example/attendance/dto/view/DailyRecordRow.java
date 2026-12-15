package com.example.attendance.dto.view;

import java.util.List;

/**
 * 日別の表（SCR-005 R-02・SCR-010 U-04）の1行。表示用の文字列は作成済み。
 *
 * @param clockInInput  勤怠編集ダイアログ（SCR-013）の初期値（yyyy-MM-ddTHH:mm:ss）
 * @param clockOutInput 同上（未退勤は空）
 * @param breaksJson    同上の休憩の一覧（JSON 配列）
 */
public record DailyRecordRow(
        Long attendanceId,
        Long version,
        String workDate,
        String dateLabel,
        String location,
        String clockIn,
        String clockOut,
        List<String> breakStarts,
        List<String> breakEnds,
        String workTime,
        String breakTime,
        boolean finished,
        String clockInInput,
        String clockOutInput,
        String breaksJson) {
}
