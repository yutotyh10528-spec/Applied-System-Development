package com.example.attendance.security;

import com.example.attendance.entity.User;
import com.example.attendance.repository.UserRepository;
import com.example.attendance.util.JstClock;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * ユーザー名から利用者を読み込む（F-01 手順2・3）。削除済みは対象外。
 * ロック中（locked_until &gt; 現在時刻）はパスワードの照合前に拒否される（E-AUTH-002）。
 */
@Service
public class CustomUserDetailsService implements UserDetailsService {

    private final UserRepository userRepository;
    private final JstClock clock;

    public CustomUserDetailsService(UserRepository userRepository, JstClock clock) {
        this.userRepository = userRepository;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public UserDetails loadUserByUsername(String username) {
        User user = userRepository.findByUsernameAndDeletedAtIsNull(username)
                .orElseThrow(() -> new UsernameNotFoundException("user not found"));
        boolean nonLocked = user.getLockedUntil() == null || !user.getLockedUntil().isAfter(clock.now());
        return new LoginUser(user.getId(), user.getUsername(), user.getPasswordHash(), user.getRole(), nonLocked);
    }
}
