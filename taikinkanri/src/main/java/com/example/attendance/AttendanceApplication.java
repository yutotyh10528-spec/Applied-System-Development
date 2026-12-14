package com.example.attendance;

import com.example.attendance.tools.PasswordHashTool;
import com.example.attendance.util.JstClock;
import java.util.TimeZone;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/**
 * WEB勤怠管理システムの起動クラス。
 * <p>サーバーの処理はすべて Asia/Tokyo で行う（詳細設計 2.2 共通ルール「日時」）。</p>
 */
@SpringBootApplication
@ConfigurationPropertiesScan
public class AttendanceApplication {

    public static void main(String[] args) {
        if (args.length > 0 && "hash-password".equals(args[0])) {
            // 管理者のパスワードの緊急復旧用（基本設計 10.7）。アプリは起動しない
            System.exit(PasswordHashTool.run());
            return;
        }
        TimeZone.setDefault(TimeZone.getTimeZone(JstClock.ZONE));
        SpringApplication.run(AttendanceApplication.class, args);
    }
}
