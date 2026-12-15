package com.example.attendance.service;

import com.example.attendance.config.AppProperties;
import com.example.attendance.repository.AttendanceRepository;
import com.example.attendance.util.JstClock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 退勤アラート（FR-G-07、F-09・F-10、B-02〜B-07）。
 * <ul>
 *   <li>対象: 未退勤で、勤務日が今日より前、または今日で基準時刻（既定 22:00）を過ぎている勤務</li>
 *   <li>前回のフラグ設定から30分以上経った勤務に音声通知の待ちフラグを立てる（未退勤の間は30分ごと）</li>
 *   <li>1件ごとにコミットし、1件の失敗で他を止めない</li>
 *   <li>メールは送信しない（決定 #16）</li>
 * </ul>
 */
@Service
public class AlertService {

    private static final Logger log = LoggerFactory.getLogger(AlertService.class);

    private final AttendanceRepository attendanceRepository;
    private final JstClock clock;
    private final AppProperties properties;
    private final TransactionTemplate transactionTemplate;

    public AlertService(AttendanceRepository attendanceRepository, JstClock clock, AppProperties properties,
                        PlatformTransactionManager transactionManager) {
        this.attendanceRepository = attendanceRepository;
        this.clock = clock;
        this.properties = properties;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    /**
     * 対象を抽出して音声通知の待ちフラグを立てる（定期処理から呼ぶ）。
     *
     * @return フラグを立てた件数
     */
    public int flagPendingAlerts() {
        ZonedDateTime now = clock.nowZoned();
        LocalDate today = now.toLocalDate();
        boolean pastAlertTime = !now.toLocalTime().isBefore(properties.alertLocalTime());
        LocalDate limit = pastAlertTime ? today.plusDays(1) : today;
        List<Long> targets = attendanceRepository.findAlertTargetIds(limit);
        if (targets.isEmpty()) {
            log.debug("[B-07] 退勤アラート: 対象なし");
            return 0;
        }
        Instant nowInstant = now.toInstant();
        Instant threshold = nowInstant.minus(Duration.ofMinutes(properties.alertIntervalMinutes()));
        int flagged = 0;
        int failed = 0;
        for (Long id : targets) {
            try {
                Integer n = transactionTemplate.execute(status -> attendanceRepository.flagAlert(id, nowInstant, threshold));
                flagged += n == null ? 0 : n;
            } catch (DataAccessException e) {
                failed++;
                log.error("[B-10] 退勤アラートのフラグ設定に失敗 勤怠ID={} 例外={}", id, e.getClass().getSimpleName());
            }
        }
        log.info("[B-07] 退勤アラート: 対象={}件 フラグ設定={}件 失敗={}件", targets.size(), flagged, failed);
        return flagged;
    }

    /** 音声通知の確認（API-12、F-10 手順3）。 */
    @Transactional
    public void acknowledge(long userId) {
        int n = attendanceRepository.acknowledgeAlerts(userId);
        if (n > 0) {
            log.info("[API-12] 音声通知を確認");
        }
    }

    /** 警告の文言（B-05）。 */
    public String alertMessage() {
        return "退勤の打刻がありません（" + properties.alertTime() + "を過ぎています）";
    }
}
