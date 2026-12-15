package com.example.attendance.service;

import com.example.attendance.dto.UserForm;
import com.example.attendance.entity.Role;
import com.example.attendance.exception.ErrorCode;
import com.example.attendance.exception.InputValidationException;
import com.example.attendance.util.PhoneNumbers;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/**
 * ユーザー・連絡先・パスワードの入力検証（SCR-006・SCR-011・SCR-012、S-10）。
 * 画面側の検証は補助で、サーバーでは必ずここを通す。
 */
@Component
public class UserInputValidator {

    static final Pattern USERNAME = Pattern.compile("^[A-Za-z0-9._-]{3,50}$");
    static final Pattern HAS_LETTER = Pattern.compile("[A-Za-z]");
    static final Pattern HAS_DIGIT = Pattern.compile("[0-9]");
    static final Pattern EMAIL = Pattern.compile(
            "^[A-Za-z0-9.!#$%&'*+/=?^_`{|}~-]+@[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?(?:\\.[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?)+$");

    public static final String MSG_USERNAME_REQUIRED = "ユーザー名を入力してください";
    public static final String MSG_USERNAME_FORMAT = "ユーザー名は3〜50文字の英数字と._-で入力してください";
    public static final String MSG_PASSWORD_REQUIRED = "パスワードを入力してください";
    public static final String MSG_PASSWORD_RULE = "パスワードは8文字以上で英字と数字を含めてください";
    public static final String MSG_PASSWORD_TOO_LONG = "パスワードは72文字以内で入力してください";
    public static final String MSG_PASSWORD_MISMATCH = "パスワードが一致しません";
    public static final String MSG_PHONE_FORMAT = "電話番号の形式が正しくありません（10〜11桁の数字）";
    public static final String MSG_EMAIL_FORMAT = "メールアドレスの形式が正しくありません";
    public static final String MSG_EMAIL_TOO_LONG = "メールアドレスは254文字以内で入力してください";
    public static final String MSG_DEPARTMENT_REQUIRED = "部署を選択してください";
    public static final String MSG_ROLE_REQUIRED = "権限を選択してください";

    /** 検証済みのユーザー入力。 */
    public record ValidUser(String username, String phoneNumber, String email, String password,
                            Long departmentId, Role role, Long version) {
    }

    /** 検証済みの連絡先。 */
    public record Contact(String phoneNumber, String email) {
    }

    /**
     * ユーザー登録・編集の入力を検証する。
     *
     * @param requirePassword 登録（パスワード必須）なら true
     * @param requireVersion  編集（版が必須）なら true
     */
    public ValidUser validateUser(UserForm form, boolean requirePassword, boolean requireVersion) {
        Errors errors = new Errors();

        String username = form.getUsername() == null ? "" : form.getUsername().trim();
        if (username.isEmpty()) {
            errors.add("username", ErrorCode.VAL_001, MSG_USERNAME_REQUIRED);
        } else if (!USERNAME.matcher(username).matches()) {
            errors.add("username", username.length() > 50 || username.length() < 3 ? ErrorCode.VAL_003 : ErrorCode.VAL_002,
                    MSG_USERNAME_FORMAT);
        }

        Contact contact = checkContact(form.getPhoneNumber(), form.getEmail(), errors);

        String password = null;
        if (requirePassword) {
            password = checkPassword(form.getPassword(), form.getPasswordConfirm(), "password", "passwordConfirm", errors);
        }

        Long departmentId = parseLong(form.getDepartmentId());
        if (departmentId == null) {
            errors.add("departmentId", ErrorCode.VAL_001, MSG_DEPARTMENT_REQUIRED);
        }
        Role role = Role.fromName(form.getRole());
        if (role == null) {
            errors.add("role", ErrorCode.VAL_001, MSG_ROLE_REQUIRED);
        }
        Long version = parseLong(form.getVersion());
        if (requireVersion && version == null) {
            errors.add("version", ErrorCode.VAL_001, "画面を再読込してください");
        }
        errors.throwIfAny();
        return new ValidUser(username, contact.phoneNumber(), contact.email(), password, departmentId, role, version);
    }

    /** 連絡先（電話番号・メールアドレス。どちらも任意）を検証する。 */
    public Contact validateContact(String phoneNumber, String email) {
        Errors errors = new Errors();
        Contact contact = checkContact(phoneNumber, email, errors);
        errors.throwIfAny();
        return contact;
    }

    /** パスワードと再確認を検証する（8〜72文字、英字と数字を含む、一致）。 */
    public String validatePassword(String password, String confirm, String field, String confirmField) {
        Errors errors = new Errors();
        String result = checkPassword(password, confirm, field, confirmField, errors);
        errors.throwIfAny();
        return result;
    }

    /** パスワードの条件だけを確認する（初期管理者の作成時など）。 */
    public boolean isAcceptablePassword(String password) {
        return password != null && password.length() >= 8
                && password.getBytes(StandardCharsets.UTF_8).length <= 72
                && HAS_LETTER.matcher(password).find() && HAS_DIGIT.matcher(password).find();
    }

    public boolean isAcceptableUsername(String username) {
        return username != null && USERNAME.matcher(username).matches();
    }

    private Contact checkContact(String rawPhone, String rawEmail, Errors errors) {
        String phone = PhoneNumbers.normalize(rawPhone);
        if (phone != null && !PhoneNumbers.isValid(phone)) {
            errors.add("phoneNumber", ErrorCode.VAL_002, MSG_PHONE_FORMAT);
        }
        String email = rawEmail == null ? null : Normalizer.normalize(rawEmail, Normalizer.Form.NFKC).trim();
        if (email != null && email.isEmpty()) {
            email = null;
        }
        if (email != null) {
            if (email.length() > 254) {
                errors.add("email", ErrorCode.VAL_003, MSG_EMAIL_TOO_LONG);
            } else if (!EMAIL.matcher(email).matches()) {
                errors.add("email", ErrorCode.VAL_002, MSG_EMAIL_FORMAT);
            }
        }
        return new Contact(phone, email);
    }

    private String checkPassword(String password, String confirm, String field, String confirmField, Errors errors) {
        if (password == null || password.isEmpty()) {
            errors.add(field, ErrorCode.VAL_001, MSG_PASSWORD_REQUIRED);
            return null;
        }
        if (password.getBytes(StandardCharsets.UTF_8).length > 72) {
            errors.add(field, ErrorCode.VAL_003, MSG_PASSWORD_TOO_LONG);
            return null;
        }
        if (password.length() < 8 || !HAS_LETTER.matcher(password).find() || !HAS_DIGIT.matcher(password).find()) {
            errors.add(field, ErrorCode.VAL_002, MSG_PASSWORD_RULE);
            return null;
        }
        if (confirm == null || !password.equals(confirm)) {
            errors.add(confirmField, ErrorCode.VAL_002, MSG_PASSWORD_MISMATCH);
            return null;
        }
        return password;
    }

    private static Long parseLong(String s) {
        if (s == null || s.isBlank()) {
            return null;
        }
        try {
            return Long.valueOf(s.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** 項目ごとのエラーを集める。 */
    private static final class Errors {
        private final Map<String, String> messages = new LinkedHashMap<>();
        private ErrorCode firstCode;

        void add(String field, ErrorCode code, String message) {
            if (messages.putIfAbsent(field, message) == null && firstCode == null) {
                firstCode = code;
            }
        }

        void throwIfAny() {
            if (!messages.isEmpty()) {
                throw new InputValidationException(firstCode, messages);
            }
        }
    }
}
