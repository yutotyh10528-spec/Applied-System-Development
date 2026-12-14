package com.example.attendance.config;

import java.time.LocalTime;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * application.yml の業務設定（詳細設計 10. B-08）。
 *
 * @param alertTime            退勤アラートの基準時刻（HH:mm、JST）
 * @param alertIntervalMinutes 音声通知の再通知間隔（分）
 * @param alertCheckIntervalMs 定期処理の間隔（ミリ秒）
 * @param departmentCapacity   1部署の登録人数の上限
 * @param pageSize             社員全員の一覧（SCR-009）の1ページの人数
 * @param maxFailedLogins      アカウントをロックする連続失敗回数
 * @param lockMinutes          ロックの時間（分）
 * @param demo                 デモ用データ（profile=demo）の設定
 */
@ConfigurationProperties(prefix = "attendance")
public record AppProperties(
        @DefaultValue("22:00") String alertTime,
        @DefaultValue("30") int alertIntervalMinutes,
        @DefaultValue("300000") long alertCheckIntervalMs,
        @DefaultValue("50") int departmentCapacity,
        @DefaultValue("50") int pageSize,
        @DefaultValue("5") int maxFailedLogins,
        @DefaultValue("15") int lockMinutes,
        @DefaultValue Demo demo) {

    /** 退勤アラートの基準時刻。 */
    public LocalTime alertLocalTime() {
        return LocalTime.parse(alertTime);
    }

    /**
     * @param passwordFile       投入したデモ利用者のパスワード一覧（管理者だけが保管する）
     * @param generateAttendance 過去の勤怠の仮データも作るか
     * @param historyDays        何日前までの勤怠を作るか
     */
    public record Demo(
            @DefaultValue("demo-users.csv") String passwordFile,
            @DefaultValue("true") boolean generateAttendance,
            @DefaultValue("30") int historyDays) {
    }
}
