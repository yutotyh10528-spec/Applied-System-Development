package com.example.attendance.security;

import com.example.attendance.service.LoginAttemptService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.URI;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.DefaultRedirectStrategy;
import org.springframework.security.web.RedirectStrategy;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;
import org.springframework.security.web.savedrequest.HttpSessionRequestCache;
import org.springframework.security.web.savedrequest.RequestCache;
import org.springframework.security.web.savedrequest.SavedRequest;
import org.springframework.stereotype.Component;

/**
 * 認証成功時の処理（F-01 手順5・6）。
 * <p>失敗回数をリセットし、セッション切れなどで保存した元の画面へ戻す（L-07）。
 * 権限外の画面・JSON API・GET 以外の要求だった場合はホーム（/home → 権限別の打刻画面）へ。</p>
 */
@Component
public class LoginSuccessHandler implements AuthenticationSuccessHandler {

    private static final Logger log = LoggerFactory.getLogger(LoginSuccessHandler.class);

    private final LoginAttemptService loginAttemptService;
    private final RequestCache requestCache = new HttpSessionRequestCache();
    private final RedirectStrategy redirectStrategy = new DefaultRedirectStrategy();

    public LoginSuccessHandler(LoginAttemptService loginAttemptService) {
        this.loginAttemptService = loginAttemptService;
    }

    @Override
    public void onAuthenticationSuccess(HttpServletRequest request, HttpServletResponse response,
                                        Authentication authentication) throws IOException {
        LoginUser user = (LoginUser) authentication.getPrincipal();
        try {
            loginAttemptService.recordSuccess(user.getUserId());
        } catch (DataAccessException e) {
            log.error("[API-02] 失敗回数のリセットに失敗 userId={} 例外={}", user.getUserId(), e.getClass().getSimpleName());
        }
        log.info("[API-02] ログイン成功 userId={} role={}", user.getUserId(), user.getRole());

        String target = "/home";
        SavedRequest saved = requestCache.getRequest(request, response);
        if (saved != null) {
            requestCache.removeRequest(request, response);
            if (isAllowedReturn(saved, user)) {
                redirectStrategy.sendRedirect(request, response, saved.getRedirectUrl());
                return;
            }
        }
        redirectStrategy.sendRedirect(request, response, target);
    }

    private boolean isAllowedReturn(SavedRequest saved, LoginUser user) {
        if (!"GET".equalsIgnoreCase(saved.getMethod())) {
            return false;
        }
        String path;
        try {
            path = URI.create(saved.getRedirectUrl()).getPath();
        } catch (IllegalArgumentException e) {
            return false;
        }
        if (path == null || path.startsWith("/api/") || path.startsWith("/error") || path.startsWith("/login")) {
            return false;
        }
        return !path.startsWith("/admin") || user.isAdmin();
    }
}
