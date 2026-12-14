package com.example.attendance.controller;

import org.springframework.http.HttpStatusCode;
import org.springframework.web.servlet.ModelAndView;

/** エラーページ（SCR-014）の表示内容。例外の詳細は出さない（S-12）。 */
final class ErrorPages {

    private ErrorPages() {
    }

    static String messageFor(int status) {
        return switch (status) {
            case 401 -> "ログインの有効期限が切れました。再度ログインしてください";
            case 403 -> "この操作を行う権限がありません";
            case 404 -> "お探しのページは見つかりません";
            case 405, 400 -> "この操作は受け付けられません";
            default -> status >= 500 ? "システムエラーが発生しました" : "ページを表示できません";
        };
    }

    static ModelAndView view(int status, String message) {
        ModelAndView mav = new ModelAndView("error");
        mav.addObject("status", status);
        mav.addObject("errorMessage", message == null ? messageFor(status) : message);
        mav.setStatus(HttpStatusCode.valueOf(status));
        return mav;
    }
}
