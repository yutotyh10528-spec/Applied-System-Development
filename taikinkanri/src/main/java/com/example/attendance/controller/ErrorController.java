package com.example.attendance.controller;

import com.example.attendance.dto.ErrorResponse;
import com.example.attendance.exception.ErrorCode;
import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.RequestMapping;

/**
 * エラーページ（SCR-014、Z-01・Z-02）。403・404・500 の別に汎用メッセージを表示する。
 * JSON API のエラーは ErrorResponse で返す。スタックトレースは返さない（S-12）。
 */
@Controller
public class ErrorController implements org.springframework.boot.webmvc.error.ErrorController {

    @RequestMapping("/error")
    public Object error(HttpServletRequest request) {
        Object code = request.getAttribute(RequestDispatcher.ERROR_STATUS_CODE);
        int status = code instanceof Integer i ? i : 500;
        Object uri = request.getAttribute(RequestDispatcher.ERROR_REQUEST_URI);
        if (uri instanceof String path && path.startsWith(request.getContextPath() + "/api/")) {
            ErrorCode errorCode = switch (status) {
                case 401 -> ErrorCode.AUTH_003;
                case 403 -> ErrorCode.AUTH_004;
                default -> ErrorCode.SYS_003;
            };
            String message = status == 404 ? "ページを表示できません" : errorCode.defaultMessage();
            return ResponseEntity.status(HttpStatus.valueOf(status)).body(ErrorResponse.of(errorCode, message));
        }
        return ErrorPages.view(status, null);
    }
}
