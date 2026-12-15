package com.example.attendance.exception;

import org.springframework.http.HttpStatus;

/**
 * 業務ルール・入力検証による拒否。画面には message をそのまま表示する。
 * <p>想定内のエラーのためスタックトレースは作らない。</p>
 */
public class BusinessException extends RuntimeException {

    private final ErrorCode errorCode;

    public BusinessException(ErrorCode errorCode) {
        this(errorCode, errorCode.defaultMessage());
    }

    public BusinessException(ErrorCode errorCode, String message) {
        super(message, null, false, false);
        this.errorCode = errorCode;
    }

    public ErrorCode getErrorCode() {
        return errorCode;
    }

    public HttpStatus getStatus() {
        return errorCode.status();
    }
}
