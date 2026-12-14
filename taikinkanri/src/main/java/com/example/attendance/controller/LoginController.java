package com.example.attendance.controller;

import com.example.attendance.exception.ErrorCode;
import com.example.attendance.security.LoginUser;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

/** ログイン画面（SCR-001・SCR-002）と、パスワード忘れ（案内）画面（SCR-003）。 */
@Controller
public class LoginController {

    /** ログイン画面（API-01）。認証の処理（API-02）は Spring Security が行う。 */
    @GetMapping("/login")
    @ApiId("API-01")
    public String login(@AuthenticationPrincipal LoginUser user,
                        @RequestParam(required = false) String error,
                        @RequestParam(required = false) String locked,
                        @RequestParam(required = false) String expired,
                        @RequestParam(required = false) String required,
                        @RequestParam(required = false) String logout,
                        @RequestParam(required = false) String passwordSet,
                        @RequestParam(required = false) String missing,
                        @RequestParam(required = false) String syserror,
                        Model model) {
        if (user != null) {
            return "redirect:/home";
        }
        // SCR-002: 認証失敗・ロックは窓（ダイアログ）で知らせる
        if (locked != null) {
            model.addAttribute("dialogMessage", ErrorCode.AUTH_002.defaultMessage());
        } else if (error != null) {
            model.addAttribute("dialogMessage", ErrorCode.AUTH_001.defaultMessage());
        }
        if ("username".equals(missing)) {
            model.addAttribute("usernameError", "ユーザー名を入力してください");
        } else if ("password".equals(missing)) {
            model.addAttribute("passwordError", "パスワードを入力してください");
        }
        if (syserror != null) {
            model.addAttribute("errorMessage", ErrorCode.SYS_001.defaultMessage());
        }
        // L-07 ほか: 案内
        if (expired != null) {
            model.addAttribute("infoMessage", ErrorCode.AUTH_003.defaultMessage());
        } else if (passwordSet != null) {
            model.addAttribute("infoMessage", "パスワードを設定しました。新しいパスワードで再度ログインしてください");
        } else if (logout != null) {
            model.addAttribute("infoMessage", "ログアウトしました");
        } else if (required != null) {
            model.addAttribute("infoMessage", "ログインしてください");
        }
        return "login";
    }

    /** パスワード忘れ（案内）画面（API-04）。パスワードは管理者だけが設定できる（決定 #20）。 */
    @GetMapping("/password-reset")
    @ApiId("API-04")
    public String passwordReset() {
        return "password-reset";
    }
}
