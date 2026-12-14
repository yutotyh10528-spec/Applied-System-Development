package com.example.attendance.dto;

/** 管理者による利用者のパスワードの設定（SCR-012 UE-04〜UE-06、API-25）のフォーム。 */
public class PasswordResetForm {

    private String newPassword;
    private String newPasswordConfirm;

    public PasswordResetForm() {
    }

    public PasswordResetForm(String newPassword, String newPasswordConfirm) {
        this.newPassword = newPassword;
        this.newPasswordConfirm = newPasswordConfirm;
    }

    public String getNewPassword() {
        return newPassword;
    }

    public void setNewPassword(String newPassword) {
        this.newPassword = newPassword;
    }

    public String getNewPasswordConfirm() {
        return newPasswordConfirm;
    }

    public void setNewPasswordConfirm(String newPasswordConfirm) {
        this.newPasswordConfirm = newPasswordConfirm;
    }
}
