package com.example.attendance.dto;

/** 個人情報変更（SCR-006）のフォーム。どちらも任意。 */
public class ProfileForm {

    private String phoneNumber;
    private String email;

    public ProfileForm() {
    }

    public ProfileForm(String phoneNumber, String email) {
        this.phoneNumber = phoneNumber;
        this.email = email;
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
}
