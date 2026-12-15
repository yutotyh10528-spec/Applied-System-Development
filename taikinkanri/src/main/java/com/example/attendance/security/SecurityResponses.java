package com.example.attendance.security;

import com.example.attendance.dto.ErrorResponse;
import com.example.attendance.exception.ErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

/** 画面とJSON APIの振り分けと、フィルターからの JSON エラー応答。 */
public final class SecurityResponses {

    private SecurityResponses() {
    }

    /** JSON API（/api/**）への要求か。 */
    public static boolean isApi(HttpServletRequest request) {
        String uri = request.getRequestURI();
        String ctx = request.getContextPath();
        String path = uri.startsWith(ctx) ? uri.substring(ctx.length()) : uri;
        return path.startsWith("/api/");
    }

    /** JSON を求める要求か（/api/** または fetch の Accept: application/json）。 */
    public static boolean wantsJson(HttpServletRequest request) {
        if (isApi(request)) {
            return true;
        }
        String accept = request.getHeader("Accept");
        return accept != null && accept.contains("application/json") && !accept.contains("text/html");
    }

    /** 要求が無効になったセッションIDを持っているか（セッションの期限切れ）。 */
    public static boolean hasExpiredSession(HttpServletRequest request) {
        return request.getRequestedSessionId() != null && !request.isRequestedSessionIdValid();
    }

    public static void writeJson(HttpServletResponse response, int status, ErrorCode code) throws IOException {
        if (response.isCommitted()) {
            return;
        }
        ErrorResponse body = ErrorResponse.of(code);
        response.setStatus(status);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write("{\"code\":\"" + escape(body.code()) + "\",\"message\":\"" + escape(body.message())
                + "\",\"timestamp\":\"" + escape(body.timestamp()) + "\"}");
    }

    static String escape(String s) {
        StringBuilder sb = new StringBuilder(s.length() + 8);
        for (char c : s.toCharArray()) {
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> {
                    if (c < 0x20) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
                }
            }
        }
        return sb.toString();
    }

    /** ログに出す文字列から改行などを除く（ログの偽装を防ぐ）。 */
    public static String sanitizeForLog(String s) {
        if (s == null) {
            return "";
        }
        String t = s.replaceAll("[\\r\\n\\t\\p{Cntrl}]", "_");
        return t.length() > 60 ? t.substring(0, 60) + "…" : t;
    }
}
