package com.example.attendance.service;

import com.example.attendance.entity.BreakRecord;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Service;

/**
 * 実労働時間・総休憩時間の算出（FN-19、決定 #17）。DB に依存しない純粋な計算。
 * <ul>
 *   <li>総休憩時間 = Σ(休憩終了 − 休憩開始)</li>
 *   <li>実労働時間 = 退勤 − 出勤 − 総休憩時間</li>
 *   <li>区間の合計秒から分未満を切り捨てる（打刻ごとには切り捨てない）</li>
 *   <li>未退勤の実労働時間は null（画面では「勤務中」）。休憩中の休憩は現在時刻までを数える</li>
 * </ul>
 */
@Service
public class WorkingTimeCalculator {

    /** 休憩の区間。end が null は休憩中。 */
    public record Interval(Instant start, Instant end) {
    }

    /**
     * @param workMinutes  実労働時間（分）。未退勤は null
     * @param breakMinutes 総休憩時間（分）
     */
    public record Result(Long workMinutes, long breakMinutes) {
    }

    public Result calculate(Instant clockIn, Instant clockOut, List<Interval> breaks, Instant now) {
        Instant effectiveEnd = clockOut != null ? clockOut : now;
        long breakSeconds = 0;
        for (Interval b : breaks) {
            Instant end = b.end() != null ? b.end() : effectiveEnd;
            if (end == null || b.start() == null) {
                continue;
            }
            long seconds = Duration.between(b.start(), end).getSeconds();
            if (seconds > 0) {
                breakSeconds += seconds;
            }
        }
        long breakMinutes = breakSeconds / 60;
        if (clockOut == null) {
            return new Result(null, breakMinutes);
        }
        long workSeconds = Duration.between(clockIn, clockOut).getSeconds() - breakSeconds;
        return new Result(Math.max(0, workSeconds) / 60, breakMinutes);
    }

    public Result calculateRecords(Instant clockIn, Instant clockOut, List<BreakRecord> breaks, Instant now) {
        return calculate(clockIn, clockOut,
                breaks.stream().map(b -> new Interval(b.getBreakStartAt(), b.getBreakEndAt())).toList(), now);
    }
}
