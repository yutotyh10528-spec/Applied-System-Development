package com.example.attendance.exception;

import org.springframework.http.HttpStatus;

/** エラーコード一覧（詳細設計 7.1）。 */
public enum ErrorCode {

    AUTH_001("E-AUTH-001", HttpStatus.UNAUTHORIZED, "ユーザー名またはパスワードが違います"),
    AUTH_002("E-AUTH-002", HttpStatus.UNAUTHORIZED, "アカウントがロックされています。15分後に再度お試しください"),
    AUTH_003("E-AUTH-003", HttpStatus.UNAUTHORIZED, "ログインの有効期限が切れました。再度ログインしてください"),
    AUTH_004("E-AUTH-004", HttpStatus.FORBIDDEN, "この操作を行う権限がありません"),

    ATT_001("E-ATT-001", HttpStatus.CONFLICT, "本日は既に出勤が記録されています"),
    ATT_002("E-ATT-002", HttpStatus.CONFLICT, "退勤が記録されていない勤務があります。管理者に修正を依頼してください"),
    ATT_003("E-ATT-003", HttpStatus.CONFLICT, "現在の状態ではこの操作を実行できません"),
    ATT_004("E-ATT-004", HttpStatus.CONFLICT, "休憩中です"),
    ATT_005("E-ATT-005", HttpStatus.BAD_REQUEST, "休憩時間が勤務時間外、または他の休憩と重複しています"),
    ATT_006("E-ATT-006", HttpStatus.CONFLICT, "他の操作で更新されています。画面を再読込してください"),
    ATT_007("E-ATT-007", HttpStatus.CONFLICT, "勤務地は当日の勤怠のみ変更できます"),
    /** 設計書の API-19 の 404（勤怠なし）にコードがないため追加した。 */
    ATT_008("E-ATT-008", HttpStatus.NOT_FOUND, "該当する勤怠が見つかりません"),

    VAL_001("E-VAL-001", HttpStatus.BAD_REQUEST, "入力してください"),
    VAL_002("E-VAL-002", HttpStatus.BAD_REQUEST, "形式が正しくありません"),
    VAL_003("E-VAL-003", HttpStatus.BAD_REQUEST, "文字数が正しくありません"),
    VAL_004("E-VAL-004", HttpStatus.BAD_REQUEST, "退勤は出勤より後の日時で入力してください"),

    USR_001("E-USR-001", HttpStatus.BAD_REQUEST, "このユーザー名は既に使用されています"),
    USR_002("E-USR-002", HttpStatus.BAD_REQUEST, "自分自身は削除できません"),
    USR_003("E-USR-003", HttpStatus.BAD_REQUEST, "管理者が1名もいなくなるため変更できません"),
    USR_004("E-USR-004", HttpStatus.BAD_REQUEST, "この部署は登録人数の上限（50名）に達しています"),
    USR_005("E-USR-005", HttpStatus.CONFLICT, "他の操作で更新されています。画面を再読込してください"),
    USR_006("E-USR-006", HttpStatus.NOT_FOUND, "該当するユーザーが見つかりません"),

    SYS_001("E-SYS-001", HttpStatus.INTERNAL_SERVER_ERROR, "データの保存に失敗しました。時間をおいて再度お試しください"),
    SYS_003("E-SYS-003", HttpStatus.INTERNAL_SERVER_ERROR, "システムエラーが発生しました");

    private final String code;
    private final HttpStatus status;
    private final String defaultMessage;

    ErrorCode(String code, HttpStatus status, String defaultMessage) {
        this.code = code;
        this.status = status;
        this.defaultMessage = defaultMessage;
    }

    public String code() {
        return code;
    }

    public HttpStatus status() {
        return status;
    }

    public String defaultMessage() {
        return defaultMessage;
    }
}
