package com.example.attendance.scheduler;

import com.example.attendance.service.AlertService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 退勤アラートの定期処理（B-01）。5分ごと、起動60秒後に1回目。
 * 失敗しても打刻と一覧の表示には影響しない（B-10）。
 */
@Component
@ConditionalOnProperty(prefix = "attendance.scheduler", name = "enabled", havingValue = "true", matchIfMissing = true)
public class AlertScheduler {

    private static final Logger log = LoggerFactory.getLogger(AlertScheduler.class);

    private final AlertService alertService;

    public AlertScheduler(AlertService alertService) {
        this.alertService = alertService;
    }

    @Scheduled(fixedDelayString = "${attendance.alert-check-interval-ms:300000}",
            initialDelayString = "${attendance.alert-initial-delay-ms:60000}")
    public void run() {
        try {
            alertService.flagPendingAlerts();
        } catch (RuntimeException e) {
            log.error("[B-10] 退勤アラートの定期処理に失敗しました（次回に再試行）", e);
        }
    }
}
