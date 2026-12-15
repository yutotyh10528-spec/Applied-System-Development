package com.example.attendance.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.attendance.dto.AdminAttendanceUpdateRequest;
import com.example.attendance.dto.AttendanceDetail;
import com.example.attendance.dto.BreakTime;
import com.example.attendance.entity.Attendance;
import com.example.attendance.entity.Role;
import com.example.attendance.entity.User;
import com.example.attendance.exception.BusinessException;
import com.example.attendance.exception.ErrorCode;
import com.example.attendance.repository.AttendanceChangeLogRepository;
import com.example.attendance.repository.AttendanceRepository;
import com.example.attendance.repository.BreakRecordRepository;
import com.example.attendance.support.IntegrationTestBase;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** 管理者による勤怠の編集（T-33〜T-35、F-05）。 */
class AttendanceAdminServiceTest extends IntegrationTestBase {

    @Autowired
    AttendanceAdminService adminService;
    @Autowired
    AttendanceService attendanceService;
    @Autowired
    AttendanceRepository attendanceRepository;
    @Autowired
    BreakRecordRepository breakRecordRepository;
    @Autowired
    AttendanceChangeLogRepository changeLogRepository;

    long adminId;
    Attendance attendance;

    @BeforeEach
    void setUp() {
        adminId = createUser("admin", "Admin1234", Role.ROLE_ADMIN, "総務部").getId();
        User user = createUser("taro", "Abcd1234", Role.ROLE_USER, "開発部");
        clock.set(LocalDateTime.of(2026, 10, 1, 9, 0));
        attendanceService.clockIn(user.getId(), "本社");
        clock.set(LocalDateTime.of(2026, 10, 1, 12, 0));
        attendanceService.breakStart(user.getId());
        clock.set(LocalDateTime.of(2026, 10, 1, 13, 0));
        attendanceService.breakEnd(user.getId());
        clock.set(LocalDateTime.of(2026, 10, 1, 18, 0));
        attendanceService.clockOut(user.getId());
        clock.set(LocalDateTime.of(2026, 10, 2, 10, 0));
        attendance = attendanceRepository.findAll().get(0);
    }

    private AdminAttendanceUpdateRequest request(String in, String out, List<BreakTime> breaks, Long version) {
        return new AdminAttendanceUpdateRequest(in, out, "在宅", breaks, version);
    }

    private static void assertCode(Throwable t, ErrorCode code) {
        assertThat(t).isInstanceOf(BusinessException.class);
        assertThat(((BusinessException) t).getErrorCode()).isEqualTo(code);
    }

    @Test
    @DisplayName("勤怠を修正すると、休憩を入れ替えて変更ログを残す")
    void update() {
        AttendanceDetail detail = adminService.update(adminId, attendance.getId(), request(
                "2026-10-01T09:00:00+09:00", "2026-10-01T18:00:00+09:00",
                List.of(new BreakTime("2026-10-01T12:00:00+09:00", "2026-10-01T12:30:00+09:00"),
                        new BreakTime("2026-10-01T15:00:00+09:00", "2026-10-01T15:20:00+09:00")),
                attendance.getVersion()));

        assertThat(detail.workMinutes()).isEqualTo(490L);
        assertThat(detail.breakMinutes()).isEqualTo(50L);
        assertThat(detail.workLocation()).isEqualTo("在宅");
        assertThat(detail.version()).isGreaterThan(attendance.getVersion());
        assertThat(breakRecordRepository.findByAttendanceIdOrderByBreakStartAtAsc(attendance.getId())).hasSize(2);
        var logs = changeLogRepository.findByAttendanceIdOrderByChangedAtDesc(attendance.getId());
        assertThat(logs).hasSize(1);
        assertThat(logs.get(0).getChangedBy()).isEqualTo(adminId);
        assertThat(logs.get(0).getBeforeJson()).contains("本社");
        assertThat(logs.get(0).getAfterJson()).contains("在宅").contains("15:20");
    }

    @Test
    @DisplayName("T-33: 退勤を出勤より前にすると E-VAL-004。保存されない")
    void t33_clockOutBeforeClockIn() {
        assertThatThrownBy(() -> adminService.update(adminId, attendance.getId(), request(
                "2026-10-01T09:00:00+09:00", "2026-10-01T08:00:00+09:00", List.of(), attendance.getVersion())))
                .satisfies(t -> assertCode(t, ErrorCode.VAL_004));
        assertThat(changeLogRepository.count()).isZero();
    }

    @Test
    @DisplayName("T-34: 勤務9:00〜18:00 に休憩8:00〜9:00 は E-ATT-005")
    void t34_breakOutsideWork() {
        assertThatThrownBy(() -> adminService.update(adminId, attendance.getId(), request(
                "2026-10-01T09:00:00+09:00", "2026-10-01T18:00:00+09:00",
                List.of(new BreakTime("2026-10-01T08:00:00+09:00", "2026-10-01T09:00:00+09:00")),
                attendance.getVersion())))
                .satisfies(t -> assertCode(t, ErrorCode.ATT_005));
    }

    @Test
    @DisplayName("休憩同士が重複すると E-ATT-005")
    void overlappingBreaks() {
        assertThatThrownBy(() -> adminService.update(adminId, attendance.getId(), request(
                "2026-10-01T09:00:00+09:00", "2026-10-01T18:00:00+09:00",
                List.of(new BreakTime("2026-10-01T12:00:00+09:00", "2026-10-01T13:00:00+09:00"),
                        new BreakTime("2026-10-01T12:30:00+09:00", "2026-10-01T13:30:00+09:00")),
                attendance.getVersion())))
                .satisfies(t -> assertCode(t, ErrorCode.ATT_005));
    }

    @Test
    @DisplayName("T-35: 古い版で保存すると E-ATT-006。2人目の変更は保存されない")
    void t35_optimisticLock() {
        Long staleVersion = attendance.getVersion();
        adminService.update(adminId, attendance.getId(), request(
                "2026-10-01T09:00:00+09:00", "2026-10-01T18:00:00+09:00", List.of(), staleVersion));

        assertThatThrownBy(() -> adminService.update(adminId, attendance.getId(), new AdminAttendanceUpdateRequest(
                "2026-10-01T08:00:00+09:00", "2026-10-01T17:00:00+09:00", "出張", List.of(), staleVersion)))
                .satisfies(t -> assertCode(t, ErrorCode.ATT_006));
        assertThat(attendanceRepository.findById(attendance.getId()).orElseThrow().getWorkLocation().label())
                .isEqualTo("在宅");
    }

    @Test
    @DisplayName("退勤は勤務日の翌日12:00まで（E-VAL-004）。出勤は勤務日の日付（E-VAL-002）")
    void dateRules() {
        assertThatThrownBy(() -> adminService.update(adminId, attendance.getId(), request(
                "2026-10-01T09:00:00+09:00", "2026-10-02T12:00:01+09:00", List.of(), attendance.getVersion())))
                .satisfies(t -> assertCode(t, ErrorCode.VAL_004));
        assertThatThrownBy(() -> adminService.update(adminId, attendance.getId(), request(
                "2026-10-02T09:00:00+09:00", null, List.of(), attendance.getVersion())))
                .satisfies(t -> assertCode(t, ErrorCode.VAL_002));
        assertThatThrownBy(() -> adminService.update(adminId, attendance.getId(), request(
                "not-a-date", null, List.of(), attendance.getVersion())))
                .satisfies(t -> assertCode(t, ErrorCode.VAL_002));
    }

    @Test
    @DisplayName("退勤を空にすると勤務中に戻せる（休憩中の休憩は最後の1件だけ）")
    void reopen() {
        AttendanceDetail detail = adminService.update(adminId, attendance.getId(), request(
                "2026-10-01T09:00:00+09:00", null,
                List.of(new BreakTime("2026-10-01T12:00:00+09:00", null)), attendance.getVersion()));
        assertThat(detail.clockOutAt()).isNull();
        assertThat(detail.workMinutes()).isNull();
    }

    @Test
    @DisplayName("存在しない勤怠は E-ATT-008（404）")
    void notFound() {
        assertThatThrownBy(() -> adminService.update(adminId, 9999L, request(
                "2026-10-01T09:00:00+09:00", null, List.of(), 0L)))
                .satisfies(t -> assertCode(t, ErrorCode.ATT_008));
    }
}
