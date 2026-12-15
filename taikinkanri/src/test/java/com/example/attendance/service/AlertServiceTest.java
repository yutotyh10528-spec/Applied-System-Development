package com.example.attendance.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.attendance.entity.Attendance;
import com.example.attendance.entity.Role;
import com.example.attendance.entity.User;
import com.example.attendance.repository.AttendanceRepository;
import com.example.attendance.support.IntegrationTestBase;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** 退勤アラート（T-21〜T-26、B-02・B-03）。 */
class AlertServiceTest extends IntegrationTestBase {

    @Autowired
    AlertService alertService;
    @Autowired
    AttendanceService attendanceService;
    @Autowired
    AttendanceQueryService queryService;
    @Autowired
    AttendanceRepository attendanceRepository;

    long userId;

    @BeforeEach
    void setUp() {
        User user = createUser("taro", "Abcd1234", Role.ROLE_USER, "開発部");
        userId = user.getId();
    }

    private Attendance attendance() {
        return attendanceRepository.findAll().get(0);
    }

    @Test
    @DisplayName("T-21: 今日の勤務で未退勤、21:59 は対象外")
    void t21_beforeAlertTime() {
        attendanceService.clockIn(userId, "本社");
        clock.set(LocalDateTime.of(2026, 11, 19, 21, 59));

        assertThat(alertService.flagPendingAlerts()).isZero();
        assertThat(attendance().isAlertVoicePending()).isFalse();
    }

    @Test
    @DisplayName("T-22: 22:00 になると待ちフラグが立ち、最終発生日時が現在時刻になる")
    void t22_atAlertTime() {
        attendanceService.clockIn(userId, "本社");
        clock.set(LocalDateTime.of(2026, 11, 19, 22, 0));

        assertThat(alertService.flagPendingAlerts()).isEqualTo(1);
        Attendance a = attendance();
        assertThat(a.isAlertVoicePending()).isTrue();
        assertThat(a.getAlertVoiceLastAt()).isEqualTo(clock.instant());
        assertThat(queryService.status(userId).alertVoice()).isTrue();
    }

    @Test
    @DisplayName("T-23: 30分未満の再実行では変わらない（冪等）")
    void t23_idempotent() {
        attendanceService.clockIn(userId, "本社");
        clock.set(LocalDateTime.of(2026, 11, 19, 22, 0));
        alertService.flagPendingAlerts();
        Instant first = attendance().getAlertVoiceLastAt();
        clock.advance(Duration.ofMinutes(5));

        assertThat(alertService.flagPendingAlerts()).isZero();
        assertThat(attendance().getAlertVoiceLastAt()).isEqualTo(first);
    }

    @Test
    @DisplayName("T-24: 前日の未退勤（夜勤の退勤忘れ）は時刻に関係なく対象")
    void t24_previousDay() {
        clock.set(LocalDateTime.of(2026, 11, 18, 9, 0));
        attendanceService.clockIn(userId, "本社");
        clock.set(LocalDateTime.of(2026, 11, 19, 10, 0));

        assertThat(alertService.flagPendingAlerts()).isEqualTo(1);
        assertThat(attendance().isAlertVoicePending()).isTrue();
    }

    @Test
    @DisplayName("T-25: 確認後、30分経つと再び待ちフラグが立つ")
    void t25_renotify() {
        attendanceService.clockIn(userId, "本社");
        clock.set(LocalDateTime.of(2026, 11, 19, 22, 0));
        alertService.flagPendingAlerts();
        alertService.acknowledge(userId);
        assertThat(attendance().isAlertVoicePending()).isFalse();

        clock.advance(Duration.ofMinutes(30));
        assertThat(alertService.flagPendingAlerts()).isEqualTo(1);
        assertThat(attendance().isAlertVoicePending()).isTrue();
        assertThat(attendance().getAlertVoiceLastAt()).isEqualTo(clock.instant());
    }

    @Test
    @DisplayName("T-26: 確認（API-12）で待ちフラグが外れ、警告が消える")
    void t26_acknowledge() {
        attendanceService.clockIn(userId, "本社");
        clock.set(LocalDateTime.of(2026, 11, 19, 22, 30));
        alertService.flagPendingAlerts();

        alertService.acknowledge(userId);
        assertThat(attendance().isAlertVoicePending()).isFalse();
        assertThat(queryService.status(userId).alertVoice()).isFalse();
    }

    @Test
    @DisplayName("退勤打刻で通知は終わる。削除済みの利用者は対象外")
    void finishedAndDeletedAreExcluded() {
        attendanceService.clockIn(userId, "本社");
        clock.set(LocalDateTime.of(2026, 11, 19, 22, 0));
        alertService.flagPendingAlerts();
        attendanceService.clockOut(userId);
        assertThat(queryService.status(userId).alertVoice()).isFalse();

        User other = createUser("hanako", "Abcd1234", Role.ROLE_USER, "開発部");
        clock.set(LocalDateTime.of(2026, 11, 19, 9, 0));
        attendanceService.clockIn(other.getId(), "本社");
        jdbc.update("UPDATE users SET deleted_at = now() WHERE user_id = ?", other.getId());
        clock.set(LocalDateTime.of(2026, 11, 19, 23, 0));
        assertThat(alertService.flagPendingAlerts()).isZero();
    }
}
