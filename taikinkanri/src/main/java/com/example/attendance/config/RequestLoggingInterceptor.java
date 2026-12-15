package com.example.attendance.config;

import com.example.attendance.controller.ApiId;
import com.example.attendance.security.LoginUser;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * 操作ごとのログ（詳細設計 7.2「共通: 日時・利用者ID・操作ID・結果・処理時間」、OP 共通ステップ7）。
 * <ul>
 *   <li>操作ID・利用者IDを MDC に入れ、同じ要求のログすべてに出す</li>
 *   <li>状態を変える要求（POST・PUT）は INFO、参照（GET）は DEBUG</li>
 *   <li>3秒を超えたら WARN</li>
 * </ul>
 * 個人情報・パスワード・CSRFトークン・セッションIDは出力しない。
 */
public class RequestLoggingInterceptor implements HandlerInterceptor {

    private static final Logger log = LoggerFactory.getLogger("operation");
    private static final String START = RequestLoggingInterceptor.class.getName() + ".start";
    private static final long SLOW_MS = 3000;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        request.setAttribute(START, System.nanoTime());
        String opId = handler instanceof HandlerMethod hm && hm.hasMethodAnnotation(ApiId.class)
                ? hm.getMethodAnnotation(ApiId.class).value() : "-";
        MDC.put("opId", opId);
        MDC.put("userId", currentUserId());
        return true;
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) {
        try {
            Object start = request.getAttribute(START);
            if (!(start instanceof Long s)) {
                return;
            }
            long ms = (System.nanoTime() - s) / 1_000_000;
            int status = response.getStatus();
            String method = request.getMethod();
            String path = request.getRequestURI();
            if (ms > SLOW_MS) {
                log.warn("応答時間が3秒を超えました {} {} 結果={} 処理時間={}ms", method, path, status, ms);
            } else if (!"GET".equals(method)) {
                log.info("{} {} 結果={} 処理時間={}ms", method, path, status, ms);
            } else if (log.isDebugEnabled()) {
                log.debug("{} {} 結果={} 処理時間={}ms", method, path, status, ms);
            }
        } finally {
            MDC.remove("opId");
            MDC.remove("userId");
        }
    }

    private static String currentUserId() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof LoginUser user) {
            return String.valueOf(user.getUserId());
        }
        return "-";
    }
}
