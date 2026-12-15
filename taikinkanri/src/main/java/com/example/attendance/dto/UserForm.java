package com.example.attendance.dto;

/**
 * ユーザー登録（SCR-011）・ユーザー情報編集（SCR-012）のフォーム。
 * <p>型の変換エラーで画面が壊れないよう、すべて文字列で受け取り、検証時に変換する。</p>
 */
public class UserForm {

    private String username;
    private String phoneNumber;
    private String email;
    private String password;
    private String passwordConfirm;
    private String departmentId;
    private String role;
    private String version;

    public String getUsername() {
        return username;
    }

    public void setUsername(String username) {
        this.username = username;
    }

    public String getPhoneNumber() {
        return phoneNumber;
    }

    public void setPhoneNumber(String phoneNumber) {
        this.phoneNumber = phoneNumber;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public String getPassword() {
        return password;
    }

    public void setPassword(String password) {
        this.password = password;
    }

    public String getPasswordConfirm() {
        return passwordConfirm;
    }

    public void setPasswordConfirm(String passwordConfirm) {
        this.passwordConfirm = passwordConfirm;
    }

    public String getDepartmentId() {
        return departmentId;
    }

    public void setDepartmentId(String departmentId) {
        this.departmentId = departmentId;
    }

    public String getRole() {
        return role;
    }

    public void setRole(String role) {
        this.role = role;
    }

    public String getVersion() {
        return version;
    }

    public void setVersion(String version) {
        this.version = version;
    }

    /** 画面の再表示用にパスワードを消す（パスワードは再表示しない）。 */
    public void clearPasswords() {
        this.password = null;
        this.passwordConfirm = null;
    }
}
