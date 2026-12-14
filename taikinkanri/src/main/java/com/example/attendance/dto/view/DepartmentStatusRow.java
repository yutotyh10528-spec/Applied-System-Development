package com.example.attendance.dto.view;

/**
 * 部署内勤怠状況一覧（SCR-007 D-02）の1行。
 *
 * @param stateKey 状態の種類（NOT_STARTED / WORKING / BREAKING / FINISHED）。表示の色分けに使う
 */
public record DepartmentStatusRow(
        String username,
        String location,
        String stateLabel,
        String stateKey,
        String clockIn,
        String clockOut,
        String phone,
        String email) {
}
