package com.example.attendance.tools;

import java.io.BufferedReader;
import java.io.Console;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

/**
 * 管理者のパスワードの緊急復旧（基本設計 10.7）で使う、BCrypt ハッシュを作る小さなツール。
 * <pre>
 *   java -jar attendance.jar hash-password
 * </pre>
 * 入力したパスワードは画面に表示せず、ハッシュだけを出力する（パスワードはどこにも保存しない）。
 * 出力したハッシュで users.password_hash を更新し、failed_login_count=0、locked_until=NULL にする。
 */
public final class PasswordHashTool {

    private PasswordHashTool() {
    }

    public static int run() {
        char[] password;
        Console console = System.console();
        try {
            if (console != null && console.isTerminal()) {
                password = console.readPassword("一時パスワード（8〜72文字、英字と数字を含む）: ");
                char[] confirm = console.readPassword("もう一度入力: ");
                if (password == null || confirm == null || !Arrays.equals(password, confirm)) {
                    System.err.println("パスワードが一致しません");
                    return 1;
                }
                Arrays.fill(confirm, '\0');
            } else {
                BufferedReader reader = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
                String line = reader.readLine();
                password = line == null ? new char[0] : line.toCharArray();
            }
        } catch (IOException e) {
            System.err.println("入力を読み取れません");
            return 1;
        }
        String value = new String(password);
        Arrays.fill(password, '\0');
        boolean ok = value.length() >= 8 && value.getBytes(StandardCharsets.UTF_8).length <= 72
                && value.matches(".*[A-Za-z].*") && value.matches(".*[0-9].*");
        if (!ok) {
            System.err.println("パスワードは8〜72文字で、英字と数字を含めてください");
            return 1;
        }
        System.out.println(new BCryptPasswordEncoder(10).encode(value));
        return 0;
    }
}
