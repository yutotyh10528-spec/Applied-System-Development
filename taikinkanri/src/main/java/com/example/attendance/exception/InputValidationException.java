package com.example.attendance.exception;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 画面の入力エラー（項目ごとのメッセージを持つ）。
 * <p>コードは最初のエラーのもの（E-VAL-001／E-VAL-002／E-VAL-003／E-USR-xxx）。</p>
 */
public class InputValidationException extends BusinessException {

    private final Map<String, String> fieldErrors;

    public InputValidationException(ErrorCode errorCode, Map<String, String> fieldErrors) {
        super(errorCode, fieldErrors.isEmpty() ? errorCode.defaultMessage() : fieldErrors.values().iterator().next());
        this.fieldErrors = Collections.unmodifiableMap(new LinkedHashMap<>(fieldErrors));
    }

    public static InputValidationException of(ErrorCode code, String field, String message) {
        Map<String, String> errors = new LinkedHashMap<>();
        errors.put(field, message);
        return new InputValidationException(code, errors);
    }

    public Map<String, String> getFieldErrors() {
        return fieldErrors;
    }
}
