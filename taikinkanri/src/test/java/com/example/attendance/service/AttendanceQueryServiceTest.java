package com.example.attendance.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.attendance.dto.view.AdminAttendancePage;
import com.example.attendance.dto.view.DepartmentStatus;
import com.example.attendance.dto.view.DepartmentStatusRow;
import com.example.attendance.dto.view.MonthlyRecords;
import com.example.attendance.entity.Role;
import com.example.attendance.entity.User;
import com.example.attendance.support.IntegrationTestBase;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** 一覧・集計（T-36、T-37、T-55、名前行）。 */
class AttendanceQueryServiceTest extends IntegrationTestBase {

    @Autowired
    AttendanceQueryService queryService;
    @Autowired
    AttendanceService attendanceService;

    @Test
    @DisplayName("T-36: 部署内一覧は同じ部署だけで、削除済みのユーザーは含まない")
    void t36_departmentList() {
        User taro = createUser("taro", "Abcd1234", Role.ROLE_USER, "開発部");
        createUser("hanako", "Abcd1234", Role.ROLE_USER, "開発部");
        createUser("jiro", "Abcd1234", Role.ROLE_USER, "営業部");
        User gone = createUser("gone", "Abcd1234", Role.ROLE_USER, "開発部");
        jdbc.update("UPDATE users SET deleted_at = now() WHERE user_id = ?", gone.getId());
        attendanceService.clockIn(taro.getId(), "在宅");

        DepartmentStatus status = queryService.departmentStatusForUser(taro.getId(), LocalDate.of(2026, 11, 19));
        assertThat(status.departmentName()).isEqualTo("開発部");
        assertThat(status.rows()).extracting(DepartmentStatusRow::username).containsExactly("hanako", "taro");
        DepartmentStatusRow taroRow = status.rows().get(1);
        assertThat(taroRow.stateLabel()).isEqualTo("勤務中");
        assertThat(taroRow.location()).isEqualTo("在宅");
        assertThat(status.rows().get(0).stateLabel()).isEqualTo("未出勤");
    }

    @Test
    @DisplayName("T-37: 当月に完了した勤務3日分（各8時間）→ 月間総勤務時間 24:00、出勤日数3日")
    void t37_monthlySummary() {
        User taro = createUser("taro", "Abcd1234", Role.ROLE_USER, "開発部");
        for (int day = 3; day <= 5; day++) {
            clock.set(LocalDateTime.of(2026, 11, day, 9, 0));
            attendanceService.clockIn(taro.getId(), "本社");
            clock.set(LocalDateTime.of(2026, 11, day, 12, 0));
            attendanceService.breakStart(taro.getId());
            clock.set(LocalDateTime.of(2026, 11, day, 13, 0));
            attendanceService.breakEnd(taro.getId());
            clock.set(LocalDateTime.of(2026, 11, day, 18, 0));
            attendanceService.clockOut(taro.getId());
        }
        clock.set(LocalDateTime.of(2026, 11, 19, 9, 0));
        attendanceService.clockIn(taro.getId(), "本社"); // 未退勤は集計しない

        MonthlyRecords records = queryService.monthlyRecords(taro.getId(), YearMonth.of(2026, 11));
        assertThat(records.rows()).hasSize(4);
        assertThat(records.summary().totalWork()).isEqualTo("24:00");
        assertThat(records.summary().days()).isEqualTo(3);
        assertThat(records.summary().totalBreak()).isEqualTo("3:00");
        assertThat(records.rows().get(0).workTime()).isEqualTo("8:00");
        assertThat(records.rows().get(3).workTime()).isEqualTo("勤務中");
    }

    @Test
    @DisplayName("T-55: 120名を1ページ50名で表示。部署で絞ると件数とページが変わる")
    void t55_paging() {
        insertUsersQuickly("dev", 50, "開発部");
        insertUsersQuickly("sal", 50, "営業部");
        insertUsersQuickly("gen", 20, "総務部");

        AdminAttendancePage p1 = queryService.adminList(LocalDate.of(2026, 11, 19), null, null, 1, 0L);
        assertThat(p1.total()).isEqualTo(120);
        assertThat(p1.rows()).hasSize(50);
        assertThat(p1.from()).isEqualTo(1);
        assertThat(p1.to()).isEqualTo(50);
        assertThat(p1.totalPages()).isEqualTo(3);

        AdminAttendancePage p2 = queryService.adminList(LocalDate.of(2026, 11, 19), null, null, 2, 0L);
        assertThat(p2.from()).isEqualTo(51);
        assertThat(p2.to()).isEqualTo(100);

        AdminAttendancePage dept = queryService.adminList(LocalDate.of(2026, 11, 19), departmentId("総務部"), null, 2, 0L);
        assertThat(dept.total()).isEqualTo(20);
        assertThat(dept.page()).isEqualTo(1); // 範囲外のページは最後のページに寄せる
        assertThat(dept.totalPages()).isEqualTo(1);
    }

    @Test
    @DisplayName("名前行（あ〜わ）: ローマ字の頭文字で判定し、件数を数える")
    void nameRows() {
        for (String name : new String[] {"akira", "kenta", "sato", "taro", "chiaki", "123abc"}) {
            createUser(name, "Abcd1234", Role.ROLE_USER, "開発部");
        }
        AdminAttendancePage all = queryService.adminList(LocalDate.of(2026, 11, 19), null, null, 1, 0L);
        assertThat(all.allCount()).isEqualTo(6);
        assertThat(all.rowCounts()).containsEntry("あ", 1L).containsEntry("か", 1L)
                .containsEntry("さ", 1L).containsEntry("た", 2L).containsEntry("な", 0L);

        AdminAttendancePage ta = queryService.adminList(LocalDate.of(2026, 11, 19), null, "た", 1, 0L);
        assertThat(ta.rows()).extracting(r -> r.username()).containsExactly("chiaki", "taro");
    }

    @Test
    @DisplayName("全社員の一覧: 未退勤は「勤務中」、自分自身と最後の管理者は削除できない")
    void adminRows() {
        User admin = createUser("admin", "Admin1234", Role.ROLE_ADMIN, "総務部");
        User taro = createUser("taro", "Abcd1234", Role.ROLE_USER, "開発部");
        attendanceService.clockIn(taro.getId(), "支社");

        AdminAttendancePage page = queryService.adminList(LocalDate.of(2026, 11, 19), null, null, 1, admin.getId());
        var adminRow = page.rows().get(0);
        var taroRow = page.rows().get(1);
        assertThat(adminRow.deleteBlockedMessage()).isEqualTo("自分自身は削除できません");
        assertThat(taroRow.deleteBlockedMessage()).isNull();
        assertThat(taroRow.workTime()).isEqualTo("勤務中");
        assertThat(taroRow.location()).isEqualTo("支社");
    }
}
