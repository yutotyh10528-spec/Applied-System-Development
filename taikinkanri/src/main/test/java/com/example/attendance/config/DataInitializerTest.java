package com.example.attendance.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.attendance.entity.Role;
import com.example.attendance.entity.User;
import com.example.attendance.service.UserInputValidator;
import com.example.attendance.support.IntegrationTestBase;
import com.example.attendance.util.JstClock;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.transaction.PlatformTransactionManager;

/** 起動時の初期化（T-48・T-49）。 */
class DataInitializerTest extends IntegrationTestBase {

    @Autowired
    UserInputValidator validator;
    @Autowired
    JstClock jstClock;
    @Autowired
    PlatformTransactionManager transactionManager;

    private DataInitializer initializer(MockEnvironment env) {
        return new DataInitializer(departmentRepository, userRepository, passwordEncoder, validator, env, jstClock,
                transactionManager);
    }

    @Test
    @DisplayName("T-48: 管理者が0名なら環境変数から1名作成し、2回目は作成しない")
    void t48_initialAdmin() {
        MockEnvironment env = new MockEnvironment()
                .withProperty("ADMIN_USERNAME", "admin")
                .withProperty("ADMIN_PASSWORD", "Admin1234")
                .withProperty("ADMIN_CONTACT_EMAIL", "admin@example.com");

        assertThat(initializer(env).initAdmin()).isTrue();
        assertThat(initializer(env).initAdmin()).isFalse();
        assertThat(userRepository.countByRoleAndDeletedAtIsNull(Role.ROLE_ADMIN)).isEqualTo(1);
        Long adminId = userRepository.findByUsernameAndDeletedAtIsNull("admin").orElseThrow().getId();
        User admin = userRepository.findWithDepartmentByIdAndDeletedAtIsNull(adminId).orElseThrow();
        assertThat(admin.getPasswordHash()).startsWith("$2a$10$");
        assertThat(admin.getEmail()).isEqualTo("admin@example.com");
        assertThat(admin.getDepartment().getName()).isEqualTo("情報システム部");
    }

    @Test
    @DisplayName("環境変数がない・パスワードが条件を満たさないときは作成しない")
    void noAdminWithoutValidEnvironment() {
        assertThat(initializer(new MockEnvironment()).initAdmin()).isFalse();
        MockEnvironment weak = new MockEnvironment()
                .withProperty("ADMIN_USERNAME", "admin")
                .withProperty("ADMIN_PASSWORD", "password");
        assertThat(initializer(weak).initAdmin()).isFalse();
        assertThat(userRepository.count()).isZero();
    }

    @Test
    @DisplayName("T-49: 部署が0件なら10件作成し、2回目の起動で重複しない")
    void t49_departments() {
        jdbc.execute("TRUNCATE departments RESTART IDENTITY CASCADE");
        DataInitializer init = initializer(new MockEnvironment());
        assertThat(init.initDepartments()).isEqualTo(10);
        assertThat(init.initDepartments()).isZero();
        assertThat(departmentRepository.count()).isEqualTo(10);
        assertThat(departmentRepository.findByName("物流部")).isPresent();
    }
}
