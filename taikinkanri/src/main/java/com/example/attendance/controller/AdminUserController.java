package com.example.attendance.controller;

import com.example.attendance.dto.ErrorResponse;
import com.example.attendance.dto.PasswordResetForm;
import com.example.attendance.dto.UserForm;
import com.example.attendance.dto.view.UserSummary;
import com.example.attendance.entity.Role;
import com.example.attendance.exception.BusinessException;
import com.example.attendance.exception.ErrorCode;
import com.example.attendance.exception.InputValidationException;
import com.example.attendance.security.LoginUser;
import com.example.attendance.security.SecurityResponses;
import com.example.attendance.service.AttendanceQueryService;
import com.example.attendance.service.UserService;
import com.example.attendance.util.PhoneNumbers;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * ユーザーの登録（SCR-011）・情報編集とパスワードの設定（SCR-012）・削除（SCR-009 SA-05）。
 * 画面のフォーム送信は成功時に 302 で再表示（PRG）。入力エラーは 400 で画面を再表示する。
 */
@Controller
@RequestMapping("/admin/users")
public class AdminUserController {

    private static final String LIST = "/admin/attendance";

    private final UserService userService;
    private final AttendanceQueryService queryService;

    public AdminUserController(UserService userService, AttendanceQueryService queryService) {
        this.userService = userService;
        this.queryService = queryService;
    }

    /** 新規ユーザー登録画面（API-20）。 */
    @GetMapping("/new")
    @ApiId("API-20")
    public String newForm(Model model) {
        UserForm form = new UserForm();
        form.setRole(Role.ROLE_USER.name());
        prepareNew(model, form, Map.of());
        return "admin/user-new";
    }

    /** 新規ユーザーの登録（API-21）。成功は社員全員勤怠管理表へ。 */
    @PostMapping
    @ApiId("API-21")
    public String create(@AuthenticationPrincipal LoginUser user, @ModelAttribute("form") UserForm form,
                         Model model, HttpServletResponse response) {
        try {
            userService.createUser(form, user.getUserId());
            return "redirect:" + LIST + "?created";
        } catch (InputValidationException e) {
            form.clearPasswords();
            prepareNew(model, form, e.getFieldErrors());
            model.addAttribute("errorMessage", "入力内容を確認してください");
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return "admin/user-new";
        }
    }

    /** ユーザー情報編集画面（API-22）。パスワードの設定欄を含む。 */
    @GetMapping("/{userId}/edit")
    @ApiId("API-22")
    public String editForm(@PathVariable long userId,
                           @RequestParam(required = false) String returnTo,
                           @RequestParam(required = false) String passwordSet,
                           Model model) {
        UserSummary target = queryService.userSummary(userId);
        UserForm form = new UserForm();
        form.setUsername(target.username());
        form.setPhoneNumber(target.phoneNumber() == null ? "" : PhoneNumbers.display(target.phoneNumber()));
        form.setEmail(target.email() == null ? "" : target.email());
        form.setDepartmentId(String.valueOf(target.departmentId()));
        form.setRole(target.role());
        form.setVersion(String.valueOf(target.version()));
        prepareEdit(model, target, form, Map.of(), Map.of(), returnTo);
        if (passwordSet != null) {
            model.addAttribute("successMessage", "パスワードを設定しました（対象の利用者は再ログインが必要）");
        }
        return "admin/user-edit";
    }

    /** ユーザー情報の更新（API-23）。パスワードは含まない。 */
    @PostMapping("/{userId}")
    @ApiId("API-23")
    public String update(@AuthenticationPrincipal LoginUser user, @PathVariable long userId,
                         @ModelAttribute("form") UserForm form,
                         @RequestParam(required = false) String returnTo,
                         Model model, HttpServletResponse response) {
        try {
            userService.updateUser(userId, form, user.getUserId());
            String back = RequestParams.safeReturnTo(returnTo, LIST);
            if (back.startsWith(LIST)) {
                return "redirect:" + back + (back.contains("?") ? "&" : "?") + "updated";
            }
            return "redirect:" + LIST + "?updated";
        } catch (InputValidationException e) {
            UserSummary target = queryService.userSummary(userId);
            prepareEdit(model, target, form, e.getFieldErrors(), Map.of(), returnTo);
            model.addAttribute("errorMessage", "入力内容を確認してください");
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return "admin/user-edit";
        } catch (BusinessException e) {
            if (e.getErrorCode() != ErrorCode.USR_005) {
                throw e;
            }
            UserSummary target = queryService.userSummary(userId);
            prepareEdit(model, target, form, Map.of(), Map.of(), returnTo);
            model.addAttribute("errorMessage", e.getMessage());
            response.setStatus(HttpServletResponse.SC_CONFLICT);
            return "admin/user-edit";
        }
    }

    /**
     * ユーザーの論理削除（API-24、SA-09 の[削除する]）。
     * 画面からの送信は一覧へ戻してメッセージを表示し、JSON を求める要求には ErrorResponse を返す。
     */
    @PostMapping("/{userId}/delete")
    @ApiId("API-24")
    public Object delete(@AuthenticationPrincipal LoginUser user, @PathVariable long userId,
                         @RequestParam(required = false) String version,
                         @RequestParam(required = false) String listQuery,
                         HttpServletRequest request) {
        String query = RequestParams.safeQuery(listQuery);
        String base = LIST + "?" + (query.isEmpty() ? "" : query + "&");
        try {
            userService.deleteUser(userId, RequestParams.parseLong(version), user.getUserId());
            return "redirect:" + base + "deleted";
        } catch (BusinessException e) {
            if (SecurityResponses.wantsJson(request)) {
                return ResponseEntity.status(e.getStatus()).body(ErrorResponse.of(e.getErrorCode(), e.getMessage()));
            }
            return "redirect:" + base + "error=" + e.getErrorCode().code();
        }
    }

    /** 利用者のパスワードの設定（API-25）。対象のセッションを失効し、ロックを解除する。 */
    @PostMapping("/{userId}/password")
    @ApiId("API-25")
    public String setPassword(@AuthenticationPrincipal LoginUser user, @PathVariable long userId,
                              @ModelAttribute("passwordForm") PasswordResetForm passwordForm,
                              @RequestParam(required = false) String returnTo,
                              Model model, HttpServletRequest request, HttpServletResponse response) {
        try {
            userService.setPassword(userId, passwordForm, user.getUserId());
        } catch (InputValidationException e) {
            UserSummary target = queryService.userSummary(userId);
            UserForm form = new UserForm();
            form.setUsername(target.username());
            form.setPhoneNumber(target.phoneNumber() == null ? "" : PhoneNumbers.display(target.phoneNumber()));
            form.setEmail(target.email() == null ? "" : target.email());
            form.setDepartmentId(String.valueOf(target.departmentId()));
            form.setRole(target.role());
            form.setVersion(String.valueOf(target.version()));
            prepareEdit(model, target, form, Map.of(), e.getFieldErrors(), returnTo);
            model.addAttribute("errorMessage", "パスワードを設定できませんでした。入力内容を確認してください");
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return "admin/user-edit";
        }
        if (userId == user.getUserId()) {
            // 自分自身のパスワードを設定した場合は再ログインが必要（F-08 手順5）
            Authentication auth = SecurityContextHolder.getContext().getAuthentication();
            new SecurityContextLogoutHandler().logout(request, response, auth);
            return "redirect:/login?passwordSet";
        }
        String back = RequestParams.safeReturnTo(returnTo, null);
        return "redirect:/admin/users/" + userId + "/edit?passwordSet"
                + (back == null ? "" : "&returnTo=" + java.net.URLEncoder.encode(back, java.nio.charset.StandardCharsets.UTF_8));
    }

    private void prepareNew(Model model, UserForm form, Map<String, String> errors) {
        model.addAttribute("form", form);
        model.addAttribute("errors", errors);
        model.addAttribute("departments", queryService.departmentOptions());
        model.addAttribute("roles", Role.values());
    }

    private void prepareEdit(Model model, UserSummary target, UserForm form, Map<String, String> errors,
                             Map<String, String> passwordErrors, String returnTo) {
        String back = RequestParams.safeReturnTo(returnTo, LIST);
        model.addAttribute("target", target);
        model.addAttribute("form", form);
        model.addAttribute("errors", errors);
        model.addAttribute("passwordErrors", passwordErrors);
        model.addAttribute("departments", queryService.departmentOptions());
        model.addAttribute("roles", Role.values());
        model.addAttribute("returnTo", back);
    }
}
