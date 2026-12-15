package com.example.attendance.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.attendance.service.WorkingTimeCalculator.Interval;
import com.example.attendance.service.WorkingTimeCalculator.Result;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 実労働時間・総休憩時間の算出（T-16〜T-18）。DB を使わない単体テスト。 */
class WorkingTimeCalculatorTest {

    private static final ZoneId JST = ZoneId.of("Asia/Tokyo");
    private final WorkingTimeCalculator calculator = new WorkingTimeCalculator();

    private static Instant t(String time) {
        return LocalDate.of(2026, 10, 1).atTime(LocalTime.parse(time)).atZone(JST).toInstant();
    }

    @Test
    @DisplayName("T-16: 9:00〜18:00、休憩12:00〜13:00 → 実労働480分、総休憩60分")
    void t16() {
        Result r = calculator.calculate(t("09:00:00"), t("18:00:00"),
                List.of(new Interval(t("12:00:00"), t("13:00:00"))), t("20:00:00"));
        assertThat(r.workMinutes()).isEqualTo(480L);
        assertThat(r.breakMinutes()).isEqualTo(60L);
    }

    @Test
    @DisplayName("T-17: 休憩2回（12:00〜12:30、15:00〜15:20）→ 実労働490分、総休憩50分")
    void t17() {
        Result r = calculator.calculate(t("09:00:00"), t("18:00:00"),
                List.of(new Interval(t("12:00:00"), t("12:30:00")), new Interval(t("15:00:00"), t("15:20:00"))),
                t("20:00:00"));
        assertThat(r.workMinutes()).isEqualTo(490L);
        assertThat(r.breakMinutes()).isEqualTo(50L);
    }

    @Test
    @DisplayName("T-18: 区間の合計秒から分未満を切り捨てる（28,731秒→478分、3,640秒→60分）")
    void t18() {
        Result r = calculator.calculate(t("09:00:59"), t("18:00:30"),
                List.of(new Interval(t("12:00:10"), t("13:00:50"))), t("20:00:00"));
        assertThat(r.workMinutes()).isEqualTo(478L);
        assertThat(r.breakMinutes()).isEqualTo(60L);
    }

    @Test
    @DisplayName("未退勤の実労働時間は null。休憩中の休憩は現在時刻までを数える")
    void openAttendance() {
        Result r = calculator.calculate(t("09:00:00"), null,
                List.of(new Interval(t("12:00:00"), null)), t("12:45:30"));
        assertThat(r.workMinutes()).isNull();
        assertThat(r.breakMinutes()).isEqualTo(45L);
    }

    @Test
    @DisplayName("休憩なし・夜勤（翌日退勤）")
    void nightShift() {
        Instant in = LocalDate.of(2026, 10, 1).atTime(22, 0).atZone(JST).toInstant();
        Instant out = LocalDate.of(2026, 10, 2).atTime(6, 30).atZone(JST).toInstant();
        Result r = calculator.calculate(in, out, List.of(), out);
        assertThat(r.workMinutes()).isEqualTo(510L);
        assertThat(r.breakMinutes()).isZero();
    }
}
