package com.example.attendance.service;

import com.example.attendance.config.AppProperties;
import com.example.attendance.repository.UserRepository;
import com.example.attendance.util.JstClock;
import java.time.Duration;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 認証失敗回数の加算・リセットとロック（S-03、C-06）。
 * 連続5回の失敗で15分ロックし、ロックした時点で失敗回数を0に戻す（解除後は5回まで再試行できる）。
 */
@Service
public class LoginAttemptService {

    private final UserRepository userRepository;
    private final JstClock clock;
    private final AppProperties properties;

    public LoginAttemptService(UserRepository userRepository, JstClock clock, AppProperties properties) {
        this.userRepository = userRepository;
        this.clock = clock;
        this.properties = properties;
    }

    /**
     * 認証失敗を記録する。
     *
     * @return この失敗でロックした場合 true
     */
    @Transactional
    public boolean recordFailure(String username) {
        if (username == null || username.isBlank()) {
            return false;
        }
        int updated = userRepository.incrementFailedLoginCount(username);
        if (updated == 0) {
            return false; // 存在しないユーザー名（区別せずに汎用メッセージを返す）
        }
        int locked = userRepository.lockIfExceeded(username, properties.maxFailedLogins(),
                clock.now().plus(Duration.ofMinutes(properties.lockMinutes())));
        return locked > 0;
    }

    /** 認証成功時に失敗回数とロックを戻す。 */
    @Transactional
    public void recordSuccess(long userId) {
        userRepository.resetLoginFailures(userId);
    }
}
