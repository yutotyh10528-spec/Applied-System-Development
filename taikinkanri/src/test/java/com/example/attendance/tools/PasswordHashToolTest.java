package com.example.attendance.tools;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

/** 緊急復旧用のハッシュ作成ツール（基本設計 10.7）。 */
class PasswordHashToolTest {

    private final InputStream originalIn = System.in;
    private final PrintStream originalOut = System.out;
    private final PrintStream originalErr = System.err;

    @AfterEach
    void restore() {
        System.setIn(originalIn);
        System.setOut(originalOut);
        System.setErr(originalErr);
    }

    private int run(String input, ByteArrayOutputStream out) {
        System.setIn(new ByteArrayInputStream(input.getBytes(StandardCharsets.UTF_8)));
        System.setOut(new PrintStream(out, true, StandardCharsets.UTF_8));
        System.setErr(new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8));
        return PasswordHashTool.run();
    }

    @Test
    @DisplayName("条件を満たすパスワードは BCrypt のハッシュだけを出力する")
    void hashes() {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        assertThat(run("Temp1234\n", out)).isZero();
        String hash = out.toString(StandardCharsets.UTF_8).trim();
        assertThat(hash).startsWith("$2a$10$").doesNotContain("Temp1234");
        assertThat(new BCryptPasswordEncoder().matches("Temp1234", hash)).isTrue();
    }

    @Test
    @DisplayName("条件を満たさないパスワードは出力しない")
    void rejectsWeakPassword() {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        assertThat(run("password\n", out)).isEqualTo(1);
        assertThat(out.toString(StandardCharsets.UTF_8)).isEmpty();
    }
}
