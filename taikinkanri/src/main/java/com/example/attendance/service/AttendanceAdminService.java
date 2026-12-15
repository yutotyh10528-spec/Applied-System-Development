package com.example.attendance.service;

import com.example.attendance.dto.AdminAttendanceUpdateRequest;
import com.example.attendance.dto.AttendanceDetail;
import com.example.attendance.dto.BreakTime;
import com.example.attendance.entity.Attendance;
import com.example.attendance.entity.AttendanceChangeLog;
import com.example.attendance.entity.BreakRecord;
import com.example.attendance.entity.WorkLocation;
import com.example.attendance.exception.BusinessException;
import com.example.attendance.exception.ErrorCode;
import com.example.attendance.repository.AttendanceChangeLogRepository;
import com.example.attendance.repository.AttendanceRepository;
import com.example.attendance.repository.BreakRecordRepository;
import com.example.attendance.util.JstClock;
import com.example.attendance.util.TimeFormats;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/**
 * 管理者による勤怠の編集（API-19、F-05、C-04）。
 * <ol>
 *   <li>入力検証: 日時の形式、出勤は勤務日の日付、退勤は出勤より後かつ勤務日の翌日12:00まで、
 *       休憩は開始&lt;終了・勤務時間内・相互に重複しない</li>
 *   <li>版（version）の一致を確認（不一致は E-ATT-006）</li>
 *   <li>勤怠を更新し、休憩は削除して再挿入（同一トランザクション）</li>
 *   <li>変更ログ（変更前・変更後・変更者・日時）を保存</li>
 * </ol>
 */
@Service
public class AttendanceAdminService {

    private static final Logger log = LoggerFactory.getLogger(AttendanceAdminService.class);

    private final AttendanceRepository attendanceRepository;
    private final BreakRecordRepository breakRecordRepository;
    private final AttendanceChangeLogRepository changeLogRepository;
    private final WorkingTimeCalculator calculator;
    private final JstClock clock;
    private final JsonMapper jsonMapper;

    public AttendanceAdminService(AttendanceRepository attendanceRepository, BreakRecordRepository breakRecordRepository,
                                  AttendanceChangeLogRepository changeLogRepository, WorkingTimeCalculator calculator,
                                  JstClock clock, JsonMapper jsonMapper) {
        this.attendanceRepository = attendanceRepository;
        this.breakRecordRepository = breakRecordRepository;
        this.changeLogRepository = changeLogRepository;
        this.calculator = calculator;
        this.clock = clock;
        this.jsonMapper = jsonMapper;
    }

    /** 検証済みの休憩の区間。 */
    record ValidBreak(Instant start, Instant end) {
    }

    @Transactional
    public AttendanceDetail update(long adminUserId, long attendanceId, AdminAttendanceUpdateRequest request) {
        if (request == null) {
            throw new BusinessException(ErrorCode.VAL_001, "入力内容がありません");
        }
        Attendance attendance = attendanceRepository.findById(attendanceId)
                .orElseThrow(() -> new BusinessException(ErrorCode.ATT_008));
        LocalDate workDate = attendance.getWorkDate();

        // ---- 入力検証（DB は変更しない） ----
        Instant clockIn = requireDateTime(request.clockInAt(), "出勤日時");
        if (!TimeFormats.dateOf(clockIn).equals(workDate)) {
            throw new BusinessException(ErrorCode.VAL_002, "出勤日時は勤務日（" + workDate + "）の日付で入力してください");
        }
        Instant clockOut = optionalDateTime(request.clockOutAt(), "退勤日時");
        if (clockOut != null) {
            if (!clockOut.isAfter(clockIn)) {
                throw new BusinessException(ErrorCode.VAL_004, "退勤は出勤より後の日時で入力してください");
            }
            Instant limit = workDate.plusDays(1).atTime(LocalTime.NOON).atZone(JstClock.ZONE).toInstant();
            if (clockOut.isAfter(limit)) {
                throw new BusinessException(ErrorCode.VAL_004, "退勤は勤務日の翌日12:00までに入力してください");
            }
        }
        WorkLocation location = WorkLocation.fromLabel(request.workLocation())
                .orElseThrow(() -> new BusinessException(ErrorCode.VAL_002, "勤務地を選択してください"));
        List<ValidBreak> breaks = validateBreaks(request.breaks(), clockIn, clockOut);
        if (request.version() == null) {
            throw new BusinessException(ErrorCode.VAL_001, "版（version）がありません。画面を再読込してください");
        }

        // ---- 版の確認（楽観ロック） ----
        if (!request.version().equals(attendance.getVersion())) {
            log.info("勤怠の同時更新を検出 勤怠ID={} E-ATT-006", attendanceId);
            throw new BusinessException(ErrorCode.ATT_006);
        }

        List<BreakRecord> oldBreaks = breakRecordRepository.findByAttendanceIdOrderByBreakStartAtAsc(attendanceId);
        String before = toJson(attendance.getClockInAt(), attendance.getClockOutAt(), attendance.getWorkLocation(),
                oldBreaks.stream().map(b -> new ValidBreak(b.getBreakStartAt(), b.getBreakEndAt())).toList());

        Instant now = clock.now();
        try {
            attendance.updateByAdmin(clockIn, clockOut, location, now);
            attendanceRepository.flush();
            // 休憩は削除してから再挿入する（未終了の休憩の一意制約に掛からないよう、削除を先に確定する）
            breakRecordRepository.deleteAll(oldBreaks);
            breakRecordRepository.flush();
            List<BreakRecord> newBreaks = new ArrayList<>();
            for (ValidBreak b : breaks) {
                newBreaks.add(new BreakRecord(attendanceId, b.start(), b.end(), now));
            }
            breakRecordRepository.saveAllAndFlush(newBreaks);
        } catch (ObjectOptimisticLockingFailureException e) {
            log.info("勤怠の同時更新を検出 勤怠ID={} E-ATT-006", attendanceId);
            throw new BusinessException(ErrorCode.ATT_006);
        } catch (DataIntegrityViolationException e) {
            throw new BusinessException(ErrorCode.ATT_005);
        }

        String after = toJson(clockIn, clockOut, location, breaks);
        changeLogRepository.save(new AttendanceChangeLog(attendanceId, adminUserId, now, before, after));
        log.info("[API-19] 勤怠を編集 勤怠ID={} 対象ユーザーID={}", attendanceId, attendance.getUserId());

        WorkingTimeCalculator.Result r = calculator.calculate(clockIn, clockOut,
                breaks.stream().map(b -> new WorkingTimeCalculator.Interval(b.start(), b.end())).toList(), now);
        List<BreakTime> breakTimes = breaks.stream()
                .map(b -> new BreakTime(TimeFormats.iso(b.start()), TimeFormats.iso(b.end()))).toList();
        return new AttendanceDetail(attendanceId, workDate.toString(), TimeFormats.iso(clockIn), TimeFormats.iso(clockOut),
                location.label(), r.workMinutes(), r.breakMinutes(), attendance.getVersion(), breakTimes);
    }

    /** 休憩の検証（X-03、E-VAL-002／E-VAL-004／E-ATT-005）。開始の早い順に並べて返す。 */
    List<ValidBreak> validateBreaks(List<BreakTime> input, Instant clockIn, Instant clockOut) {
        List<ValidBreak> breaks = new ArrayList<>();
        if (input != null) {
            for (BreakTime b : input) {
                if (b == null) {
                    continue;
                }
                Instant start = requireDateTime(b.breakStartAt(), "休憩開始日時");
                Instant end = optionalDateTime(b.breakEndAt(), "休憩終了日時");
                if (end != null && !end.isAfter(start)) {
                    throw new BusinessException(ErrorCode.VAL_004, "休憩の終了は開始より後の日時で入力してください");
                }
                if (end == null && clockOut != null) {
                    throw new BusinessException(ErrorCode.VAL_004, "退勤済みの勤怠では休憩の終了日時を入力してください");
                }
                breaks.add(new ValidBreak(start, end));
            }
        }
        breaks.sort(Comparator.comparing(ValidBreak::start));
        for (int i = 0; i < breaks.size(); i++) {
            ValidBreak b = breaks.get(i);
            // 勤務時間内（出勤〜退勤）
            if (b.start().isBefore(clockIn)) {
                throw new BusinessException(ErrorCode.ATT_005);
            }
            if (clockOut != null && (!b.start().isBefore(clockOut) || b.end().isAfter(clockOut))) {
                throw new BusinessException(ErrorCode.ATT_005);
            }
            // 相互に重複しない（休憩中の区間は最後の1件だけ）
            if (i + 1 < breaks.size()) {
                ValidBreak next = breaks.get(i + 1);
                if (b.end() == null || next.start().isBefore(b.end())) {
                    throw new BusinessException(ErrorCode.ATT_005);
                }
            }
        }
        return breaks;
    }

    private Instant requireDateTime(String text, String label) {
        if (text == null || text.isBlank()) {
            throw new BusinessException(ErrorCode.VAL_001, label + "を入力してください");
        }
        Instant value = TimeFormats.parseDateTime(text);
        if (value == null) {
            throw new BusinessException(ErrorCode.VAL_002, "日時の形式が正しくありません（" + label + "）");
        }
        return value;
    }

    private Instant optionalDateTime(String text, String label) {
        if (text == null || text.isBlank()) {
            return null;
        }
        Instant value = TimeFormats.parseDateTime(text);
        if (value == null) {
            throw new BusinessException(ErrorCode.VAL_002, "日時の形式が正しくありません（" + label + "）");
        }
        return value;
    }

    private String toJson(Instant clockIn, Instant clockOut, WorkLocation location, List<ValidBreak> breaks) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("clockInAt", TimeFormats.iso(clockIn));
        m.put("clockOutAt", TimeFormats.iso(clockOut));
        m.put("workLocation", location.label());
        List<Map<String, Object>> bs = new ArrayList<>();
        for (ValidBreak b : breaks) {
            Map<String, Object> bm = new LinkedHashMap<>();
            bm.put("breakStartAt", TimeFormats.iso(b.start()));
            bm.put("breakEndAt", TimeFormats.iso(b.end()));
            bs.add(bm);
        }
        m.put("breaks", bs);
        return jsonMapper.writeValueAsString(m);
    }
}
