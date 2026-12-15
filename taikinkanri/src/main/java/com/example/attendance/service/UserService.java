package com.example.attendance.service;

import com.example.attendance.config.AppProperties;
import com.example.attendance.dto.PasswordResetForm;
import com.example.attendance.dto.ProfileForm;
import com.example.attendance.dto.UserForm;
import com.example.attendance.entity.Department;
import com.example.attendance.entity.Role;
import com.example.attendance.entity.User;
import com.example.attendance.exception.BusinessException;
import com.example.attendance.exception.ErrorCode;
import com.example.attendance.exception.InputValidationException;
import com.example.attendance.repository.DepartmentRepository;
import com.example.attendance.repository.UserRepository;
import com.example.attendance.security.SessionExpiryService;
import com.example.attendance.util.JstClock;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * ユーザー登録・編集・論理削除、連絡先の変更、利用者のパスワードの設定（F-06〜F-08、C-05）。
 * <ul>
 *   <li>部署の登録人数は50名まで（E-USR-004）</li>
 *   <li>管理者は常に1名以上（最後の管理者の削除・降格は E-USR-003）</li>
 *   <li>権限変更・削除・パスワード設定の確定後に対象ユーザーのセッションを失効（S-14）</li>
 *   <li>パスワードは BCrypt で保存し、ログには出さない（S-01）</li>
 * </ul>
 */
@Service
public class UserService {

    private static final Logger log = LoggerFactory.getLogger(UserService.class);

    private final UserRepository userRepository;
    private final DepartmentRepository departmentRepository;
    private final SessionExpiryService sessionExpiryService;
    private final PasswordEncoder passwordEncoder;
    private final UserInputValidator validator;
    private final AppProperties properties;
    private final JstClock clock;

    public UserService(UserRepository userRepository, DepartmentRepository departmentRepository,
                       SessionExpiryService sessionExpiryService, PasswordEncoder passwordEncoder,
                       UserInputValidator validator, AppProperties properties, JstClock clock) {
        this.userRepository = userRepository;
        this.departmentRepository = departmentRepository;
        this.sessionExpiryService = sessionExpiryService;
        this.passwordEncoder = passwordEncoder;
        this.validator = validator;
        this.properties = properties;
        this.clock = clock;
    }

    /** ユーザー登録（API-21、F-06）。 */
    @Transactional
    public User createUser(UserForm form, long actorId) {
        UserInputValidator.ValidUser in = validator.validateUser(form, true, false);
        Department department = departmentRepository.findByIdForUpdate(in.departmentId())
                .orElseThrow(() -> InputValidationException.of(ErrorCode.VAL_002, "departmentId",
                        UserInputValidator.MSG_DEPARTMENT_REQUIRED));
        if (userRepository.existsByUsernameAndDeletedAtIsNull(in.username())) {
            log.info("ユーザー登録を拒否（ユーザー名の重複） E-USR-001");
            throw InputValidationException.of(ErrorCode.USR_001, "username", ErrorCode.USR_001.defaultMessage());
        }
        if (userRepository.countByDepartment_IdAndDeletedAtIsNull(department.getId()) >= properties.departmentCapacity()) {
            log.info("ユーザー登録を拒否（部署の人数上限） E-USR-004");
            throw InputValidationException.of(ErrorCode.USR_004, "departmentId", capacityMessage());
        }
        Instant now = clock.now();
        User user = new User(in.username(), passwordEncoder.encode(in.password()), department, in.role(),
                in.phoneNumber(), in.email(), now);
        try {
            userRepository.saveAndFlush(user);
        } catch (DataIntegrityViolationException e) {
            throw InputValidationException.of(ErrorCode.USR_001, "username", ErrorCode.USR_001.defaultMessage());
        }
        log.info("[API-21] ユーザーを登録 管理者ID={} 対象ユーザーID={} 権限={}", actorId, user.getId(), user.getRole());
        return user;
    }

    /** ユーザー情報の更新（API-23）。パスワードは含まない。 */
    @Transactional
    public void updateUser(long userId, UserForm form, long actorId) {
        UserInputValidator.ValidUser in = validator.validateUser(form, false, true);
        User user = userRepository.findByIdForUpdate(userId)
                .filter(u -> !u.isDeleted())
                .orElseThrow(() -> new BusinessException(ErrorCode.USR_006));
        if (!Objects.equals(in.version(), user.getVersion())) {
            log.info("ユーザー情報の同時更新を検出 対象ユーザーID={} E-USR-005", userId);
            throw new BusinessException(ErrorCode.USR_005);
        }
        boolean usernameChanged = !user.getUsername().equals(in.username());
        if (usernameChanged && userRepository.existsByUsernameAndDeletedAtIsNullAndIdNot(in.username(), userId)) {
            throw InputValidationException.of(ErrorCode.USR_001, "username", ErrorCode.USR_001.defaultMessage());
        }
        Department department = user.getDepartment();
        if (!department.getId().equals(in.departmentId())) {
            department = departmentRepository.findByIdForUpdate(in.departmentId())
                    .orElseThrow(() -> InputValidationException.of(ErrorCode.VAL_002, "departmentId",
                            UserInputValidator.MSG_DEPARTMENT_REQUIRED));
            if (userRepository.countByDepartment_IdAndDeletedAtIsNull(department.getId()) >= properties.departmentCapacity()) {
                throw InputValidationException.of(ErrorCode.USR_004, "departmentId", capacityMessage());
            }
        }
        boolean roleChanged = user.getRole() != in.role();
        if (user.getRole() == Role.ROLE_ADMIN && in.role() != Role.ROLE_ADMIN) {
            List<User> admins = userRepository.findActiveByRoleForUpdate(Role.ROLE_ADMIN);
            if (admins.size() <= 1) {
                log.info("最後の管理者の降格を拒否 対象ユーザーID={} E-USR-003", userId);
                throw InputValidationException.of(ErrorCode.USR_003, "role", ErrorCode.USR_003.defaultMessage());
            }
        }
        user.updateProfileByAdmin(in.username(), in.phoneNumber(), in.email(), department, in.role(), clock.now());
        try {
            userRepository.flush();
        } catch (ObjectOptimisticLockingFailureException e) {
            throw new BusinessException(ErrorCode.USR_005);
        } catch (DataIntegrityViolationException e) {
            throw InputValidationException.of(ErrorCode.USR_001, "username", ErrorCode.USR_001.defaultMessage());
        }
        if (roleChanged || usernameChanged) {
            // 権限・ログインIDが変わったため、対象ユーザーには再ログインさせる
            sessionExpiryService.expireAfterCommit(userId);
        }
        log.info("[API-23] ユーザー情報を更新 管理者ID={} 対象ユーザーID={} 権限変更={}", actorId, userId, roleChanged);
    }

    /** ユーザーの論理削除（API-24、F-07）。 */
    @Transactional
    public void deleteUser(long userId, Long version, long actorId) {
        if (userId == actorId) {
            log.info("自分自身の削除を拒否 E-USR-002");
            throw new BusinessException(ErrorCode.USR_002);
        }
        User user = userRepository.findByIdForUpdate(userId)
                .filter(u -> !u.isDeleted())
                .orElseThrow(() -> new BusinessException(ErrorCode.USR_006));
        if (version == null || !version.equals(user.getVersion())) {
            log.info("ユーザー削除の同時更新を検出 対象ユーザーID={} E-USR-005", userId);
            throw new BusinessException(ErrorCode.USR_005);
        }
        if (user.isAdmin()) {
            List<User> admins = userRepository.findActiveByRoleForUpdate(Role.ROLE_ADMIN);
            if (admins.size() <= 1) {
                log.info("最後の管理者の削除を拒否 E-USR-003");
                throw new BusinessException(ErrorCode.USR_003);
            }
        }
        user.markDeleted(clock.now());
        try {
            userRepository.flush();
        } catch (ObjectOptimisticLockingFailureException e) {
            throw new BusinessException(ErrorCode.USR_005);
        }
        sessionExpiryService.expireAfterCommit(userId);
        log.info("[API-24] ユーザーを削除 管理者ID={} 対象ユーザーID={}", actorId, userId);
    }

    /** 利用者のパスワードの設定（API-25、F-08）。ロックと失敗回数を解除し、セッションを失効する。 */
    @Transactional
    public void setPassword(long userId, PasswordResetForm form, long actorId) {
        String password = validator.validatePassword(form.getNewPassword(), form.getNewPasswordConfirm(),
                "newPassword", "newPasswordConfirm");
        User user = userRepository.findByIdForUpdate(userId)
                .filter(u -> !u.isDeleted())
                .orElseThrow(() -> new BusinessException(ErrorCode.USR_006));
        user.changePassword(passwordEncoder.encode(password), clock.now());
        userRepository.flush();
        sessionExpiryService.expireAfterCommit(userId);
        log.info("[API-25] パスワードを設定 管理者ID={} 対象ユーザーID={}", actorId, userId);
    }

    /** 本人の連絡先の変更（API-15）。 */
    @Transactional
    public void updateProfile(long userId, ProfileForm form) {
        UserInputValidator.Contact contact = validator.validateContact(form.getPhoneNumber(), form.getEmail());
        User user = userRepository.findById(userId)
                .filter(u -> !u.isDeleted())
                .orElseThrow(() -> new BusinessException(ErrorCode.AUTH_003));
        user.updateContact(contact.phoneNumber(), contact.email(), clock.now());
        userRepository.flush();
        log.info("[API-15] 連絡先を変更");
    }

    private String capacityMessage() {
        return "この部署は登録人数の上限（" + properties.departmentCapacity() + "名）に達しています";
    }
}
