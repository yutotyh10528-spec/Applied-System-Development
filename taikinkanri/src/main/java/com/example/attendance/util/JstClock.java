package com.example.attendance.util;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import org.springframework.stereotype.Component;

/**
 * Asia/Tokyo の現在時刻を返す（打刻はすべてサーバー時刻）。
 * <p>{@link Clock} を差し替えるとテストで任意の時刻にできる。</p>
 */
@Component
public class JstClock {

    public static final ZoneId ZONE = ZoneId.of("Asia/Tokyo");

    private final Clock clock;

    public JstClock(Clock clock) {
        this.clock = clock;
    }

    public Instant now() {
        return clock.instant();
    }

    public ZonedDateTime nowZoned() {
        return ZonedDateTime.ofInstant(now(), ZONE);
    }

    public LocalDate today() {
        return nowZoned().toLocalDate();
    }
}
