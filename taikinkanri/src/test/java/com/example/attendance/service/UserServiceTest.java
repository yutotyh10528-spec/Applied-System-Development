package com.example.attendance.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.attendance.dto.PasswordResetForm;
import com.example.attendance.dto.ProfileForm;
import com.example.attendance.dto.UserForm;
import com.example.attendance.entity.Role;
import com.example.attendance.entity.User;
import com.example.attendance.exception.BusinessException;
import com.example.attendance.exception.ErrorCode;
import com.example.attendance.exception.InputValidationException;
import com.example.attendance.support.IntegrationTestBase;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** ユーザー管理（T-01、T-27〜T-31、T-46、T-52〜T-54）。 */
class UserServiceTest extends IntegrationTestBase {

    @Autowired
    UserService userService;

    private UserForm form(String username, String password, String department, Role role) {
        UserForm f = new UserForm();
        f.setUsername(username);
        f.setPassword(password);
        f.setPasswordConfirm(password);
        f.setDepartmentId(String.valueOf(departmentId(department)));
        f.setRole(role.name());
        return f;
    }

    private UserForm editForm(User u) {
        UserForm f = new UserForm();
        f.setUsername(u.getUsername());
        f.setDepartmentId(String.valueOf(u.getDepartment().getId()));
        f.setRole(u.getRole().name());
        f.setVersion(String.valueOf(u.getVersion()));
        return f;
    }

    private static void assertCode(Throwable t, ErrorCode code) {
        assertThat(t).isInstanceOf(BusinessException.class);
        assertThat(((BusinessException) t).getErrorCode()).isEqualTo(code);
    }

    @Test
    @DisplayName("T-01: パスワードは BCrypt で保存され、平文は保存されない")
    void t01_bcrypt() {
        User u = userService.createUser(form("taro", "Abcd1234", "開発部", Role.ROLE_USER), 0L);
        String hash = jdbc.queryForObject("SELECT password_hash FROM users WHERE user_id = ?", String.class, u.getId());
        assertThat(hash).startsWith("$2a$10$").doesNotContain("Abcd1234");
        assertThat(passwordEncoder.matches("Abcd1234", hash)).isTrue();
    }

    @Test
    @DisplayName("T-27: 同じユーザー名は E-USR-001。行は増えない")
    void t27_duplicate() {
        userService.createUser(form("taro", "Abcd1234", "開発部", Role.ROLE_USER), 0L);
        assertThatThrownBy(() -> userService.createUser(form("taro", "Abcd1234", "営業部", Role.ROLE_USER), 0L))
                .satisfies(t -> assertCode(t, ErrorCode.USR_001));
        assertThat(userRepository.count()).isEqualTo(1);
    }

    @Test
    @DisplayName("T-28: 部署の所属人数が50名なら E-USR-004")
    void t28_capacity() {
        insertUsersQuickly("dev", 50, "開発部");
        assertThatThrownBy(() -> userService.createUser(form("newcomer", "Abcd1234", "開発部", Role.ROLE_USER), 0L))
                .satisfies(t -> assertCode(t, ErrorCode.USR_004));
    }

    @Test
    @DisplayName("T-29: パスワード=abcdefgh（英字のみ）は E-VAL-002")
    void t29_passwordRule() {
        assertThatThrownBy(() -> userService.createUser(form("taro", "abcdefgh", "開発部", Role.ROLE_USER), 0L))
                .satisfies(t -> assertCode(t, ErrorCode.VAL_002))
                .isInstanceOf(InputValidationException.class);
    }

    @Test
    @DisplayName("ユーザー名の形式・パスワードの再確認・72文字超")
    void inputValidation() {
        InputValidationException e = (InputValidationException) org.assertj.core.api.Assertions.catchThrowable(
                () -> userService.createUser(form("ab", "Abcd1234", "開発部", Role.ROLE_USER), 0L));
        assertThat(e.getFieldErrors()).containsKey("username");

        UserForm mismatch = form("taro", "Abcd1234", "開発部", Role.ROLE_USER);
        mismatch.setPasswordConfirm("Abcd1235");
        InputValidationException e2 = (InputValidationException) org.assertj.core.api.Assertions.catchThrowable(
                () -> userService.createUser(mismatch, 0L));
        assertThat(e2.getFieldErrors()).containsEntry("passwordConfirm", "パスワードが一致しません");

        String tooLong = "a1".repeat(37);
        assertThatThrownBy(() -> userService.createUser(form("taro", tooLong, "開発部", Role.ROLE_USER), 0L))
                .satisfies(t -> assertCode(t, ErrorCode.VAL_003));
    }

    @Test
    @DisplayName("T-30: 自分自身の削除は E-USR-002")
    void t30_deleteSelf() {
        User admin = createUser("admin", "Admin1234", Role.ROLE_ADMIN, "総務部");
        assertThatThrownBy(() -> userService.deleteUser(admin.getId(), admin.getVersion(), admin.getId()))
                .satisfies(t -> assertCode(t, ErrorCode.USR_002));
    }

    @Test
    @DisplayName("T-31: 管理者が1名だけのとき、削除・一般への変更は E-USR-003")
    void t31_lastAdmin() {
        User admin = createUser("admin", "Admin1234", Role.ROLE_ADMIN, "総務部");
        UserForm demote = editForm(admin);
        demote.setRole(Role.ROLE_USER.name());
        assertThatThrownBy(() -> userService.updateUser(admin.getId(), demote, admin.getId()))
                .satisfies(t -> assertCode(t, ErrorCode.USR_003));
        assertThatThrownBy(() -> userService.deleteUser(admin.getId(), admin.getVersion(), 999L))
                .satisfies(t -> assertCode(t, ErrorCode.USR_003));
        assertThat(userRepository.findById(admin.getId()).orElseThrow().getRole()).isEqualTo(Role.ROLE_ADMIN);
    }

    @Test
    @DisplayName("管理者が2名いれば一般への変更・削除ができる。削除は論理削除")
    void deleteAndDemoteWithTwoAdmins() {
        User a = createUser("admin", "Admin1234", Role.ROLE_ADMIN, "総務部");
        User b = createUser("boss", "Admin1234", Role.ROLE_ADMIN, "総務部");
        UserForm demote = editForm(b);
        demote.setRole(Role.ROLE_USER.name());
        userService.updateUser(b.getId(), demote, a.getId());
        User demoted = userRepository.findById(b.getId()).orElseThrow();
        assertThat(demoted.getRole()).isEqualTo(Role.ROLE_USER);

        userService.deleteUser(b.getId(), demoted.getVersion(), a.getId());
        User deleted = userRepository.findById(b.getId()).orElseThrow();
        assertThat(deleted.getDeletedAt()).isNotNull();
        assertThatThrownBy(() -> userService.deleteUser(b.getId(), deleted.getVersion(), a.getId()))
                .satisfies(t -> assertCode(t, ErrorCode.USR_006));
    }

    @Test
    @DisplayName("版が古いと更新・削除は E-USR-005")
    void versionMismatch() {
        User admin = createUser("admin", "Admin1234", Role.ROLE_ADMIN, "総務部");
        User u = createUser("taro", "Abcd1234", Role.ROLE_USER, "開発部");
        UserForm stale = editForm(u);
        UserForm first = editForm(u);
        first.setEmail("taro@example.com");
        userService.updateUser(u.getId(), first, admin.getId());

        stale.setEmail("other@example.com");
        assertThatThrownBy(() -> userService.updateUser(u.getId(), stale, admin.getId()))
                .satisfies(t -> assertCode(t, ErrorCode.USR_005));
        assertThatThrownBy(() -> userService.deleteUser(u.getId(), u.getVersion(), admin.getId()))
                .satisfies(t -> assertCode(t, ErrorCode.USR_005));
    }

    @Test
    @DisplayName("T-46: 電話番号もメールアドレスも空で登録できる（連絡先は任意）")
    void t46_contactOptional() {
        User u = userService.createUser(form("taro", "Abcd1234", "開発部", Role.ROLE_USER), 0L);
        assertThat(u.getPhoneNumber()).isNull();
        assertThat(u.getEmail()).isNull();
    }

    @Test
    @DisplayName("T-52: 再確認の不一致・英字のみは E-VAL-002。パスワードは変更されない")
    void t52_passwordValidation() {
        User u = createUser("taro", "Abcd1234", Role.ROLE_USER, "開発部");
        String before = u.getPasswordHash();
        assertThatThrownBy(() -> userService.setPassword(u.getId(), new PasswordResetForm("abc12345", "abc12346"), 0L))
                .satisfies(t -> assertCode(t, ErrorCode.VAL_002));
        assertThatThrownBy(() -> userService.setPassword(u.getId(), new PasswordResetForm("abcdefgh", "abcdefgh"), 0L))
                .satisfies(t -> assertCode(t, ErrorCode.VAL_002));
        assertThat(userRepository.findById(u.getId()).orElseThrow().getPasswordHash()).isEqualTo(before);
    }

    @Test
    @DisplayName("T-53・T-54: パスワードを設定するとロックと失敗回数が解除され、BCrypt で保存される")
    void t53_unlock() {
        User u = createUser("taro", "Abcd1234", Role.ROLE_USER, "開発部");
        jdbc.update("UPDATE users SET failed_login_count = 3, locked_until = now() + interval '15 minutes' WHERE user_id = ?",
                u.getId());

        userService.setPassword(u.getId(), new PasswordResetForm("Newpass123", "Newpass123"), 0L);
        User after = userRepository.findById(u.getId()).orElseThrow();
        assertThat(after.getLockedUntil()).isNull();
        assertThat(after.getFailedLoginCount()).isZero();
        assertThat(after.getPasswordHash()).startsWith("$2a$10$");
        assertThat(passwordEncoder.matches("Newpass123", after.getPasswordHash())).isTrue();
    }

    @Test
    @DisplayName("連絡先の変更: ハイフン・全角は除いて保存。形式不正は E-VAL-002")
    void updateProfile() {
        User u = createUser("taro", "Abcd1234", Role.ROLE_USER, "開発部");
        userService.updateProfile(u.getId(), new ProfileForm("０９０-１２３４-５６７８", " taro@example.com "));
        User after = userRepository.findById(u.getId()).orElseThrow();
        assertThat(after.getPhoneNumber()).isEqualTo("09012345678");
        assertThat(after.getEmail()).isEqualTo("taro@example.com");

        assertThatThrownBy(() -> userService.updateProfile(u.getId(), new ProfileForm("123", "")))
                .satisfies(t -> assertCode(t, ErrorCode.VAL_002));
        assertThatThrownBy(() -> userService.updateProfile(u.getId(), new ProfileForm("", "not-an-email")))
                .satisfies(t -> assertCode(t, ErrorCode.VAL_002));

        userService.updateProfile(u.getId(), new ProfileForm("", ""));
        User cleared = userRepository.findById(u.getId()).orElseThrow();
        assertThat(cleared.getPhoneNumber()).isNull();
        assertThat(cleared.getEmail()).isNull();
    }

    @Test
    @DisplayName("部署を変更するときも移動先の人数上限を確認する（E-USR-004）")
    void moveToFullDepartment() {
        User admin = createUser("admin", "Admin1234", Role.ROLE_ADMIN, "総務部");
        User u = createUser("taro", "Abcd1234", Role.ROLE_USER, "開発部");
        insertUsersQuickly("sal", 50, "営業部");
        UserForm move = editForm(u);
        move.setDepartmentId(String.valueOf(departmentId("営業部")));
        assertThatThrownBy(() -> userService.updateUser(u.getId(), move, admin.getId()))
                .satisfies(t -> assertCode(t, ErrorCode.USR_004));
    }
}
