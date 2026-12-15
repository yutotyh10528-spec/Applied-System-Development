package com.example.attendance.dto.view;

/**
 * 利用者情報の表示（SCR-005 R-05・SCR-010 U-01・SCR-012）。
 *
 * @param phoneDisplay 表示用の電話番号（未登録は「未登録」）
 * @param emailDisplay 表示用のメールアドレス（未登録は「未登録」）
 * @param phoneNumber  保存値（ハイフンなし。未登録は null）
 * @param email        保存値（未登録は null）
 */
public record UserSummary(
        Long userId,
        String username,
        String phoneDisplay,
        String emailDisplay,
        String phoneNumber,
        String email,
        Long departmentId,
        String departmentName,
        String role,
        String roleLabel,
        boolean admin,
        Long version) {
}
