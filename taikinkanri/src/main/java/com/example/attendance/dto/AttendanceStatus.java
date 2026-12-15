package com.example.attendance.dto;

/**
 * 当日の状態（API-06 ほか打刻 API の応答。OpenAPI: AttendanceStatus）。
 *
 * @param state        NOT_STARTED / WORKING / BREAKING / FINISHED
 * @param workDate     勤務日（yyyy-MM-dd）。未出勤は null
 * @param clockInAt    出勤日時（ISO-8601 +09:00）
 * @param clockOutAt   退勤日時（ISO-8601 +09:00）
 * @param workLocation 勤務地（本社・支社・在宅・出張）
 * @param alertVoice   音声通知を再生するか
 * @param message      画面に表示する文言（操作の結果・警告）
 */
public record AttendanceStatus(
        String state,
        String workDate,
        String clockInAt,
        String clockOutAt,
        String workLocation,
        boolean alertVoice,
        String message) {

    public static final String NOT_STARTED = "NOT_STARTED";
    public static final String WORKING = "WORKING";
    public static final String BREAKING = "BREAKING";
    public static final String FINISHED = "FINISHED";

    public AttendanceStatus withMessage(String newMessage) {
        return new AttendanceStatus(state, workDate, clockInAt, clockOutAt, workLocation, alertVoice, newMessage);
    }

    /** 画面の表示名（未出勤／勤務中／休憩中／退勤済）。 */
    public String stateLabel() {
        return switch (state) {
            case WORKING -> "勤務中";
            case BREAKING -> "休憩中";
            case FINISHED -> "退勤済";
            default -> "未出勤";
        };
    }
}
