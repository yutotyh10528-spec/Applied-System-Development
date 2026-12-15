package com.example.attendance.service;

import com.example.attendance.entity.Attendance;
import com.example.attendance.entity.BreakRecord;
import com.example.attendance.entity.User;
import com.example.attendance.entity.WorkLocation;
import com.example.attendance.exception.BusinessException;
import com.example.attendance.exception.ErrorCode;
import com.example.attendance.repository.AttendanceRepository;
import com.example.attendance.repository.BreakRecordRepository;
import com.example.attendance.repository.UserRepository;
import com.example.attendance.util.JstClock;
import com.example.attendance.util.TimeFormats;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 出勤・退勤・休憩開始・休憩終了・勤務地変更（F-02〜F-04、C-01〜C-03）。
 * <p>どの操作もセッションのユーザー行を FOR UPDATE で取得し、同一ユーザーの操作を直列化する。
 * DB の一意制約（1勤務日1件・未終了の休憩1件）を最終的な防御とする。</p>
 * <p>戻り値は画面に表示する完了メッセージ。</p>
 */
@Service
public class AttendanceService {

    private static final Logger log = LoggerFactory.getLogger(AttendanceService.class);

    private final AttendanceRepository attendanceRepository;
    private final BreakRecordRepository breakRecordRepository;
    private final UserRepository userRepository;
    private final JstClock clock;

    public AttendanceService(AttendanceRepository attendanceRepository, BreakRecordRepository breakRecordRepository,
                             UserRepository userRepository, JstClock clock) {
        this.attendanceRepository = attendanceRepository;
        this.breakRecordRepository = breakRecordRepository;
        this.userRepository = userRepository;
        this.clock = clock;
    }

    /** 出勤（API-07、F-02）。 */
    @Transactional
    public String clockIn(long userId, String workLocation) {
        WorkLocation location = parseLocation(workLocation);
        lockUser(userId);
        Instant now = clock.now();
        LocalDate today = TimeFormats.dateOf(now);
        if (attendanceRepository.findByUserIdAndWorkDate(userId, today).isPresent()) {
            log.info("出勤を拒否（本日の勤怠あり） E-ATT-001");
            throw new BusinessException(ErrorCode.ATT_001);
        }
        if (attendanceRepository.existsByUserIdAndClockOutAtIsNullAndWorkDateBefore(userId, today)) {
            log.info("出勤を拒否（退勤のない勤務あり） E-ATT-002");
            throw new BusinessException(ErrorCode.ATT_002);
        }
        try {
            attendanceRepository.saveAndFlush(new Attendance(userId, today, now, location));
        } catch (DataIntegrityViolationException e) {
            log.info("出勤を拒否（一意制約） E-ATT-001");
            throw new BusinessException(ErrorCode.ATT_001);
        }
        log.info("出勤を記録 勤務地={}", location.label());
        return "出勤を記録しました（" + TimeFormats.shortTime(now) + "）";
    }

    /** 退勤（API-08、F-04）。前日以前の未退勤の勤務も対象。 */
    @Transactional
    public String clockOut(long userId) {
        lockUser(userId);
        Attendance open = findOpenForUpdate(userId)
                .orElseThrow(() -> new BusinessException(ErrorCode.ATT_003));
        if (breakRecordRepository.findByAttendanceIdAndBreakEndAtIsNull(open.getId()).isPresent()) {
            log.info("退勤を拒否（休憩中） E-ATT-004");
            throw new BusinessException(ErrorCode.ATT_004, "休憩を終了してから退勤してください");
        }
        Instant now = clock.now();
        if (!now.isAfter(open.getClockInAt())) {
            throw new BusinessException(ErrorCode.ATT_003);
        }
        open.clockOut(now);
        attendanceRepository.flush();
        log.info("退勤を記録 勤怠ID={}", open.getId());
        return "退勤を記録しました";
    }

    /** 休憩開始（API-09、F-03）。 */
    @Transactional
    public String breakStart(long userId) {
        lockUser(userId);
        Attendance open = findOpenForUpdate(userId)
                .orElseThrow(() -> new BusinessException(ErrorCode.ATT_003));
        if (breakRecordRepository.findByAttendanceIdAndBreakEndAtIsNull(open.getId()).isPresent()) {
            log.info("休憩開始を拒否（休憩中） E-ATT-004");
            throw new BusinessException(ErrorCode.ATT_004, "休憩中です");
        }
        Instant now = clock.now();
        try {
            breakRecordRepository.saveAndFlush(new BreakRecord(open.getId(), now, null, now));
        } catch (DataIntegrityViolationException e) {
            throw new BusinessException(ErrorCode.ATT_004, "休憩中です");
        }
        open.touch(now);
        attendanceRepository.flush();
        log.info("休憩開始を記録 勤怠ID={}", open.getId());
        return "休憩を開始しました";
    }

    /** 休憩終了（API-10、F-03）。 */
    @Transactional
    public String breakEnd(long userId) {
        lockUser(userId);
        Attendance open = findOpenForUpdate(userId)
                .orElseThrow(() -> new BusinessException(ErrorCode.ATT_004, "休憩中ではありません"));
        BreakRecord current = breakRecordRepository.findByAttendanceIdAndBreakEndAtIsNull(open.getId())
                .orElseThrow(() -> new BusinessException(ErrorCode.ATT_004, "休憩中ではありません"));
        Instant now = clock.now();
        if (!now.isAfter(current.getBreakStartAt())) {
            throw new BusinessException(ErrorCode.ATT_003);
        }
        current.end(now);
        open.touch(now);
        attendanceRepository.flush();
        log.info("休憩終了を記録 勤怠ID={}", open.getId());
        return "休憩を終了しました";
    }

    /** 当日の勤務地の変更（API-11、OP-05）。当日以外の勤怠は E-ATT-007。 */
    @Transactional
    public String changeLocation(long userId, String workLocation) {
        WorkLocation location = parseLocation(workLocation);
        lockUser(userId);
        Instant now = clock.now();
        LocalDate today = TimeFormats.dateOf(now);
        Attendance attendance = attendanceRepository.findByUserIdAndWorkDateForUpdate(userId, today)
                .orElseThrow(() -> {
                    log.warn("当日以外の勤怠の勤務地の変更を拒否 E-ATT-007");
                    return new BusinessException(ErrorCode.ATT_007);
                });
        attendance.changeLocation(location, now);
        attendanceRepository.flush();
        log.info("勤務地を変更 勤怠ID={} 勤務地={}", attendance.getId(), location.label());
        return "勤務地を「" + location.label() + "」に変更しました";
    }

    static WorkLocation parseLocation(String workLocation) {
        return WorkLocation.fromLabel(workLocation)
                .orElseThrow(() -> new BusinessException(ErrorCode.VAL_002, "勤務地を選択してください"));
    }

    private void lockUser(long userId) {
        User user = userRepository.findByIdForUpdate(userId)
                .orElseThrow(() -> new BusinessException(ErrorCode.AUTH_003));
        if (user.isDeleted()) {
            throw new BusinessException(ErrorCode.AUTH_003);
        }
    }

    private java.util.Optional<Attendance> findOpenForUpdate(long userId) {
        List<Attendance> open = attendanceRepository.findOpenForUpdate(userId);
        return open.isEmpty() ? java.util.Optional.empty() : java.util.Optional.of(open.get(0));
    }
}
