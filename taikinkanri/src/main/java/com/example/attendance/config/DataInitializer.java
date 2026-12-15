package com.example.attendance.config;

import com.example.attendance.entity.Department;
import com.example.attendance.entity.Role;
import com.example.attendance.entity.User;
import com.example.attendance.repository.DepartmentRepository;
import com.example.attendance.repository.UserRepository;
import com.example.attendance.service.UserInputValidator;
import com.example.attendance.util.JstClock;
import com.example.attendance.util.PhoneNumbers;
import java.time.Instant;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.core.env.Environment;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 起動時の初期化（B-09、基本設計 10.4・10.6）。
 * <ol>
 *   <li>部署10件を作成する（未作成のものだけ。2回目の起動で重複しない）</li>
 *   <li>有効な管理者が0名のときだけ、環境変数から初期管理者を1名作成する（S-17）
 *     <ul>
 *       <li>ADMIN_USERNAME（必須）・ADMIN_PASSWORD（必須。8〜72文字・英字と数字）</li>
 *       <li>ADMIN_CONTACT_EMAIL・ADMIN_CONTACT_PHONE（任意）、ADMIN_DEPARTMENT（任意。既定は情報システム部）</li>
 *     </ul>
 *   </li>
 * </ol>
 * パスワードはログに出さない。作成後は環境ファイルから ADMIN_PASSWORD の行を削除する。
 */
@Component
@Order(1)
public class DataInitializer implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DataInitializer.class);

    /** 決定 #4: 10部署（基本設計 10.6）。 */
    public static final List<String> DEPARTMENTS = List.of(
            "開発部", "営業部", "総務部", "人事部", "経理部",
            "企画部", "品質管理部", "情報システム部", "製造部", "物流部");

    static final String DEFAULT_ADMIN_DEPARTMENT = "情報システム部";

    private final DepartmentRepository departmentRepository;
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final UserInputValidator validator;
    private final Environment environment;
    private final JstClock clock;
    private final TransactionTemplate tx;

    public DataInitializer(DepartmentRepository departmentRepository, UserRepository userRepository,
                           PasswordEncoder passwordEncoder, UserInputValidator validator, Environment environment,
                           JstClock clock, PlatformTransactionManager transactionManager) {
        this.departmentRepository = departmentRepository;
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.validator = validator;
        this.environment = environment;
        this.clock = clock;
        this.tx = new TransactionTemplate(transactionManager);
    }

    @Override
    public void run(ApplicationArguments args) {
        initDepartments();
        initAdmin();
    }

    /** 部署10件を作成する（未作成の部署だけ）。 */
    public int initDepartments() {
        Integer created = tx.execute(status -> {
            int n = 0;
            Instant now = clock.now();
            for (String name : DEPARTMENTS) {
                if (!departmentRepository.existsByName(name)) {
                    departmentRepository.save(new Department(name, now));
                    n++;
                }
            }
            return n;
        });
        if (created != null && created > 0) {
            log.info("部署を作成しました（{}件）", created);
        }
        return created == null ? 0 : created;
    }

    /**
     * 管理者が0名のときだけ初期管理者を作成する。
     *
     * @return 作成した場合 true
     */
    public boolean initAdmin() {
        Boolean created = tx.execute(status -> {
            if (userRepository.countByRoleAndDeletedAtIsNull(Role.ROLE_ADMIN) > 0) {
                return false;
            }
            String username = trim(environment.getProperty("ADMIN_USERNAME"));
            String password = environment.getProperty("ADMIN_PASSWORD");
            if (username == null || password == null || password.isEmpty()) {
                log.warn("管理者が0名です。環境変数 ADMIN_USERNAME と ADMIN_PASSWORD を設定して再起動してください");
                return false;
            }
            if (!validator.isAcceptableUsername(username)) {
                log.error("ADMIN_USERNAME が条件（3〜50文字の英数字と._-）を満たしません。初期管理者を作成しませんでした");
                return false;
            }
            if (!validator.isAcceptablePassword(password)) {
                log.error("ADMIN_PASSWORD が条件（8〜72文字、英字と数字を含む）を満たしません。初期管理者を作成しませんでした");
                return false;
            }
            if (userRepository.existsByUsernameAndDeletedAtIsNull(username)) {
                log.error("ADMIN_USERNAME と同じユーザー名の利用者が既にいます。初期管理者を作成しませんでした");
                return false;
            }
            String departmentName = trim(environment.getProperty("ADMIN_DEPARTMENT"));
            Department department = departmentRepository.findByName(departmentName == null ? DEFAULT_ADMIN_DEPARTMENT : departmentName)
                    .or(() -> departmentRepository.findByName(DEFAULT_ADMIN_DEPARTMENT))
                    .orElseThrow(() -> new IllegalStateException("部署がありません"));
            String phone = PhoneNumbers.normalize(environment.getProperty("ADMIN_CONTACT_PHONE"));
            if (phone != null && !PhoneNumbers.isValid(phone)) {
                log.warn("ADMIN_CONTACT_PHONE の形式が正しくないため、電話番号は登録しません");
                phone = null;
            }
            String email = trim(environment.getProperty("ADMIN_CONTACT_EMAIL"));
            User admin = new User(username, passwordEncoder.encode(password), department, Role.ROLE_ADMIN,
                    phone, email, clock.now());
            userRepository.save(admin);
            log.info("初期管理者を作成しました（ユーザーID={}）。環境ファイルから ADMIN_PASSWORD を削除してください", admin.getId());
            return true;
        });
        return Boolean.TRUE.equals(created);
    }

    private static String trim(String s) {
        if (s == null) {
            return null;
        }
        String t = s.trim();
        return t.isEmpty() ? null : t;
    }
}
