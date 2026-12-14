package com.example.attendance.controller;

import com.example.attendance.dto.ProfileForm;
import com.example.attendance.dto.view.UserSummary;
import com.example.attendance.exception.InputValidationException;
import com.example.attendance.security.LoginUser;
import com.example.attendance.service.AttendanceQueryService;
import com.example.attendance.service.UserService;
import com.example.attendance.util.PhoneNumbers;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Map;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;

/** 個人情報変更画面（SCR-006）。電話番号・メールアドレスだけ変更できる（パスワードは変更できない）。 */
@Controller
public class ProfileController {

    private final UserService userService;
    private final AttendanceQueryService queryService;

    public ProfileController(UserService userService, AttendanceQueryService queryService) {
        this.userService = userService;
        this.queryService = queryService;
    }

    @GetMapping("/profile")
    @ApiId("API-14")
    public String show(@AuthenticationPrincipal LoginUser user, Model model) {
        UserSummary me = queryService.userSummary(user.getUserId());
        model.addAttribute("me", me);
        model.addAttribute("form", new ProfileForm(
                me.phoneNumber() == null ? "" : PhoneNumbers.display(me.phoneNumber()),
                me.email() == null ? "" : me.email()));
        model.addAttribute("errors", Map.of());
        return "profile";
    }

    /** 保存（API-15）。成功は出退勤記録表（SCR-005）へ戻り「保存しました」を表示（E-04・基本設計 4.1）。 */
    @PostMapping("/profile")
    @ApiId("API-15")
    public String save(@AuthenticationPrincipal LoginUser user, @ModelAttribute("form") ProfileForm form,
                       Model model, HttpServletResponse response) {
        try {
            userService.updateProfile(user.getUserId(), form);
            return "redirect:/attendance/records?saved";
        } catch (InputValidationException e) {
            model.addAttribute("me", queryService.userSummary(user.getUserId()));
            model.addAttribute("errors", e.getFieldErrors());
            model.addAttribute("errorMessage", "入力内容を確認してください");
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return "profile";
        }
    }
}
