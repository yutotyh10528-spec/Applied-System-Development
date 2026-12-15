package com.example.attendance.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import org.hibernate.annotations.DynamicUpdate;

/**
 * ユーザー（users）。削除は論理削除（deleted_at）。
 * <p>連続失敗回数・ロックは一括 UPDATE で更新するため、管理者の編集と競合しないよう
 * 変更した列だけを UPDATE する（{@link DynamicUpdate}）。</p>
 */
@Entity
@Table(name = "users")
@DynamicUpdate
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "user_id")
    private Long id;

    @Column(name = "username", nullable = false, length = 50)
    private String username;

    @Column(name = "password_hash", nullable = false, length = 100)
    private String passwordHash;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "department_id", nullable = false)
    private Department department;

    @Enumerated(EnumType.STRING)
    @Column(name = "role", nullable = false, length = 20)
    private Role role;

    @Column(name = "phone_number", length = 11)
    private String phoneNumber;

    @Column(name = "email", length = 254)
    private String email;

    @Column(name = "failed_login_count", nullable = false)
    private int failedLoginCount;

    @Column(name = "locked_until")
    private Instant lockedUntil;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected User() {
    }

    public User(String username, String passwordHash, Department department, Role role,
                String phoneNumber, String email, Instant now) {
        this.username = username;
        this.passwordHash = passwordHash;
        this.department = department;
        this.role = role;
        this.phoneNumber = phoneNumber;
        this.email = email;
        this.failedLoginCount = 0;
        this.createdAt = now;
        this.updatedAt = now;
    }

    /** 管理者による基本情報の変更（パスワードは含まない）。 */
    public void updateProfileByAdmin(String username, String phoneNumber, String email,
                                     Department department, Role role, Instant now) {
        this.username = username;
        this.phoneNumber = phoneNumber;
        this.email = email;
        this.department = department;
        this.role = role;
        this.updatedAt = now;
    }

    /** 本人による連絡先の変更。 */
    public void updateContact(String phoneNumber, String email, Instant now) {
        this.phoneNumber = phoneNumber;
        this.email = email;
        this.updatedAt = now;
    }

    /** 管理者によるパスワードの設定。失敗回数とロックを解除する。 */
    public void changePassword(String passwordHash, Instant now) {
        this.passwordHash = passwordHash;
        this.failedLoginCount = 0;
        this.lockedUntil = null;
        this.updatedAt = now;
    }

    public void markDeleted(Instant now) {
        this.deletedAt = now;
        this.updatedAt = now;
    }

    public boolean isDeleted() {
        return deletedAt != null;
    }

    public boolean isAdmin() {
        return role == Role.ROLE_ADMIN;
    }

    public Long getId() {
        return id;
    }

    public String getUsername() {
        return username;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public Department getDepartment() {
        return department;
    }

    public Role getRole() {
        return role;
    }

    public String getPhoneNumber() {
        return phoneNumber;
    }

    public String getEmail() {
        return email;
    }

    public int getFailedLoginCount() {
        return failedLoginCount;
    }

    public Instant getLockedUntil() {
        return lockedUntil;
    }

    public Instant getDeletedAt() {
        return deletedAt;
    }

    public Long getVersion() {
        return version;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
