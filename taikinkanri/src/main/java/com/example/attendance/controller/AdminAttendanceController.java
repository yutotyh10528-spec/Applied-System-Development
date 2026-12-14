package com.example.attendance.controller;

import com.example.attendance.dto.AdminAttendanceUpdateRequest;
import com.example.attendance.dto.AttendanceDetail;
import com.example.attendance.dto.view.AdminAttendancePage;
import com.example.attendance.dto.view.MonthlyRecords;
import com.example.attendance.dto.view.UserSummary;
import com.example.attendance.entity.WorkLocation;
import com.example.attendance.exception.ErrorCode;
import com.example.attendance.security.LoginUser;
import com.example.attendance.service.AttendanceAdminService;
import com.example.attendance.service.AttendanceQueryService;
import com.example.attendance.util.JstClock;
import com.example.attendance.util.NameRows;
import com.example.attendance.util.TimeFormats;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.util.UriComponentsBuilder;

/**
 * 社員全員勤怠管理表（SCR-009）・社員ごとの詳細勤怠管理表（SCR-010）・勤怠の編集 API（API-19）。
 * ROLE_ADMIN のみ（SecurityConfig で /admin/**・/api/admin/** を制限）。
 */
@Controller
public class AdminAttendanceController {

    private final AttendanceQueryService queryService;
    private final AttendanceAdminService adminService;
    private final JstClock clock;

    public AdminAttendanceController(AttendanceQueryService queryService, AttendanceAdminService adminService,
                                     JstClock clock) {
        this.queryService = queryService;
        this.adminService = adminService;
        this.clock = clock;
    }

    /** 社員全員の指定日の勤怠（API-17）。日付・部署・名前行で絞り込み、1ページ50名。 */
    @GetMapping("/admin/attendance")
    @ApiId("API-17")
    public String list(@AuthenticationPrincipal LoginUser user,
                       @RequestParam(required = false) String date,
                       @RequestParam(required = false) String departmentId,
                       @RequestParam(required = false) String initial,
                       @RequestParam(required = false) String page,
                       @RequestParam(required = false) String created,
                       @RequestParam(required = false) String updated,
                       @RequestParam(required = false) String deleted,
                       @RequestParam(required = false) String error,
                       Model model) {
        LocalDate today = clock.today();
        List<String> errors = new ArrayList<>();
        RequestParams.Parsed<LocalDate> parsedDate = RequestParams.date(date, today, true);
        if (parsedDate.error() != null) {
            errors.add(parsedDate.error());
        }
        Long deptId = null;
        if (departmentId != null && !departmentId.isBlank()) {
            deptId = RequestParams.parseLong(departmentId);
            if (!queryService.departmentExists(deptId)) {
                errors.add("部署の指定が正しくありません");
                deptId = null;
            }
        }
        String row = null;
        if (initial != null && !initial.isBlank()) {
            if (NameRows.isValidRow(initial.trim())) {
                row = initial.trim();
            } else {
                errors.add("名前行の指定が正しくありません");
            }
        }
        LocalDate target = parsedDate.value();
        AdminAttendancePage data = queryService.adminList(target, deptId, row, RequestParams.parsePage(page), user.getUserId());

        model.addAttribute("page", data);
        model.addAttribute("date", target.toString());
        model.addAttribute("dateLabel", TimeFormats.fullDate(target));
        model.addAttribute("departmentId", deptId);
        model.addAttribute("initial", row);
        model.addAttribute("departments", queryService.departmentOptions());
        model.addAttribute("rows", NameRows.ROWS);
        String listQuery = listQuery(target, deptId, row, data.page());
        model.addAttribute("listQuery", listQuery);
        model.addAttribute("returnTo", "/admin/attendance?" + listQuery);

        if (!errors.isEmpty()) {
            model.addAttribute("errorMessage", String.join("／", errors));
        } else if (error != null) {
            model.addAttribute("errorMessage", messageForCode(error));
        }
        if (created != null) {
            model.addAttribute("successMessage", "ユーザーを登録しました");
        } else if (updated != null) {
            model.addAttribute("successMessage", "ユーザー情報を更新しました");
        } else if (deleted != null) {
            model.addAttribute("successMessage", "ユーザーを削除しました");
        }
        return "admin/attendance";
    }

    /** 指定ユーザーの月別の記録と月間合計（API-18）。 */
    @GetMapping("/admin/users/{userId}/attendance")
    @ApiId("API-18")
    public String detail(@PathVariable long userId,
                         @RequestParam(required = false) String month,
                         @RequestParam(required = false) String back,
                         @RequestParam(required = false) String attendanceUpdated,
                         Model model) {
        UserSummary target = queryService.userSummary(userId);
        YearMonth current = YearMonth.from(clock.today());
        RequestParams.Parsed<YearMonth> parsed = RequestParams.month(month, current);
        YearMonth ym = parsed.value();
        MonthlyRecords records = queryService.monthlyRecords(userId, ym);
        String safeBack = RequestParams.safeQuery(back);

        model.addAttribute("target", target);
        model.addAttribute("records", records);
        model.addAttribute("month", ym.toString());
        model.addAttribute("monthLabel", ym.getYear() + "年" + ym.getMonthValue() + "月");
        model.addAttribute("currentMonth", current.toString());
        model.addAttribute("prevMonth", ym.minusMonths(1).toString());
        model.addAttribute("nextMonth", ym.isBefore(current) ? ym.plusMonths(1).toString() : null);
        model.addAttribute("back", safeBack);
        model.addAttribute("backUrl", "/admin/attendance" + (safeBack.isEmpty() ? "" : "?" + safeBack));
        model.addAttribute("returnTo", UriComponentsBuilder.fromPath("/admin/users/" + userId + "/attendance")
                .queryParam("month", ym.toString())
                .queryParam("back", safeBack)
                .encode().build().toUriString());
        model.addAttribute("locations", WorkLocation.values());
        model.addAttribute("errorMessage", parsed.error());
        if (attendanceUpdated != null) {
            model.addAttribute("successMessage", "勤怠を更新しました");
        }
        return "admin/user-attendance";
    }

    /** 勤怠の修正（API-19）。 */
    @PutMapping("/api/admin/attendances/{attendanceId}")
    @ResponseBody
    @ApiId("API-19")
    public AttendanceDetail update(@AuthenticationPrincipal LoginUser user, @PathVariable long attendanceId,
                                   @RequestBody AdminAttendanceUpdateRequest request) {
        return adminService.update(user.getUserId(), attendanceId, request);
    }

    static String listQuery(LocalDate date, Long departmentId, String initial, int page) {
        UriComponentsBuilder b = UriComponentsBuilder.newInstance().queryParam("date", date.toString());
        if (departmentId != null) {
            b.queryParam("departmentId", departmentId);
        }
        if (initial != null) {
            b.queryParam("initial", initial);
        }
        b.queryParam("page", page);
        String q = b.encode().build().getQuery();
        return q == null ? "" : q;
    }

    static String messageForCode(String code) {
        for (ErrorCode c : ErrorCode.values()) {
            if (c.code().equals(code)) {
                return c.defaultMessage();
            }
        }
        return null;
    }
}
