package com.example.attendance.security;

import com.example.attendance.service.LoginAttemptService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.InternalAuthenticationServiceException;
import org.springframework.security.authentication.LockedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.authentication.AuthenticationFailureHandler;
import org.springframework.stereotype.Component;

/**
 * 認証失敗時の処理（F-01 手順3〜5、OP-01）。
 * <ul>
 *   <li>未入力: /login?missing=username|password（E-VAL-001。失敗回数は数えない）</li>
 *   <li>ロック中: /login?locked（E-AUTH-002）</li>
 *   <li>認証失敗: 失敗回数を加算し、5回目でロック → /login?locked。それ以外は /login?error（E-AUTH-001）</li>
 *   <li>DB障害: /login?syserror（E-SYS-001）</li>
 * </ul>
 * ログにはユーザー名・結果・IPを記録し、パスワードは記録しない。
 */
@Component
public class LoginFailureHandler implements AuthenticationFailureHandler {

    private static final Logger log = LoggerFactory.getLogger(LoginFailureHandler.class);

    private final LoginAttemptService loginAttemptService;

    public LoginFailureHandler(LoginAttemptService loginAttemptService) {
        this.loginAttemptService = loginAttemptService;
    }

    @Override
    public void onAuthenticationFailure(HttpServletRequest request, HttpServletResponse response,
                                        AuthenticationException exception) throws IOException {
        String username = request.getParameter("username");
        username = username == null ? "" : username.trim();
        String password = request.getParameter("password");
        String ip = request.getRemoteAddr();
        String logName = SecurityResponses.sanitizeForLog(username);

        if (username.isEmpty()) {
            redirect(request, response, "/login?missing=username");
            return;
        }
        if (password == null || password.isEmpty()) {
            redirect(request, response, "/login?missing=password");
            return;
        }
        if (exception instanceof LockedException) {
            log.warn("[API-02] 認証拒否（ロック中） username={} ip={}", logName, ip);
            redirect(request, response, "/login?locked");
            return;
        }
        if (exception instanceof InternalAuthenticationServiceException) {
            log.error("[API-02] 認証処理でエラー username={} ip={} 例外={}", logName, ip,
                    exception.getCause() == null ? exception.getClass().getSimpleName()
                            : exception.getCause().getClass().getSimpleName());
            redirect(request, response, "/login?syserror");
            return;
        }
        if (exception instanceof BadCredentialsException) {
            boolean locked;
            try {
                locked = loginAttemptService.recordFailure(username);
            } catch (DataAccessException e) {
                log.error("[API-02] 認証失敗回数の記録に失敗 username={} 例外={}", logName, e.getClass().getSimpleName());
                redirect(request, response, "/login?syserror");
                return;
            }
            if (locked) {
                log.warn("[API-02] 連続失敗のためアカウントをロック username={} ip={}", logName, ip);
                redirect(request, response, "/login?locked");
            } else {
                log.warn("[API-02] 認証失敗 username={} ip={}", logName, ip);
                redirect(request, response, "/login?error");
            }
            return;
        }
        log.warn("[API-02] 認証失敗 username={} ip={} 理由={}", logName, ip, exception.getClass().getSimpleName());
        redirect(request, response, "/login?error");
    }

    private void redirect(HttpServletRequest request, HttpServletResponse response, String path) throws IOException {
        response.sendRedirect(request.getContextPath() + path);
    }
}
