package com.example.attendance.controller;

import com.example.attendance.dto.ErrorResponse;
import com.example.attendance.exception.BusinessException;
import com.example.attendance.exception.ErrorCode;
import com.example.attendance.security.SecurityResponses;
import jakarta.persistence.PersistenceException;
import jakarta.servlet.http.HttpServletRequest;
import java.sql.SQLException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.transaction.TransactionException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

/**
 * 例外の共通処理（詳細設計 6. ステップ5・6、7.1）。
 * <ul>
 *   <li>業務ルール・入力の拒否: JSON は ErrorResponse（コードに応じた状態）、画面はエラーページ</li>
 *   <li>DB 障害: ロールバック済み。E-SYS-001（500）。詳細は ERROR ログだけに出す</li>
 *   <li>想定外の例外: E-SYS-003（500）。スタックトレースはログだけ</li>
 * </ul>
 */
@ControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(BusinessException.class)
    public Object handleBusiness(BusinessException ex, HttpServletRequest request) {
        ErrorCode code = ex.getErrorCode();
        if (code == ErrorCode.AUTH_004 || code == ErrorCode.ATT_007) {
            log.warn("不正な操作の試行 コード={}", code.code());
        } else {
            log.info("業務ルールによる拒否 コード={}", code.code());
        }
        if (SecurityResponses.wantsJson(request)) {
            return ResponseEntity.status(ex.getStatus()).body(ErrorResponse.of(code, ex.getMessage()));
        }
        return ErrorPages.view(ex.getStatus().value(), ex.getMessage());
    }

    /** 入力の形式（JSON の形式・Bean Validation・型変換）の誤り。E-VAL-002（400）。 */
    @ExceptionHandler({MethodArgumentNotValidException.class, HttpMessageNotReadableException.class,
            MethodArgumentTypeMismatchException.class})
    public Object handleInvalidInput(Exception ex, HttpServletRequest request) {
        String message = "入力の形式が正しくありません";
        if (ex instanceof MethodArgumentNotValidException manv && manv.getBindingResult().getFieldError() != null) {
            message = manv.getBindingResult().getFieldError().getDefaultMessage();
        }
        log.info("入力の形式の誤り 例外={}", ex.getClass().getSimpleName());
        if (SecurityResponses.wantsJson(request)) {
            return ResponseEntity.badRequest().body(ErrorResponse.of(ErrorCode.VAL_002, message));
        }
        return ErrorPages.view(400, null);
    }

    /** DB 障害（接続断・ロック待ちのタイムアウト・想定外の DB 例外）。 */
    @ExceptionHandler({DataAccessException.class, TransactionException.class, PersistenceException.class})
    public Object handleDatabase(Exception ex, HttpServletRequest request) {
        log.error("DB障害 例外={} SQLState={}", ex.getClass().getSimpleName(), sqlState(ex));
        if (SecurityResponses.wantsJson(request)) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(ErrorResponse.of(ErrorCode.SYS_001));
        }
        return ErrorPages.view(500, ErrorCode.SYS_001.defaultMessage());
    }

    /** そのほかの例外。フレームワークの例外（404・405 など）はその状態のまま返す。 */
    @ExceptionHandler(Exception.class)
    public Object handleOther(Exception ex, HttpServletRequest request) throws Exception {
        if (ex instanceof org.springframework.web.ErrorResponse er) {
            int status = er.getStatusCode().value();
            if (SecurityResponses.wantsJson(request)) {
                ErrorCode code = status == 405 || status == 400 || status == 415 ? ErrorCode.VAL_002 : ErrorCode.SYS_003;
                return ResponseEntity.status(status).body(ErrorResponse.of(code, ErrorPages.messageFor(status)));
            }
            return ErrorPages.view(status, null);
        }
        if (ex instanceof org.springframework.security.access.AccessDeniedException
                || ex instanceof org.springframework.security.core.AuthenticationException) {
            throw ex; // Spring Security に任せる
        }
        log.error("想定外の例外", ex);
        if (SecurityResponses.wantsJson(request)) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(ErrorResponse.of(ErrorCode.SYS_003));
        }
        return ErrorPages.view(500, null);
    }

    private static String sqlState(Throwable ex) {
        Throwable t = ex;
        while (t != null) {
            if (t instanceof SQLException sql) {
                return sql.getSQLState();
            }
            t = t.getCause();
        }
        return "-";
    }
}
