package com.example.attendance.security;

import com.example.attendance.exception.ErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.csrf.InvalidCsrfTokenException;
import org.springframework.security.web.csrf.MissingCsrfTokenException;
import org.springframework.stereotype.Component;

/**
 * 権限がない操作・CSRF トークンの不一致（E-AUTH-004、S-05・S-07）。
 * <ul>
 *   <li>セッションの期限切れで CSRF トークンがない: 画面は /login?expired、JSON は 401（E-AUTH-003）</li>
 *   <li>それ以外: JSON は 403（E-AUTH-004）、画面はエラーページ（SCR-014）</li>
 * </ul>
 */
@Component
public class AppAccessDeniedHandler implements AccessDeniedHandler {

    private static final Logger log = LoggerFactory.getLogger(AppAccessDeniedHandler.class);

    @Override
    public void handle(HttpServletRequest request, HttpServletResponse response,
                       AccessDeniedException exception) throws IOException {
        boolean csrf = exception instanceof MissingCsrfTokenException || exception instanceof InvalidCsrfTokenException;
        if (csrf && SecurityResponses.hasExpiredSession(request)) {
            if (SecurityResponses.isApi(request)) {
                SecurityResponses.writeJson(response, HttpServletResponse.SC_UNAUTHORIZED, ErrorCode.AUTH_003);
            } else {
                response.sendRedirect(request.getContextPath() + "/login?expired");
            }
            return;
        }
        log.warn("権限拒否 userId={} method={} path={} 理由={}", currentUserId(), request.getMethod(),
                SecurityResponses.sanitizeForLog(request.getRequestURI()), csrf ? "CSRF" : "権限なし");
        if (SecurityResponses.wantsJson(request)) {
            SecurityResponses.writeJson(response, HttpServletResponse.SC_FORBIDDEN, ErrorCode.AUTH_004);
        } else {
            response.sendError(HttpServletResponse.SC_FORBIDDEN);
        }
    }

    private String currentUserId() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof LoginUser user) {
            return String.valueOf(user.getUserId());
        }
        return "-";
    }
}
