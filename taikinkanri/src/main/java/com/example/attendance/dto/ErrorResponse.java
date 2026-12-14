package com.example.attendance.dto;

import com.example.attendance.exception.ErrorCode;
import com.example.attendance.util.TimeFormats;
import java.time.Instant;

/**
 * JSON のエラー応答（詳細設計 2.2）。スタックトレースは含めない。
 *
 * @param code      エラーコード（E-xxx-nnn）
 * @param message   画面に表示する文言
 * @param timestamp 発生日時（ISO-8601 +09:00）
 */
public record ErrorResponse(String code, String message, String timestamp) {

    public static ErrorResponse of(ErrorCode code, String message) {
        return new ErrorResponse(code.code(), message, TimeFormats.iso(Instant.now()));
    }

    public static ErrorResponse of(ErrorCode code) {
        return of(code, code.defaultMessage());
    }
}
