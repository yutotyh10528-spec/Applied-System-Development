package com.example.attendance.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.logout;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.authenticated;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.attendance.dto.PasswordResetForm;
import com.example.attendance.dto.UserForm;
import com.example.attendance.entity.Attendance;
import com.example.attendance.entity.Role;
import com.example.attendance.entity.User;
import com.example.attendance.repository.AttendanceRepository;
import com.example.attendance.security.LoginUser;
import com.example.attendance.service.AttendanceService;
import com.example.attendance.service.UserService;
import com.example.attendance.support.IntegrationTestBase;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDateTime;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/** 画面・API・認証・権限の結合テスト（T-02〜T-05、T-32、T-38〜T-44、T-47、T-51、T-58、T-60、T-61 ほか）。 */
class WebIntegrationTest extends IntegrationTestBase {

    @Autowired
    MockMvc mvc;
    @Autowired
    UserService userService;
    @Autowired
    AttendanceService attendanceService;
    @Autowired
    AttendanceRepository attendanceRepository;

    User admin;
    User taro;

    @BeforeEach
    void setUp() {
        admin = createUser("admin", "Admin1234", Role.ROLE_ADMIN, "総務部");
        taro = createUser("taro", "Abcd1234", Role.ROLE_USER, "開発部");
    }

    private static LoginUser login(User u) {
        return new LoginUser(u.getId(), u.getUsername(), null, u.getRole(), true);
    }

    private String body(MvcResult r) throws Exception {
        return r.getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    // ---------- 認証（SCR-001・SCR-002） ----------

    @Test
    @DisplayName("T-02: 一般ユーザーで認証すると /home → 一般の打刻画面")
    void t02_loginSuccess() throws Exception {
        mvc.perform(formLogin("/login").user("taro").password("Abcd1234"))
                .andExpect(redirectedUrl("/home"))
                .andExpect(authenticated().withRoles("USER"));
        mvc.perform(get("/home").with(user(login(taro)))).andExpect(redirectedUrl("/attendance"));
        mvc.perform(get("/attendance").with(user(login(taro))))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("休憩開始")))
                .andExpect(content().string(not(containsString("管理者ホーム"))));
    }

    @Test
    @DisplayName("T-03: パスワードが違うと /login?error。失敗回数が+1")
    void t03_loginFailure() throws Exception {
        mvc.perform(formLogin("/login").user("taro").password("wrong1234")).andExpect(redirectedUrl("/login?error"));
        assertThat(jdbc.queryForObject("SELECT failed_login_count FROM users WHERE user_id = ?", Integer.class, taro.getId()))
                .isEqualTo(1);
        MvcResult page = mvc.perform(get("/login").param("error", "")).andExpect(status().isOk()).andReturn();
        assertThat(body(page)).contains("ユーザー名またはパスワードが違います");
    }

    @Test
    @DisplayName("T-04: 失敗4回の後にもう1回失敗するとロック。正しいパスワードでも拒否（E-AUTH-002）")
    void t04_lock() throws Exception {
        jdbc.update("UPDATE users SET failed_login_count = 4 WHERE user_id = ?", taro.getId());
        mvc.perform(formLogin("/login").user("taro").password("wrong1234")).andExpect(redirectedUrl("/login?locked"));
        assertThat(jdbc.queryForObject("SELECT locked_until IS NOT NULL FROM users WHERE user_id = ?", Boolean.class,
                taro.getId())).isTrue();
        mvc.perform(formLogin("/login").user("taro").password("Abcd1234")).andExpect(redirectedUrl("/login?locked"));
        MvcResult page = mvc.perform(get("/login").param("locked", "")).andReturn();
        assertThat(body(page)).contains("アカウントがロックされています。15分後に再度お試しください");

        clock.advance(Duration.ofMinutes(16));
        mvc.perform(formLogin("/login").user("taro").password("Abcd1234")).andExpect(redirectedUrl("/home"));
    }

    @Test
    @DisplayName("T-05: 削除済みのユーザーは認証されない（E-AUTH-001）")
    void t05_deletedUser() throws Exception {
        jdbc.update("UPDATE users SET deleted_at = now() WHERE user_id = ?", taro.getId());
        mvc.perform(formLogin("/login").user("taro").password("Abcd1234")).andExpect(redirectedUrl("/login?error"));
    }

    @Test
    @DisplayName("未入力は E-VAL-001（失敗回数は数えない）")
    void blankLogin() throws Exception {
        mvc.perform(formLogin("/login").user("").password("x")).andExpect(redirectedUrl("/login?missing=username"));
        mvc.perform(formLogin("/login").user("taro").password("")).andExpect(redirectedUrl("/login?missing=password"));
        assertThat(jdbc.queryForObject("SELECT failed_login_count FROM users WHERE user_id = ?", Integer.class, taro.getId()))
                .isZero();
    }

    // ---------- 認可・セッション ----------

    @Test
    @DisplayName("T-39: 一般ユーザーが管理者の画面を開くと 403（E-AUTH-004）")
    void t39_forbidden() throws Exception {
        MvcResult r = mvc.perform(get("/admin/attendance").with(user(login(taro))))
                .andExpect(status().isForbidden()).andReturn();
        assertThat(body(r)).doesNotContain("社員全員勤怠管理表");
        mvc.perform(put("/api/admin/attendances/1").with(user(login(taro))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("E-AUTH-004"));
    }

    @Test
    @DisplayName("T-40: 未ログインで記録表を開くとログイン画面へ。API は 401（E-AUTH-003）")
    void t40_unauthenticated() throws Exception {
        mvc.perform(get("/attendance/records")).andExpect(redirectedUrl("/login?required"));
        mvc.perform(get("/api/attendance/status"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("E-AUTH-003"));
    }

    @Test
    @DisplayName("T-41: CSRF トークンなしの出勤は 403。出勤は記録されない")
    void t41_csrf() throws Exception {
        mvc.perform(post("/api/attendance/clock-in").with(user(login(taro)))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"workLocation\":\"本社\"}"))
                .andExpect(status().isForbidden());
        assertThat(attendanceRepository.count()).isZero();
    }

    @Test
    @DisplayName("T-32: 権限を変更すると対象のセッションが失効し、次のアクセスでログイン画面へ")
    void t32_sessionExpiredByRoleChange() throws Exception {
        MvcResult loginResult = mvc.perform(formLogin("/login").user("taro").password("Abcd1234")).andReturn();
        MockHttpSession session = (MockHttpSession) loginResult.getRequest().getSession(false);
        mvc.perform(get("/attendance").session(session)).andExpect(status().isOk());

        UserForm f = new UserForm();
        f.setUsername("taro");
        f.setDepartmentId(String.valueOf(taro.getDepartment().getId()));
        f.setRole(Role.ROLE_ADMIN.name());
        f.setVersion(String.valueOf(userRepository.findById(taro.getId()).orElseThrow().getVersion()));
        userService.updateUser(taro.getId(), f, admin.getId());

        mvc.perform(get("/attendance").session(session)).andExpect(redirectedUrl("/login?expired"));
    }

    @Test
    @DisplayName("T-38: 管理者がパスワードを設定すると既存のセッションが失効し、新しいパスワードだけで認証できる")
    void t38_passwordSetByAdmin() throws Exception {
        MvcResult loginResult = mvc.perform(formLogin("/login").user("taro").password("Abcd1234")).andReturn();
        MockHttpSession session = (MockHttpSession) loginResult.getRequest().getSession(false);

        userService.setPassword(taro.getId(), new PasswordResetForm("Newpass123", "Newpass123"), admin.getId());

        mvc.perform(get("/api/attendance/status").session(session))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("E-AUTH-003"));
        mvc.perform(formLogin("/login").user("taro").password("Abcd1234")).andExpect(redirectedUrl("/login?error"));
        mvc.perform(formLogin("/login").user("taro").password("Newpass123")).andExpect(redirectedUrl("/home"));
    }

    @Test
    @DisplayName("T-58: セッションの期限切れは /login?expired で案内する")
    void t58_expiredSession() throws Exception {
        mvc.perform(get("/attendance/records").with(request -> {
            request.setRequestedSessionId("expired-session-id");
            request.setRequestedSessionIdValid(false);
            return request;
        })).andExpect(redirectedUrl("/login?expired"));
        MvcResult page = mvc.perform(get("/login").param("expired", "")).andReturn();
        assertThat(body(page)).contains("ログインの有効期限が切れました。再度ログインしてください");
    }

    @Test
    @DisplayName("L-07: ログイン後は元の画面へ戻る。権限外の画面だった場合はホームへ")
    void returnToOriginalScreen() throws Exception {
        MvcResult first = mvc.perform(get("/attendance/records").queryParam("month", "2026-10"))
                .andExpect(redirectedUrl("/login?required")).andReturn();
        MockHttpSession session = (MockHttpSession) first.getRequest().getSession(false);
        MvcResult login = mvc.perform(post("/login").session(session).with(csrf())
                        .param("username", "taro").param("password", "Abcd1234"))
                .andExpect(status().is3xxRedirection()).andReturn();
        assertThat(login.getResponse().getRedirectedUrl()).contains("/attendance/records?month=2026-10");

        MvcResult admin = mvc.perform(get("/admin/attendance")).andReturn();
        MockHttpSession session2 = (MockHttpSession) admin.getRequest().getSession(false);
        mvc.perform(post("/login").session(session2).with(csrf())
                        .param("username", "taro").param("password", "Abcd1234"))
                .andExpect(redirectedUrl("/home"));
    }

    @Test
    @DisplayName("セッション切れのフォーム送信（CSRF トークンなし）は /login?expired、API は 401")
    void expiredSessionPost() throws Exception {
        mvc.perform(post("/profile").param("phoneNumber", "").param("email", "").with(request -> {
            request.setRequestedSessionId("expired-session-id");
            request.setRequestedSessionIdValid(false);
            return request;
        })).andExpect(redirectedUrl("/login?expired"));
        mvc.perform(post("/api/attendance/clock-out").with(request -> {
            request.setRequestedSessionId("expired-session-id");
            request.setRequestedSessionIdValid(false);
            return request;
        })).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("E-AUTH-003"));
    }

    @Test
    @DisplayName("T-60: ログアウトするとログイン画面へ")
    void t60_logout() throws Exception {
        mvc.perform(logout("/logout")).andExpect(redirectedUrl("/login?logout"));
    }

    @Test
    @DisplayName("T-51: 一般ユーザーは他人のパスワードを設定できない（403）")
    void t51_passwordByUser() throws Exception {
        String before = userRepository.findById(admin.getId()).orElseThrow().getPasswordHash();
        mvc.perform(post("/admin/users/" + admin.getId() + "/password").with(user(login(taro))).with(csrf())
                        .param("newPassword", "Hacked123").param("newPasswordConfirm", "Hacked123"))
                .andExpect(status().isForbidden());
        assertThat(userRepository.findById(admin.getId()).orElseThrow().getPasswordHash()).isEqualTo(before);
    }

    // ---------- 打刻 API ----------

    @Test
    @DisplayName("API-07: 出勤は 201 と AttendanceStatus。T-61: 2回目は 409（E-ATT-001）で1件だけ")
    void clockInApi() throws Exception {
        MvcResult r = mvc.perform(post("/api/attendance/clock-in").with(user(login(taro))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).characterEncoding("UTF-8")
                        .content("{\"workLocation\":\"在宅\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.state").value("WORKING"))
                .andExpect(jsonPath("$.workDate").value("2026-11-19"))
                .andExpect(jsonPath("$.clockInAt").value("2026-11-19T09:00:00+09:00"))
                .andExpect(jsonPath("$.alertVoice").value(false))
                .andReturn();
        assertThat(body(r)).contains("在宅").contains("出勤を記録しました（9:00）");

        MvcResult dup = mvc.perform(post("/api/attendance/clock-in").with(user(login(taro))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"workLocation\":\"本社\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("E-ATT-001"))
                .andReturn();
        assertThat(body(dup)).contains("本日は既に出勤が記録されています");
        assertThat(attendanceRepository.count()).isEqualTo(1);
    }

    @Test
    @DisplayName("API-08〜12: 退勤・休憩・勤務地・確認、勤務地の不正値は 400（E-VAL-002）")
    void punchApis() throws Exception {
        mvc.perform(post("/api/attendance/clock-in").with(user(login(taro))).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"workLocation\":\"自宅\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("E-VAL-002"));
        mvc.perform(post("/api/attendance/clock-in").with(user(login(taro))).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("E-VAL-002"));
        mvc.perform(post("/api/attendance/clock-out").with(user(login(taro))).with(csrf()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("E-ATT-003"));

        attendanceService.clockIn(taro.getId(), "本社");
        clock.advance(Duration.ofHours(3));
        mvc.perform(post("/api/attendance/break-start").with(user(login(taro))).with(csrf()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.state").value("BREAKING"));
        clock.advance(Duration.ofHours(1));
        mvc.perform(post("/api/attendance/break-end").with(user(login(taro))).with(csrf()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.state").value("WORKING"));
        mvc.perform(post("/api/attendance/location").with(user(login(taro))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).characterEncoding("UTF-8").content("{\"workLocation\":\"出張\"}"))
                .andExpect(status().isOk());
        mvc.perform(post("/api/alerts/ack").with(user(login(taro))).with(csrf())).andExpect(status().isNoContent());
        clock.advance(Duration.ofHours(5));
        mvc.perform(post("/api/attendance/clock-out").with(user(login(taro))).with(csrf()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.state").value("FINISHED"));
        mvc.perform(get("/api/attendance/status").with(user(login(taro))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("FINISHED"))
                .andExpect(jsonPath("$.clockOutAt").value("2026-11-19T18:00:00+09:00"));
    }

    // ---------- 画面の表示（全画面が描画できること） ----------

    @Test
    @DisplayName("一般ユーザーの画面（SCR-003〜SCR-007）が表示できる")
    void userScreens() throws Exception {
        attendanceService.clockIn(taro.getId(), "本社");
        mvc.perform(get("/password-reset")).andExpect(status().isOk())
                .andExpect(content().string(containsString("管理者に連絡してください")));
        mvc.perform(get("/attendance").with(user(login(taro)))).andExpect(status().isOk())
                .andExpect(content().string(containsString("部署の状況")));
        mvc.perform(get("/attendance/records").with(user(login(taro)))).andExpect(status().isOk())
                .andExpect(content().string(containsString("出退勤記録表")))
                .andExpect(content().string(containsString("勤務中")));
        mvc.perform(get("/attendance/records").param("month", "2099-01").with(user(login(taro))))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("未来の月は表示できません")));
        mvc.perform(get("/department/attendance").with(user(login(taro)))).andExpect(status().isOk())
                .andExpect(content().string(containsString("部署内勤怠状況一覧")))
                .andExpect(content().string(containsString("taro")));
        mvc.perform(get("/profile").with(user(login(taro)))).andExpect(status().isOk())
                .andExpect(content().string(containsString("個人情報変更")));
    }

    @Test
    @DisplayName("前日の退勤忘れは、打刻画面の出勤に日付を付けて表示する（当日の勤務は時刻だけ）")
    void previousDayShiftShowsDate() throws Exception {
        clock.set(LocalDateTime.of(2026, 11, 18, 9, 0));
        attendanceService.clockIn(taro.getId(), "本社");
        clock.set(LocalDateTime.of(2026, 11, 19, 9, 30));
        attendanceService.clockIn(admin.getId(), "本社");

        MvcResult previous = mvc.perform(get("/attendance").with(user(login(taro)))).andExpect(status().isOk()).andReturn();
        assertThat(body(previous)).contains("出勤 11月18日（水）09:00").contains("previous-day");

        MvcResult today = mvc.perform(get("/attendance").with(user(login(admin)))).andExpect(status().isOk()).andReturn();
        assertThat(body(today)).contains("出勤 09:30").doesNotContain("previous-day");
    }

    @Test
    @DisplayName("T-47: 個人情報変更画面にパスワード欄はなく、POST /password-reset は受け付けない")
    void t47_noPasswordChange() throws Exception {
        MvcResult r = mvc.perform(get("/profile").with(user(login(taro)))).andReturn();
        assertThat(body(r)).doesNotContain("type=\"password\"");
        mvc.perform(post("/password-reset").with(csrf()).param("password", "Abcd1234"))
                .andExpect(status().is4xxClientError());
    }

    @Test
    @DisplayName("個人情報の保存（API-15）: 成功は記録表へ、入力エラーは 400 で再表示")
    void profileSave() throws Exception {
        mvc.perform(post("/profile").with(user(login(taro))).with(csrf())
                        .param("phoneNumber", "090-1234-5678").param("email", "taro@example.com"))
                .andExpect(redirectedUrl("/attendance/records?saved"));
        assertThat(userRepository.findById(taro.getId()).orElseThrow().getPhoneNumber()).isEqualTo("09012345678");
        MvcResult bad = mvc.perform(post("/profile").with(user(login(taro))).with(csrf())
                        .param("phoneNumber", "12-34").param("email", ""))
                .andExpect(status().isBadRequest()).andReturn();
        assertThat(body(bad)).contains("電話番号の形式が正しくありません（10〜11桁の数字）");
    }

    @Test
    @DisplayName("管理者の画面（SCR-008〜SCR-012）が表示できる")
    void adminScreens() throws Exception {
        attendanceService.clockIn(taro.getId(), "支社");
        clock.advance(Duration.ofHours(9));
        attendanceService.clockOut(taro.getId());

        mvc.perform(get("/attendance").with(user(login(admin)))).andExpect(status().isOk())
                .andExpect(content().string(containsString("管理者ホーム")));
        MvcResult list = mvc.perform(get("/admin/attendance").with(user(login(admin))))
                .andExpect(status().isOk()).andReturn();
        assertThat(body(list)).contains("社員全員勤怠管理表").contains("該当 2名（1〜2名を表示）").contains("9:00");
        mvc.perform(get("/admin/users/new").with(user(login(admin)))).andExpect(status().isOk())
                .andExpect(content().string(containsString("新規ユーザー登録")));
        mvc.perform(get("/admin/users/" + taro.getId() + "/edit").with(user(login(admin)))).andExpect(status().isOk())
                .andExpect(content().string(containsString("パスワードの設定")));
        MvcResult detail = mvc.perform(get("/admin/users/" + taro.getId() + "/attendance").param("month", "2026-11")
                        .param("back", "date=2026-11-19&page=1").with(user(login(admin))))
                .andExpect(status().isOk()).andReturn();
        assertThat(body(detail)).contains("社員ごとの詳細勤怠管理表").contains("09:00").contains("18:00")
                .contains("href=\"/admin/attendance?date=2026-11-19&amp;page=1\"");
        mvc.perform(get("/admin/users/9999/attendance").with(user(login(admin)))).andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("ユーザー登録・更新・削除（API-21・23・24）")
    void userManagementFlow() throws Exception {
        mvc.perform(post("/admin/users").with(user(login(admin))).with(csrf())
                        .param("username", "hanako").param("phoneNumber", "").param("email", "hanako@example.com")
                        .param("password", "Hanako123").param("passwordConfirm", "Hanako123")
                        .param("departmentId", String.valueOf(departmentId("営業部"))).param("role", "ROLE_USER"))
                .andExpect(redirectedUrl("/admin/attendance?created"));
        User hanako = userRepository.findByUsernameAndDeletedAtIsNull("hanako").orElseThrow();

        MvcResult bad = mvc.perform(post("/admin/users").with(user(login(admin))).with(csrf())
                        .param("username", "hanako").param("password", "short").param("passwordConfirm", "short")
                        .param("departmentId", String.valueOf(departmentId("営業部"))).param("role", "ROLE_USER"))
                .andExpect(status().isBadRequest()).andReturn();
        assertThat(body(bad)).contains("パスワードは8文字以上で英字と数字を含めてください");

        mvc.perform(post("/admin/users/" + hanako.getId()).with(user(login(admin))).with(csrf())
                        .param("username", "hanako").param("email", "hanako2@example.com")
                        .param("departmentId", String.valueOf(departmentId("営業部"))).param("role", "ROLE_USER")
                        .param("version", String.valueOf(hanako.getVersion()))
                        .param("returnTo", "/admin/attendance?date=2026-11-19&page=1"))
                .andExpect(redirectedUrl("/admin/attendance?date=2026-11-19&page=1&updated"));

        mvc.perform(post("/admin/users/" + admin.getId() + "/delete").with(user(login(admin))).with(csrf())
                        .param("version", String.valueOf(admin.getVersion())).param("listQuery", "page=1"))
                .andExpect(redirectedUrl("/admin/attendance?page=1&error=E-USR-002"));
        mvc.perform(post("/admin/users/" + admin.getId() + "/delete").with(user(login(admin))).with(csrf())
                        .accept(MediaType.APPLICATION_JSON).param("version", String.valueOf(admin.getVersion())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("E-USR-002"));

        Long version = userRepository.findById(hanako.getId()).orElseThrow().getVersion();
        mvc.perform(post("/admin/users/" + hanako.getId() + "/delete").with(user(login(admin))).with(csrf())
                        .param("version", String.valueOf(version)).param("listQuery", "page=1"))
                .andExpect(redirectedUrl("/admin/attendance?page=1&deleted"));
        mvc.perform(formLogin("/login").user("hanako").password("Hanako123")).andExpect(redirectedUrl("/login?error"));
    }

    @Test
    @DisplayName("API-19: 管理者が勤怠を修正できる（版が古いと 409）")
    void adminAttendanceApi() throws Exception {
        attendanceService.clockIn(taro.getId(), "本社");
        clock.advance(Duration.ofHours(9));
        attendanceService.clockOut(taro.getId());
        Attendance a = attendanceRepository.findAll().get(0);
        String json = "{\"clockInAt\":\"2026-11-19T08:30:00+09:00\",\"clockOutAt\":\"2026-11-19T17:30:00+09:00\","
                + "\"workLocation\":\"在宅\",\"breaks\":[{\"breakStartAt\":\"2026-11-19T12:00:00+09:00\","
                + "\"breakEndAt\":\"2026-11-19T13:00:00+09:00\"}],\"version\":" + a.getVersion() + "}";

        mvc.perform(put("/api/admin/attendances/" + a.getId()).with(user(login(admin))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).characterEncoding("UTF-8").content(json))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.workMinutes").value(480))
                .andExpect(jsonPath("$.breakMinutes").value(60))
                .andExpect(jsonPath("$.clockInAt").value("2026-11-19T08:30:00+09:00"));
        mvc.perform(put("/api/admin/attendances/" + a.getId()).with(user(login(admin))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).characterEncoding("UTF-8").content(json))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("E-ATT-006"));
    }

    // ---------- セキュリティ（XSS・SQL インジェクション・エラーページ） ----------

    @Test
    @DisplayName("T-42: ユーザー名のスクリプトは実行されず、文字列として表示される")
    void t42_xss() throws Exception {
        jdbc.update("INSERT INTO users (username, password_hash, department_id, role) VALUES (?, 'x', ?, 'ROLE_USER')",
                "<script>alert(1)</script>", departmentId("開発部"));
        MvcResult r = mvc.perform(get("/admin/attendance").with(user(login(admin)))).andExpect(status().isOk()).andReturn();
        assertThat(body(r)).contains("&lt;script&gt;alert(1)&lt;/script&gt;").doesNotContain("<script>alert(1)</script>");
        assertThat(r.getResponse().getHeader("Content-Security-Policy")).contains("script-src 'self'");
    }

    @Test
    @DisplayName("T-43: 名前行に 1' OR '1'='1 を指定しても SQL として解釈されない")
    void t43_sqlInjection() throws Exception {
        MvcResult r = mvc.perform(get("/admin/attendance").param("initial", "1' OR '1'='1").with(user(login(admin))))
                .andExpect(status().isOk()).andReturn();
        assertThat(body(r)).contains("名前行の指定が正しくありません");
    }

    @Test
    @DisplayName("T-44: 存在しない URL はエラーページ（SCR-014）。スタックトレースは出さない")
    void t44_errorPage() throws Exception {
        MvcResult r = mvc.perform(get("/no-such-page").with(user(login(taro)))).andExpect(status().isNotFound()).andReturn();
        assertThat(body(r)).contains("ページを表示できません。").contains("ホームへ")
                .doesNotContain("Exception").doesNotContain("at com.example");
    }

    @Test
    @DisplayName("S-13: セキュリティヘッダー")
    void securityHeaders() throws Exception {
        MvcResult r = mvc.perform(get("/login")).andReturn();
        assertThat(r.getResponse().getHeader("X-Frame-Options")).isEqualTo("DENY");
        assertThat(r.getResponse().getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
        assertThat(r.getResponse().getHeader("Referrer-Policy")).isEqualTo("same-origin");
        assertThat(r.getResponse().getHeader("Content-Security-Policy")).contains("default-src 'self'");
    }
}
