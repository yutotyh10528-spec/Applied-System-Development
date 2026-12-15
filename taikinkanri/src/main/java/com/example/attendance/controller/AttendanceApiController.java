package com.example.attendance.controller;

import com.example.attendance.dto.AttendanceStatus;
import com.example.attendance.dto.ClockInRequest;
import com.example.attendance.dto.LocationRequest;
import com.example.attendance.security.LoginUser;
import com.example.attendance.service.AlertService;
import com.example.attendance.service.AttendanceQueryService;
import com.example.attendance.service.AttendanceService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 打刻・休憩・勤務地・状態取得・音声通知の確認の JSON API（API-06〜API-12）。
 * 対象は常にセッションのユーザー（他人の指定は受け付けない、S-06）。
 */
@RestController
@RequestMapping("/api")
public class AttendanceApiController {

    private final AttendanceService attendanceService;
    private final AttendanceQueryService queryService;
    private final AlertService alertService;

    public AttendanceApiController(AttendanceService attendanceService, AttendanceQueryService queryService,
                                   AlertService alertService) {
        this.attendanceService = attendanceService;
        this.queryService = queryService;
        this.alertService = alertService;
    }

    @GetMapping("/attendance/status")
    @ApiId("API-06")
    public AttendanceStatus status(@AuthenticationPrincipal LoginUser user) {
        return queryService.status(user.getUserId());
    }

    @PostMapping("/attendance/clock-in")
    @ApiId("API-07")
    public ResponseEntity<AttendanceStatus> clockIn(@AuthenticationPrincipal LoginUser user,
                                                    @Valid @RequestBody ClockInRequest request) {
        String message = attendanceService.clockIn(user.getUserId(), request.workLocation());
        return ResponseEntity.status(HttpStatus.CREATED).body(queryService.status(user.getUserId()).withMessage(message));
    }

    @PostMapping("/attendance/clock-out")
    @ApiId("API-08")
    public AttendanceStatus clockOut(@AuthenticationPrincipal LoginUser user) {
        String message = attendanceService.clockOut(user.getUserId());
        return queryService.status(user.getUserId()).withMessage(message);
    }

    @PostMapping("/attendance/break-start")
    @ApiId("API-09")
    public AttendanceStatus breakStart(@AuthenticationPrincipal LoginUser user) {
        String message = attendanceService.breakStart(user.getUserId());
        return queryService.status(user.getUserId()).withMessage(message);
    }

    @PostMapping("/attendance/break-end")
    @ApiId("API-10")
    public AttendanceStatus breakEnd(@AuthenticationPrincipal LoginUser user) {
        String message = attendanceService.breakEnd(user.getUserId());
        return queryService.status(user.getUserId()).withMessage(message);
    }

    @PostMapping("/attendance/location")
    @ApiId("API-11")
    public AttendanceStatus location(@AuthenticationPrincipal LoginUser user,
                                     @Valid @RequestBody LocationRequest request) {
        String message = attendanceService.changeLocation(user.getUserId(), request.workLocation());
        return queryService.status(user.getUserId()).withMessage(message);
    }

    /** 音声通知の確認（API-12、A-13）。204 No Content。 */
    @PostMapping("/alerts/ack")
    @ApiId("API-12")
    public ResponseEntity<Void> acknowledge(@AuthenticationPrincipal LoginUser user) {
        alertService.acknowledge(user.getUserId());
        return ResponseEntity.noContent().build();
    }
}
