package com.example.attendance.dto.view;

/**
 * 社員全員勤怠管理表（SCR-009 SA-04）の1行。
 *
 * @param deleteBlockedMessage 削除できない場合の理由（自分自身・最後の管理者）。削除できる場合は null
 */
public record AdminAttendanceRow(
        Long userId,
        String username,
        boolean admin,
        Long version,
        String departmentName,
        String location,
        String email,
        String phone,
        String workTime,
        String breakTime,
        String stateLabel,
        String deleteBlockedMessage) {
}
