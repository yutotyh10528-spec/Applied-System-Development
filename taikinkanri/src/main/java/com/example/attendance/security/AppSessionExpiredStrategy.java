package com.example.attendance.security;

import com.example.attendance.exception.ErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.security.web.session.SessionInformationExpiredEvent;
import org.springframework.security.web.session.SessionInformationExpiredStrategy;
import org.springframework.stereotype.Component;

/**
 * 管理者の操作（権限変更・削除・パスワード設定）で失効したセッションのアクセス（S-14、T-32・T-38）。
 * 画面は /login?expired、JSON は 401（E-AUTH-003）。
 */
@Component
public class AppSessionExpiredStrategy implements SessionInformationExpiredStrategy {

    @Override
    public void onExpiredSessionDetected(SessionInformationExpiredEvent event) throws IOException {
        HttpServletRequest request = event.getRequest();
        HttpServletResponse response = event.getResponse();
        if (SecurityResponses.isApi(request)) {
            SecurityResponses.writeJson(response, HttpServletResponse.SC_UNAUTHORIZED, ErrorCode.AUTH_003);
        } else {
            response.sendRedirect(request.getContextPath() + "/login?expired");
        }
    }
}
