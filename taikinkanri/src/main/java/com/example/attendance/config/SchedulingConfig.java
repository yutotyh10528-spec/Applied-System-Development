package com.example.attendance.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 定期処理（@Scheduled）の有効化。単一のアプリケーションプロセスで実行する（C-07）。
 * テストでは attendance.scheduler.enabled=false で止める。
 */
@Configuration
@EnableScheduling
@ConditionalOnProperty(prefix = "attendance.scheduler", name = "enabled", havingValue = "true", matchIfMissing = true)
public class SchedulingConfig {
}
