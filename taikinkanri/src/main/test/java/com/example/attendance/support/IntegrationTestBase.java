package com.example.attendance.support;

import com.example.attendance.entity.Department;
import com.example.attendance.entity.Role;
import com.example.attendance.entity.User;
import com.example.attendance.repository.DepartmentRepository;
import com.example.attendance.repository.UserRepository;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * DB を含むテストの共通部分。
 * <ul>
 *   <li>組み込み PostgreSQL に Flyway でテーブルを作る（本番と同じ DDL）</li>
 *   <li>各テストの前に勤怠・ユーザーを空にする（部署10件は起動時に作成済み）</li>
 *   <li>現在時刻は {@link MutableClock} で固定・移動できる（既定: 2026-11-19 09:00 JST）</li>
 * </ul>
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(IntegrationTestBase.TestClockConfig.class)
public abstract class IntegrationTestBase {

    public static final ZoneId JST = ZoneId.of("Asia/Tokyo");
    public static final LocalDateTime DEFAULT_NOW = LocalDateTime.of(2026, 11, 19, 9, 0);

    @TestConfiguration
    public static class TestClockConfig {
        @Bean
        @Primary
        public MutableClock mutableClock() {
            return new MutableClock(DEFAULT_NOW.atZone(JST).toInstant(), JST);
        }
    }

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", EmbeddedPostgresSupport::jdbcUrl);
        registry.add("spring.datasource.username", () -> "postgres");
        registry.add("spring.datasource.password", () -> "postgres");
    }

    @Autowired
    protected JdbcTemplate jdbc;
    @Autowired
    protected MutableClock clock;
    @Autowired
    protected UserRepository userRepository;
    @Autowired
    protected DepartmentRepository departmentRepository;
    @Autowired
    protected PasswordEncoder passwordEncoder;

    @BeforeEach
    void resetDatabaseAndClock() {
        jdbc.execute("TRUNCATE attendance_change_logs, break_records, attendances, users RESTART IDENTITY CASCADE");
        clock.set(DEFAULT_NOW);
    }

    protected User createUser(String username, String password, Role role, String departmentName) {
        Department department = departmentRepository.findByName(departmentName).orElseThrow();
        return userRepository.saveAndFlush(new User(username, passwordEncoder.encode(password), department, role,
                null, null, clock.instant()));
    }

    /** BCrypt を使わずに速く作る（人数の多いテスト用。ログインはできない）。 */
    protected void insertUsersQuickly(String prefix, int count, String departmentName) {
        Long deptId = departmentRepository.findByName(departmentName).orElseThrow().getId();
        for (int i = 1; i <= count; i++) {
            jdbc.update("INSERT INTO users (username, password_hash, department_id, role) VALUES (?, 'x', ?, 'ROLE_USER')",
                    String.format("%s%03d", prefix, i), deptId);
        }
    }

    protected static Instant jst(int year, int month, int day, int hour, int minute, int second) {
        return LocalDateTime.of(year, month, day, hour, minute, second).atZone(JST).toInstant();
    }

    protected Long departmentId(String name) {
        return departmentRepository.findByName(name).orElseThrow().getId();
    }
}
