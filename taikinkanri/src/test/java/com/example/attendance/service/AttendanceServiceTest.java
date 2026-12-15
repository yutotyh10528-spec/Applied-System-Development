package com.example.attendance.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.attendance.dto.AttendanceStatus;
import com.example.attendance.entity.Attendance;
import com.example.attendance.entity.BreakRecord;
import com.example.attendance.entity.Role;
import com.example.attendance.entity.User;
import com.example.attendance.entity.WorkLocation;
import com.example.attendance.exception.BusinessException;
import com.example.attendance.exception.ErrorCode;
import com.example.attendance.repository.AttendanceRepository;
import com.example.attendance.repository.BreakRecordRepository;
import com.example.attendance.support.IntegrationTestBase;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** 打刻（T-06〜T-15、T-19、T-20）と当日の状態。 */
class AttendanceServiceTest extends IntegrationTestBase {

    @Autowired
    AttendanceService service;
    @Autowired
    AttendanceQueryService queryService;
    @Autowired
    AttendanceRepository attendanceRepository;
    @Autowired
    BreakRecordRepository breakRecordRepository;

    long userId;

    @BeforeEach
    void setUp() {
        User user = createUser("taro", "Abcd1234", Role.ROLE_USER, "開発部");
        userId = user.getId();
    }

    private static void assertCode(Throwable t, ErrorCode code) {
        assertThat(t).isInstanceOf(BusinessException.class);
        assertThat(((BusinessException) t).getErrorCode()).isEqualTo(code);
    }

    @Test
    @DisplayName("T-06: 勤務地=在宅で出勤すると当日の行が作られる")
    void t06_clockIn() {
        String message = service.clockIn(userId, "在宅");

        assertThat(message).isEqualTo("出勤を記録しました（9:00）");
        Attendance a = attendanceRepository.findByUserIdAndWorkDate(userId, LocalDate.of(2026, 11, 19)).orElseThrow();
        assertThat(a.getWorkLocation()).isEqualTo(WorkLocation.REMOTE);
        assertThat(a.getClockInAt()).isEqualTo(clock.instant());
        assertThat(a.getClockOutAt()).isNull();
    }

    @Test
    @DisplayName("T-07: 本日の勤怠がある（退勤済み）と E-ATT-001。行は増えない")
    void t07_duplicateClockIn() {
        service.clockIn(userId, "本社");
        clock.advance(Duration.ofHours(9));
        service.clockOut(userId);
        clock.advance(Duration.ofMinutes(1));

        assertThatThrownBy(() -> service.clockIn(userId, "本社")).satisfies(t -> assertCode(t, ErrorCode.ATT_001));
        assertThat(attendanceRepository.count()).isEqualTo(1);
    }

    @Test
    @DisplayName("T-08: 前日の勤務に退勤がないと E-ATT-002。新しい行は作られない")
    void t08_openPreviousDay() {
        clock.set(LocalDateTime.of(2026, 11, 18, 9, 0));
        service.clockIn(userId, "本社");
        clock.set(LocalDateTime.of(2026, 11, 19, 9, 0));

        assertThatThrownBy(() -> service.clockIn(userId, "本社")).satisfies(t -> assertCode(t, ErrorCode.ATT_002));
        assertThat(attendanceRepository.count()).isEqualTo(1);
    }

    @Test
    @DisplayName("T-09: 勤務中に退勤すると clock_out_at が現在時刻になる")
    void t09_clockOut() {
        service.clockIn(userId, "本社");
        clock.advance(Duration.ofHours(9));

        assertThat(service.clockOut(userId)).isEqualTo("退勤を記録しました");
        Attendance a = attendanceRepository.findByUserIdAndWorkDate(userId, LocalDate.of(2026, 11, 19)).orElseThrow();
        assertThat(a.getClockOutAt()).isEqualTo(clock.instant());
    }

    @Test
    @DisplayName("T-10: 未出勤で退勤すると E-ATT-003")
    void t10_clockOutWithoutClockIn() {
        assertThatThrownBy(() -> service.clockOut(userId)).satisfies(t -> assertCode(t, ErrorCode.ATT_003));
    }

    @Test
    @DisplayName("T-11: 勤務中に休憩開始すると break_end_at が NULL の行が作られる")
    void t11_breakStart() {
        Attendance a = clockedIn();
        clock.advance(Duration.ofHours(3));

        service.breakStart(userId);
        List<BreakRecord> breaks = breakRecordRepository.findByAttendanceIdOrderByBreakStartAtAsc(a.getId());
        assertThat(breaks).hasSize(1);
        assertThat(breaks.get(0).getBreakEndAt()).isNull();
    }

    @Test
    @DisplayName("T-12: 休憩中に休憩開始すると E-ATT-004（二重開始の防止）")
    void t12_doubleBreakStart() {
        Attendance a = clockedIn();
        clock.advance(Duration.ofHours(3));
        service.breakStart(userId);
        clock.advance(Duration.ofSeconds(1));

        assertThatThrownBy(() -> service.breakStart(userId))
                .satisfies(t -> assertCode(t, ErrorCode.ATT_004))
                .hasMessage("休憩中です");
        assertThat(breakRecordRepository.findByAttendanceIdOrderByBreakStartAtAsc(a.getId())).hasSize(1);
    }

    @Test
    @DisplayName("T-13: 休憩中に休憩終了すると break_end_at が現在時刻になる")
    void t13_breakEnd() {
        Attendance a = clockedIn();
        clock.advance(Duration.ofHours(3));
        service.breakStart(userId);
        clock.advance(Duration.ofHours(1));

        service.breakEnd(userId);
        BreakRecord b = breakRecordRepository.findByAttendanceIdOrderByBreakStartAtAsc(a.getId()).get(0);
        assertThat(b.getBreakEndAt()).isEqualTo(clock.instant());
    }

    @Test
    @DisplayName("T-14: 休憩中でないのに休憩終了すると E-ATT-004")
    void t14_breakEndWithoutBreak() {
        clockedIn();
        clock.advance(Duration.ofHours(1));
        assertThatThrownBy(() -> service.breakEnd(userId))
                .satisfies(t -> assertCode(t, ErrorCode.ATT_004))
                .hasMessage("休憩中ではありません");
    }

    @Test
    @DisplayName("T-15: 休憩中に退勤すると E-ATT-004（休憩を終了してから退勤）")
    void t15_clockOutDuringBreak() {
        clockedIn();
        clock.advance(Duration.ofHours(3));
        service.breakStart(userId);
        clock.advance(Duration.ofMinutes(5));

        assertThatThrownBy(() -> service.clockOut(userId))
                .satisfies(t -> assertCode(t, ErrorCode.ATT_004))
                .hasMessage("休憩を終了してから退勤してください");
    }

    @Test
    @DisplayName("T-19: 勤務地=自宅（4値以外）は E-VAL-002。値は保存されない")
    void t19_invalidLocation() {
        assertThatThrownBy(() -> service.clockIn(userId, "自宅")).satisfies(t -> assertCode(t, ErrorCode.VAL_002));
        assertThat(attendanceRepository.count()).isZero();

        clockedIn();
        clock.advance(Duration.ofMinutes(1));
        assertThatThrownBy(() -> service.changeLocation(userId, "自宅")).satisfies(t -> assertCode(t, ErrorCode.VAL_002));
        assertThat(attendanceRepository.findAll().get(0).getWorkLocation()).isEqualTo(WorkLocation.HEAD_OFFICE);
    }

    @Test
    @DisplayName("T-20: 前日の勤怠だけがあるときの勤務地変更は E-ATT-007")
    void t20_locationOtherDay() {
        clock.set(LocalDateTime.of(2026, 11, 18, 9, 0));
        service.clockIn(userId, "本社");
        clock.set(LocalDateTime.of(2026, 11, 18, 18, 0));
        service.clockOut(userId);
        clock.set(LocalDateTime.of(2026, 11, 19, 9, 0));

        assertThatThrownBy(() -> service.changeLocation(userId, "本社")).satisfies(t -> assertCode(t, ErrorCode.ATT_007));
    }

    @Test
    @DisplayName("当日の勤務地を変更できる（API-11）")
    void changeLocation() {
        clockedIn();
        clock.advance(Duration.ofHours(1));
        assertThat(service.changeLocation(userId, "出張")).contains("出張");
        assertThat(attendanceRepository.findAll().get(0).getWorkLocation()).isEqualTo(WorkLocation.BUSINESS_TRIP);
    }

    @Test
    @DisplayName("状態の遷移: 未出勤→勤務中→休憩中→勤務中→退勤済")
    void statusTransitions() {
        assertThat(queryService.status(userId).state()).isEqualTo(AttendanceStatus.NOT_STARTED);
        service.clockIn(userId, "支社");
        AttendanceStatus working = queryService.status(userId);
        assertThat(working.state()).isEqualTo(AttendanceStatus.WORKING);
        assertThat(working.workDate()).isEqualTo("2026-11-19");
        assertThat(working.clockInAt()).isEqualTo("2026-11-19T09:00:00+09:00");
        assertThat(working.workLocation()).isEqualTo("支社");
        clock.advance(Duration.ofHours(3));
        service.breakStart(userId);
        assertThat(queryService.status(userId).state()).isEqualTo(AttendanceStatus.BREAKING);
        clock.advance(Duration.ofHours(1));
        service.breakEnd(userId);
        assertThat(queryService.status(userId).state()).isEqualTo(AttendanceStatus.WORKING);
        clock.advance(Duration.ofHours(5));
        service.clockOut(userId);
        AttendanceStatus finished = queryService.status(userId);
        assertThat(finished.state()).isEqualTo(AttendanceStatus.FINISHED);
        assertThat(finished.clockOutAt()).isEqualTo("2026-11-19T18:00:00+09:00");
    }

    @Test
    @DisplayName("夜勤: 出勤日を勤務日とし、翌日に退勤できる")
    void nightShift() {
        clock.set(LocalDateTime.of(2026, 11, 18, 22, 0));
        service.clockIn(userId, "本社");
        clock.set(LocalDateTime.of(2026, 11, 19, 2, 0));
        AttendanceStatus s = queryService.status(userId);
        assertThat(s.state()).isEqualTo(AttendanceStatus.WORKING);
        assertThat(s.workDate()).isEqualTo("2026-11-18");

        service.clockOut(userId);
        Attendance a = attendanceRepository.findByUserIdAndWorkDate(userId, LocalDate.of(2026, 11, 18)).orElseThrow();
        assertThat(a.getClockOutAt()).isEqualTo(clock.instant());
    }

    private Attendance clockedIn() {
        service.clockIn(userId, "本社");
        return attendanceRepository.findAll().get(0);
    }
}
