package com.example.attendance.controller;

import com.example.attendance.dto.AttendanceStatus;
import com.example.attendance.dto.view.DepartmentStatus;
import com.example.attendance.dto.view.MonthlyRecords;
import com.example.attendance.entity.WorkLocation;
import com.example.attendance.security.LoginUser;
import com.example.attendance.service.AlertService;
import com.example.attendance.service.AttendanceQueryService;
import com.example.attendance.util.JstClock;
import com.example.attendance.util.TimeFormats;
import java.time.LocalDate;
import java.time.YearMonth;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * ホームの振り分け、打刻画面（SCR-004・SCR-008）、出退勤記録表（SCR-005）、部署内勤怠一覧（SCR-007）。
 */
@Controller
public class AttendanceController {

    private final AttendanceQueryService queryService;
    private final AlertService alertService;
    private final JstClock clock;

    public AttendanceController(AttendanceQueryService queryService, AlertService alertService, JstClock clock) {
        this.queryService = queryService;
        this.alertService = alertService;
        this.clock = clock;
    }

    @GetMapping("/")
    public String root() {
        return "redirect:/home";
    }

    /** H-01 [ホーム]・Z-02: 権限に応じた打刻画面へ（/attendance が権限で画面を切り替える）。 */
    @GetMapping("/home")
    @ApiId("HOME")
    public String home() {
        return "redirect:/attendance";
    }

    /** 打刻画面。一般は SCR-004、管理者は SCR-008（管理者機能へのボタンを持つ）。 */
    @GetMapping("/attendance")
    @ApiId("SCR-004")
    public String clock(@AuthenticationPrincipal LoginUser user, Model model) {
        AttendanceStatus status = queryService.status(user.getUserId());
        model.addAttribute("status", status);
        model.addAttribute("locations", WorkLocation.values());
        model.addAttribute("selectedLocation",
                status.workLocation() != null ? status.workLocation() : WorkLocation.HEAD_OFFICE.label());
        LocalDate today = clock.today();
        model.addAttribute("serverTime", clock.now().toEpochMilli());
        model.addAttribute("today", today.toString());
        model.addAttribute("todayLabel", TimeFormats.fullDate(today));
        // 前日以前の勤務（退勤忘れ）は、今日の出勤と見分けられるよう日付も付ける（例: 11月19日（木）08:51）
        boolean previousDayShift = status.workDate() != null && !status.workDate().equals(today.toString());
        String clockInLabel = null;
        if (status.clockInAt() != null) {
            String time = TimeFormats.time(TimeFormats.parseDateTime(status.clockInAt()));
            clockInLabel = previousDayShift ? TimeFormats.monthDay(LocalDate.parse(status.workDate())) + time : time;
        }
        model.addAttribute("clockInLabel", clockInLabel);
        model.addAttribute("previousDayShift", previousDayShift);
        model.addAttribute("alertMessage", alertService.alertMessage());
        model.addAttribute("isAdmin", user.isAdmin());
        return "attendance/clock";
    }

    /** 自分の出退勤記録表（API-13、SCR-005）。 */
    @GetMapping("/attendance/records")
    @ApiId("API-13")
    public String records(@AuthenticationPrincipal LoginUser user,
                          @RequestParam(required = false) String month,
                          @RequestParam(required = false) String saved,
                          Model model) {
        YearMonth current = YearMonth.from(clock.today());
        RequestParams.Parsed<YearMonth> parsed = RequestParams.month(month, current);
        YearMonth target = parsed.value();
        MonthlyRecords records = queryService.monthlyRecords(user.getUserId(), target);
        model.addAttribute("me", queryService.userSummary(user.getUserId()));
        model.addAttribute("records", records);
        model.addAttribute("month", target.toString());
        model.addAttribute("monthLabel", target.getYear() + "年" + target.getMonthValue() + "月");
        model.addAttribute("currentMonth", current.toString());
        model.addAttribute("prevMonth", target.minusMonths(1).toString());
        model.addAttribute("nextMonth", target.isBefore(current) ? target.plusMonths(1).toString() : null);
        model.addAttribute("errorMessage", parsed.error());
        if (saved != null) {
            model.addAttribute("successMessage", "保存しました");
        }
        return "attendance/records";
    }

    /** 同一部署の勤怠状況（API-16、SCR-007）。 */
    @GetMapping("/department/attendance")
    @ApiId("API-16")
    public String department(@AuthenticationPrincipal LoginUser user,
                             @RequestParam(required = false) String date,
                             Model model) {
        LocalDate today = clock.today();
        RequestParams.Parsed<LocalDate> parsed = RequestParams.date(date, today, false);
        LocalDate target = parsed.value();
        DepartmentStatus status = queryService.departmentStatusForUser(user.getUserId(), target);
        model.addAttribute("department", status);
        model.addAttribute("date", target.toString());
        model.addAttribute("dateLabel", TimeFormats.fullDate(target));
        model.addAttribute("today", today.toString());
        model.addAttribute("prevDate", target.minusDays(1).toString());
        model.addAttribute("nextDate", target.isBefore(today) ? target.plusDays(1).toString() : null);
        model.addAttribute("errorMessage", parsed.error());
        return "department/attendance";
    }
}
