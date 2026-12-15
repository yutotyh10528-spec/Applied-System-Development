package com.example.attendance.config;

import com.example.attendance.entity.Department;
import com.example.attendance.entity.Role;
import com.example.attendance.repository.DepartmentRepository;
import com.example.attendance.repository.UserRepository;
import com.example.attendance.util.JstClock;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.SecureRandom;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * デモ・負荷試験用の仮データ（基本設計 10.6）。profile=demo で起動したときだけ投入する。
 * <ul>
 *   <li>各部署を上限（50名）まで埋める。ユーザー名は部署コードと連番（例: DEV-001）</li>
 *   <li>メールアドレスは仮のアドレス（example.com）、電話番号は空</li>
 *   <li>パスワードは投入ごとにランダムに生成し、一覧を CSV に出力する（管理者だけが保管し、デモ後に削除）</li>
 *   <li>一般ユーザーが既にいる場合は投入しない</li>
 *   <li>attendance.demo.generate-attendance=true なら、過去の平日の勤怠と今日の出勤も作る</li>
 * </ul>
 */
@Component
@Profile("demo")
@Order(2)
public class DemoDataLoader implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DemoDataLoader.class);

    static final Map<String, String> CODES = Map.of(
            "開発部", "DEV", "営業部", "SAL", "総務部", "GEN", "人事部", "HRM", "経理部", "ACC",
            "企画部", "PLN", "品質管理部", "QAM", "情報システム部", "ITS", "製造部", "MFG", "物流部", "LOG");

    private static final String PASSWORD_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789";

    private final UserRepository userRepository;
    private final DepartmentRepository departmentRepository;
    private final PasswordEncoder passwordEncoder;
    private final JdbcTemplate jdbc;
    private final AppProperties properties;
    private final JstClock clock;
    private final TransactionTemplate tx;
    private final SecureRandom random = new SecureRandom();

    public DemoDataLoader(UserRepository userRepository, DepartmentRepository departmentRepository,
                          PasswordEncoder passwordEncoder, JdbcTemplate jdbc, AppProperties properties,
                          JstClock clock, PlatformTransactionManager transactionManager) {
        this.userRepository = userRepository;
        this.departmentRepository = departmentRepository;
        this.passwordEncoder = passwordEncoder;
        this.jdbc = jdbc;
        this.properties = properties;
        this.clock = clock;
        this.tx = new TransactionTemplate(transactionManager);
    }

    private record DemoUser(String username, long departmentId, String password) {
    }

    @Override
    public void run(ApplicationArguments args) throws IOException {
        if (userRepository.countByRoleAndDeletedAtIsNull(Role.ROLE_USER) > 0) {
            log.info("[demo] 一般ユーザーが既にいるため、デモデータは投入しません");
            return;
        }
        Map<Long, Long> counts = new HashMap<>();
        for (Object[] row : userRepository.countActiveGroupByDepartment()) {
            counts.put((Long) row[0], (Long) row[1]);
        }
        List<DemoUser> users = new ArrayList<>();
        for (Department d : departmentRepository.findAllByOrderByIdAsc()) {
            String code = CODES.getOrDefault(d.getName(), "D" + d.getId());
            long room = properties.departmentCapacity() - counts.getOrDefault(d.getId(), 0L);
            int seq = 1;
            for (int i = 0; i < room; i++) {
                String username;
                do {
                    username = String.format("%s-%03d", code, seq++);
                } while (userRepository.existsByUsernameAndDeletedAtIsNull(username));
                users.add(new DemoUser(username, d.getId(), randomPassword()));
            }
        }
        if (users.isEmpty()) {
            return;
        }
        log.info("[demo] デモ利用者を作成します（{}名）。パスワードのハッシュ化に少し時間がかかります", users.size());
        List<String> hashes = users.parallelStream().map(u -> passwordEncoder.encode(u.password())).toList();

        tx.executeWithoutResult(status -> {
            List<Object[]> params = new ArrayList<>();
            for (int i = 0; i < users.size(); i++) {
                DemoUser u = users.get(i);
                params.add(new Object[] {u.username(), hashes.get(i), u.departmentId(),
                        u.username().toLowerCase() + "@example.com"});
            }
            jdbc.batchUpdate("INSERT INTO users (username, password_hash, department_id, role, email, "
                    + "failed_login_count, version, created_at, updated_at) "
                    + "VALUES (?, ?, ?, 'ROLE_USER', ?, 0, 0, now(), now())", params);
            if (properties.demo().generateAttendance()) {
                generateAttendance();
            }
        });
        writePasswordFile(users);
    }

    /** 過去の平日の勤怠（9時前後〜18時前後、12:00〜13:00 休憩）と、今日の出勤の一部を作る。 */
    private void generateAttendance() {
        ZonedDateTime now = clock.nowZoned();
        LocalDate today = now.toLocalDate();
        LocalDate from = today.minusDays(properties.demo().historyDays());
        LocalDate to = today.minusDays(1);
        int history = jdbc.update("""
                INSERT INTO attendances (user_id, work_date, clock_in_at, clock_out_at, work_location,
                                         alert_voice_pending, version, created_at, updated_at)
                SELECT u.user_id, d::date,
                       (d::date + time '08:30' + random() * interval '60 minutes') AT TIME ZONE 'Asia/Tokyo',
                       (d::date + time '17:30' + random() * interval '120 minutes') AT TIME ZONE 'Asia/Tokyo',
                       (ARRAY['本社','本社','支社','在宅','在宅','出張'])[1 + floor(random() * 6)::int],
                       false, 0, now(), now()
                FROM users u
                CROSS JOIN generate_series(?::date, ?::date, interval '1 day') AS d
                WHERE u.role = 'ROLE_USER' AND u.deleted_at IS NULL AND extract(isodow FROM d) < 6
                """, Date.valueOf(from), Date.valueOf(to));
        jdbc.update("""
                INSERT INTO break_records (attendance_id, break_start_at, break_end_at, version, created_at, updated_at)
                SELECT a.attendance_id,
                       (a.work_date + time '12:00') AT TIME ZONE 'Asia/Tokyo',
                       (a.work_date + time '13:00') AT TIME ZONE 'Asia/Tokyo',
                       0, now(), now()
                FROM attendances a JOIN users u ON u.user_id = a.user_id
                WHERE u.role = 'ROLE_USER' AND a.clock_out_at IS NOT NULL
                """);
        int todays = 0;
        if (!now.toLocalTime().isBefore(LocalTime.of(9, 30))) {
            todays = jdbc.update("""
                    INSERT INTO attendances (user_id, work_date, clock_in_at, clock_out_at, work_location,
                                             alert_voice_pending, version, created_at, updated_at)
                    SELECT u.user_id, ?::date,
                           (?::date + time '08:30' + random() * interval '60 minutes') AT TIME ZONE 'Asia/Tokyo',
                           NULL,
                           (ARRAY['本社','本社','支社','在宅','在宅','出張'])[1 + floor(random() * 6)::int],
                           false, 0, now(), now()
                    FROM users u
                    WHERE u.role = 'ROLE_USER' AND u.deleted_at IS NULL AND random() < 0.6
                    """, Date.valueOf(today), Date.valueOf(today));
            if (!now.toLocalTime().isBefore(LocalTime.of(13, 0))) {
                jdbc.update("""
                        INSERT INTO break_records (attendance_id, break_start_at, break_end_at, version, created_at, updated_at)
                        SELECT a.attendance_id,
                               (a.work_date + time '12:00') AT TIME ZONE 'Asia/Tokyo',
                               (a.work_date + time '13:00') AT TIME ZONE 'Asia/Tokyo',
                               0, now(), now()
                        FROM attendances a
                        WHERE a.work_date = ?::date AND a.clock_out_at IS NULL
                        """, Date.valueOf(today));
            }
        }
        log.info("[demo] 勤怠の仮データを作成しました（過去 {}件、今日 {}件、作成時刻 {}）", history, todays,
                Timestamp.from(now.toInstant()));
    }

    private void writePasswordFile(List<DemoUser> users) throws IOException {
        Path file = Path.of(properties.demo().passwordFile()).toAbsolutePath();
        StringBuilder sb = new StringBuilder("username,password\n");
        for (DemoUser u : users) {
            sb.append(u.username()).append(',').append(u.password()).append('\n');
        }
        Files.writeString(file, sb.toString(), StandardCharsets.UTF_8);
        try {
            Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("rw-------"));
        } catch (UnsupportedOperationException | IOException e) {
            // Windows など POSIX 権限がない環境では設定しない
        }
        log.info("[demo] デモ利用者 {}名を作成しました。パスワードの一覧: {}（管理者だけが保管し、デモ後に削除してください）",
                users.size(), file);
    }

    private String randomPassword() {
        StringBuilder sb = new StringBuilder();
        while (true) {
            sb.setLength(0);
            for (int i = 0; i < 12; i++) {
                sb.append(PASSWORD_CHARS.charAt(random.nextInt(PASSWORD_CHARS.length())));
            }
            String s = sb.toString();
            if (s.matches(".*[A-Za-z].*") && s.matches(".*[0-9].*")) {
                return s;
            }
        }
    }
}
