package com.example.attendance.config;

import com.example.attendance.util.JstClock;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** サーバー時刻（Asia/Tokyo）の提供元。テストでは別の Clock に差し替える。 */
@Configuration
public class ClockConfig {

    @Bean
    public Clock clock() {
        return Clock.system(JstClock.ZONE);
    }
}
