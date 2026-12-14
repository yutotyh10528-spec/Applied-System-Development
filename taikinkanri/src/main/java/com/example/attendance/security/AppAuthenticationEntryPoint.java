package com.example.attendance.security;

import com.example.attendance.exception.ErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.stereotype.Component;

/**
 * 未ログインで保護された画面・API にアクセスしたとき（E-AUTH-003、OP-01 ステップ3）。
 * <ul>
 *   <li>JSON API: 401 と ErrorResponse</li>
 *   <li>セッションの期限切れ: /login?expired（L-07。ログイン後は元の画面へ戻る）</li>
 *   <li>それ以外: /login?required（「ログインしてください」）。トップとホームは /login</li>
 * </ul>
 */
@Component
public class AppAuthenticationEntryPoint implements AuthenticationEntryPoint {

    @Override
    public void commence(HttpServletRequest request, HttpServletResponse response,
                         AuthenticationException authException) throws IOException {
        if (SecurityResponses.isApi(request)) {
            SecurityResponses.writeJson(response, HttpServletResponse.SC_UNAUTHORIZED, ErrorCode.AUTH_003);
            return;
        }
        String ctx = request.getContextPath();
        String path = request.getRequestURI().substring(ctx.length());
        String target;
        if (SecurityResponses.hasExpiredSession(request)) {
            target = "/login?expired";
        } else if (path.isEmpty() || "/".equals(path) || "/home".equals(path)) {
            target = "/login";
        } else {
            target = "/login?required";
        }
        response.sendRedirect(ctx + target);
    }
}
