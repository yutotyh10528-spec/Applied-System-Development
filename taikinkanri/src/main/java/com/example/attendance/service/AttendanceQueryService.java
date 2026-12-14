package com.example.attendance.service;

import com.example.attendance.config.AppProperties;
import com.example.attendance.dto.AttendanceStatus;
import com.example.attendance.dto.view.AdminAttendancePage;
import com.example.attendance.dto.view.AdminAttendanceRow;
import com.example.attendance.dto.view.DailyRecordRow;
import com.example.attendance.dto.view.DepartmentOption;
import com.example.attendance.dto.view.DepartmentStatus;
import com.example.attendance.dto.view.DepartmentStatusRow;
import com.example.attendance.dto.view.MonthlyRecords;
import com.example.attendance.dto.view.MonthlySummary;
import com.example.attendance.dto.view.PageLink;
import com.example.attendance.dto.view.UserSummary;
import com.example.attendance.entity.Attendance;
import com.example.attendance.entity.BreakRecord;
import com.example.attendance.entity.Department;
import com.example.attendance.entity.Role;
import com.example.attendance.entity.User;
import com.example.attendance.exception.BusinessException;
import com.example.attendance.exception.ErrorCode;
import com.example.attendance.repository.AttendanceRepository;
import com.example.attendance.repository.BreakRecordRepository;
import com.example.attendance.repository.DepartmentRepository;
import com.example.attendance.repository.UserRepository;
import com.example.attendance.util.JstClock;
import com.example.attendance.util.NameRows;
import com.example.attendance.util.PhoneNumbers;
import com.example.attendance.util.TimeFormats;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 日別・月別の記録、部署内一覧、全社員一覧、月間集計（読み取り専用、C-08）。
 * 一覧は JOIN・IN でまとめて取得し、N+1 を避ける（NFR-02）。
 */
@Service
@Transactional(readOnly = true)
public class AttendanceQueryService {

    /** ユーザー名の並び順（大文字・小文字を区別しない）。 */
    static final Comparator<User> BY_USERNAME = Comparator
            .comparing((User u) -> u.getUsername().toLowerCase(java.util.Locale.ROOT))
            .thenComparing(User::getId);

    private final AttendanceRepository attendanceRepository;
    private final BreakRecordRepository breakRecordRepository;
    private final UserRepository userRepository;
    private final DepartmentRepository departmentRepository;
    private final WorkingTimeCalculator calculator;
    private final AlertService alertService;
    private final AppProperties properties;
    private final JstClock clock;

    public AttendanceQueryService(AttendanceRepository attendanceRepository, BreakRecordRepository breakRecordRepository,
                                  UserRepository userRepository, DepartmentRepository departmentRepository,
                                  WorkingTimeCalculator calculator, AlertService alertService,
                                  AppProperties properties, JstClock clock) {
        this.attendanceRepository = attendanceRepository;
        this.breakRecordRepository = breakRecordRepository;
        this.userRepository = userRepository;
        this.departmentRepository = departmentRepository;
        this.calculator = calculator;
        this.alertService = alertService;
        this.properties = properties;
        this.clock = clock;
    }

    /**
     * 当日の状態（API-06）。未退勤の勤務（前日以前を含む）があれば勤務中・休憩中、
     * 今日の勤怠が退勤済みなら退勤済、なければ未出勤。
     */
    public AttendanceStatus status(long userId) {
        LocalDate today = clock.today();
        Optional<Attendance> open = attendanceRepository.findFirstByUserIdAndClockOutAtIsNullOrderByWorkDateDesc(userId);
        if (open.isPresent()) {
            Attendance a = open.get();
            boolean onBreak = breakRecordRepository.findByAttendanceIdAndBreakEndAtIsNull(a.getId()).isPresent();
            boolean alert = a.isAlertVoicePending();
            return new AttendanceStatus(onBreak ? AttendanceStatus.BREAKING : AttendanceStatus.WORKING,
                    a.getWorkDate().toString(), TimeFormats.iso(a.getClockInAt()), null,
                    a.getWorkLocation().label(), alert, alert ? alertService.alertMessage() : null);
        }
        Optional<Attendance> todays = attendanceRepository.findByUserIdAndWorkDate(userId, today);
        if (todays.isPresent()) {
            Attendance a = todays.get();
            return new AttendanceStatus(AttendanceStatus.FINISHED, a.getWorkDate().toString(),
                    TimeFormats.iso(a.getClockInAt()), TimeFormats.iso(a.getClockOutAt()),
                    a.getWorkLocation().label(), false, null);
        }
        return new AttendanceStatus(AttendanceStatus.NOT_STARTED, null, null, null, null, false, null);
    }

    /** 利用者情報（R-05・U-01）。削除済み・存在しない場合は E-USR-006。 */
    public UserSummary userSummary(long userId) {
        User u = userRepository.findWithDepartmentByIdAndDeletedAtIsNull(userId)
                .orElseThrow(() -> new BusinessException(ErrorCode.USR_006));
        return toSummary(u);
    }

    /** 月別の記録と月間合計（API-13・API-18、FR-A-02）。 */
    public MonthlyRecords monthlyRecords(long userId, YearMonth month) {
        List<Attendance> attendances = attendanceRepository.findByUserIdAndWorkDateBetweenOrderByWorkDateAsc(
                userId, month.atDay(1), month.atEndOfMonth());
        Map<Long, List<BreakRecord>> breaks = loadBreaks(attendances.stream().map(Attendance::getId).toList());
        Instant now = clock.now();
        List<DailyRecordRow> rows = new ArrayList<>();
        long totalWork = 0;
        long totalBreak = 0;
        int days = 0;
        for (Attendance a : attendances) {
            List<BreakRecord> bs = breaks.getOrDefault(a.getId(), List.of());
            WorkingTimeCalculator.Result r = calculator.calculateRecords(a.getClockInAt(), a.getClockOutAt(), bs, now);
            rows.add(toDailyRow(a, bs, r));
            if (a.isFinished()) {
                totalWork += r.workMinutes();
                totalBreak += r.breakMinutes();
                days++;
            }
        }
        MonthlySummary summary = new MonthlySummary(TimeFormats.duration(totalWork), days,
                TimeFormats.duration(totalBreak), totalWork, totalBreak);
        return new MonthlyRecords(month, rows, summary);
    }

    /** 同一部署の指定日の勤怠状況（API-16、FR-G-05）。削除済みのユーザーは含めない。 */
    public DepartmentStatus departmentStatusForUser(long userId, LocalDate date) {
        User me = userRepository.findWithDepartmentByIdAndDeletedAtIsNull(userId)
                .orElseThrow(() -> new BusinessException(ErrorCode.AUTH_003));
        Department department = me.getDepartment();
        List<User> members = new ArrayList<>(userRepository.findActiveWithDepartmentByDepartmentId(department.getId()));
        members.sort(BY_USERNAME);
        Map<Long, Attendance> attendances = attendancesByUser(date, members.stream().map(User::getId).toList());
        Set<Long> onBreak = openBreakAttendanceIds(attendances.values());
        List<DepartmentStatusRow> rows = new ArrayList<>();
        for (User u : members) {
            Attendance a = attendances.get(u.getId());
            String stateKey = stateKey(a, onBreak);
            rows.add(new DepartmentStatusRow(
                    u.getUsername(),
                    a == null ? "—" : a.getWorkLocation().label(),
                    stateLabel(stateKey),
                    stateKey,
                    a == null ? "—" : TimeFormats.time(a.getClockInAt()),
                    a == null || a.getClockOutAt() == null ? "—" : TimeFormats.timeOnWorkDate(a.getClockOutAt(), a.getWorkDate()),
                    PhoneNumbers.display(u.getPhoneNumber()),
                    displayEmail(u.getEmail())));
        }
        return new DepartmentStatus(department.getName(), rows);
    }

    /**
     * 社員全員の指定日の勤怠（API-17、F-11）。部署・名前行で絞り込み、1ページ50名。
     *
     * @param departmentId  部署（null は全部署）
     * @param initial       名前行（null は全て）
     * @param page          ページ（1 始まり。範囲外は最初・最後に寄せる）
     * @param currentUserId 操作中の管理者（自分自身は削除できない）
     */
    public AdminAttendancePage adminList(LocalDate date, Long departmentId, String initial, int page, long currentUserId) {
        List<User> users = new ArrayList<>(departmentId == null
                ? userRepository.findAllActiveWithDepartment()
                : userRepository.findActiveWithDepartmentByDepartmentId(departmentId));
        users.sort(BY_USERNAME);

        Map<String, Long> rowCounts = new LinkedHashMap<>();
        NameRows.ROWS.forEach(r -> rowCounts.put(r, 0L));
        for (User u : users) {
            String row = NameRows.rowOf(u.getUsername());
            if (row != null) {
                rowCounts.merge(row, 1L, Long::sum);
            }
        }
        List<User> filtered = initial == null ? users
                : users.stream().filter(u -> initial.equals(NameRows.rowOf(u.getUsername()))).toList();

        int pageSize = properties.pageSize();
        long total = filtered.size();
        int totalPages = (int) Math.max(1, (total + pageSize - 1) / pageSize);
        int current = Math.min(Math.max(page, 1), totalPages);
        int fromIndex = (current - 1) * pageSize;
        int toIndex = (int) Math.min((long) fromIndex + pageSize, total);
        List<User> pageUsers = total == 0 ? List.of() : filtered.subList(fromIndex, toIndex);

        Map<Long, Attendance> attendances = attendancesByUser(date, pageUsers.stream().map(User::getId).toList());
        Map<Long, List<BreakRecord>> breaks = loadBreaks(attendances.values().stream().map(Attendance::getId).toList());
        Set<Long> onBreak = openBreakAttendanceIds(attendances.values());
        long adminCount = userRepository.countByRoleAndDeletedAtIsNull(Role.ROLE_ADMIN);
        Instant now = clock.now();

        List<AdminAttendanceRow> rows = new ArrayList<>();
        for (User u : pageUsers) {
            Attendance a = attendances.get(u.getId());
            String workTime = "—";
            String breakTime = "—";
            if (a != null) {
                WorkingTimeCalculator.Result r = calculator.calculateRecords(a.getClockInAt(), a.getClockOutAt(),
                        breaks.getOrDefault(a.getId(), List.of()), now);
                workTime = r.workMinutes() == null ? "勤務中" : TimeFormats.duration(r.workMinutes());
                breakTime = TimeFormats.duration(r.breakMinutes());
            }
            String blocked = null;
            if (u.getId() == currentUserId) {
                blocked = ErrorCode.USR_002.defaultMessage();
            } else if (u.isAdmin() && adminCount <= 1) {
                blocked = ErrorCode.USR_003.defaultMessage();
            }
            rows.add(new AdminAttendanceRow(
                    u.getId(), u.getUsername(), u.isAdmin(), u.getVersion(), u.getDepartment().getName(),
                    a == null ? "—" : a.getWorkLocation().label(),
                    displayEmail(u.getEmail()), PhoneNumbers.display(u.getPhoneNumber()),
                    workTime, breakTime, stateLabel(stateKey(a, onBreak)), blocked));
        }
        long from = total == 0 ? 0 : fromIndex + 1;
        return new AdminAttendancePage(rows, total, from, toIndex, current, totalPages,
                buildPageLinks(current, totalPages), rowCounts, users.size());
    }

    /** 部署の選択肢と所属人数。 */
    public List<DepartmentOption> departmentOptions() {
        Map<Long, Long> counts = new HashMap<>();
        for (Object[] row : userRepository.countActiveGroupByDepartment()) {
            counts.put((Long) row[0], (Long) row[1]);
        }
        List<DepartmentOption> options = new ArrayList<>();
        for (Department d : departmentRepository.findAllByOrderByIdAsc()) {
            long c = counts.getOrDefault(d.getId(), 0L);
            options.add(new DepartmentOption(d.getId(), d.getName(), c, c >= properties.departmentCapacity()));
        }
        return options;
    }

    public boolean departmentExists(Long departmentId) {
        return departmentId != null && departmentRepository.existsById(departmentId);
    }

    // ---- 内部処理 ----

    static List<PageLink> buildPageLinks(int page, int totalPages) {
        List<PageLink> links = new ArrayList<>();
        int last = 0;
        for (int p = 1; p <= totalPages; p++) {
            if (p == 1 || p == totalPages || Math.abs(p - page) <= 2) {
                if (last != 0 && p - last > 1) {
                    links.add(new PageLink(0, false, true));
                }
                links.add(new PageLink(p, p == page, false));
                last = p;
            }
        }
        return links;
    }

    private DailyRecordRow toDailyRow(Attendance a, List<BreakRecord> breaks, WorkingTimeCalculator.Result r) {
        LocalDate workDate = a.getWorkDate();
        List<String> starts = breaks.stream().map(b -> TimeFormats.timeOnWorkDate(b.getBreakStartAt(), workDate)).toList();
        List<String> ends = breaks.stream()
                .map(b -> b.getBreakEndAt() == null ? "休憩中" : TimeFormats.timeOnWorkDate(b.getBreakEndAt(), workDate))
                .toList();
        String breaksJson = breaks.stream()
                .map(b -> "{\"start\":\"" + TimeFormats.localInput(b.getBreakStartAt()) + "\",\"end\":"
                        + (b.getBreakEndAt() == null ? "null" : "\"" + TimeFormats.localInput(b.getBreakEndAt()) + "\"") + "}")
                .collect(Collectors.joining(",", "[", "]"));
        return new DailyRecordRow(
                a.getId(),
                a.getVersion(),
                workDate.toString(),
                TimeFormats.monthDay(workDate),
                a.getWorkLocation().label(),
                TimeFormats.timeOnWorkDate(a.getClockInAt(), workDate),
                a.getClockOutAt() == null ? "—" : TimeFormats.timeOnWorkDate(a.getClockOutAt(), workDate),
                starts,
                ends,
                r.workMinutes() == null ? "勤務中" : TimeFormats.duration(r.workMinutes()),
                TimeFormats.duration(r.breakMinutes()),
                a.isFinished(),
                TimeFormats.localInput(a.getClockInAt()),
                TimeFormats.localInput(a.getClockOutAt()),
                breaksJson);
    }

    private Map<Long, Attendance> attendancesByUser(LocalDate date, List<Long> userIds) {
        if (userIds.isEmpty()) {
            return Map.of();
        }
        return attendanceRepository.findByWorkDateAndUserIdIn(date, userIds).stream()
                .collect(Collectors.toMap(Attendance::getUserId, Function.identity(), (x, y) -> x));
    }

    private Map<Long, List<BreakRecord>> loadBreaks(Collection<Long> attendanceIds) {
        if (attendanceIds.isEmpty()) {
            return Map.of();
        }
        return breakRecordRepository.findByAttendanceIdInOrderByBreakStartAtAsc(attendanceIds).stream()
                .collect(Collectors.groupingBy(BreakRecord::getAttendanceId, LinkedHashMap::new, Collectors.toList()));
    }

    private Set<Long> openBreakAttendanceIds(Collection<Attendance> attendances) {
        List<Long> openIds = attendances.stream().filter(a -> !a.isFinished()).map(Attendance::getId).toList();
        Set<Long> result = new HashSet<>();
        if (openIds.isEmpty()) {
            return result;
        }
        for (BreakRecord b : breakRecordRepository.findByAttendanceIdInOrderByBreakStartAtAsc(openIds)) {
            if (b.isOpen()) {
                result.add(b.getAttendanceId());
            }
        }
        return result;
    }

    private static String stateKey(Attendance a, Set<Long> onBreak) {
        if (a == null) {
            return AttendanceStatus.NOT_STARTED;
        }
        if (a.isFinished()) {
            return AttendanceStatus.FINISHED;
        }
        return onBreak.contains(a.getId()) ? AttendanceStatus.BREAKING : AttendanceStatus.WORKING;
    }

    private static String stateLabel(String stateKey) {
        return new AttendanceStatus(stateKey, null, null, null, null, false, null).stateLabel();
    }

    static String displayEmail(String email) {
        return email == null || email.isBlank() ? "未登録" : email;
    }

    static UserSummary toSummary(User u) {
        return new UserSummary(u.getId(), u.getUsername(),
                PhoneNumbers.display(u.getPhoneNumber()), displayEmail(u.getEmail()),
                u.getPhoneNumber(), u.getEmail(),
                u.getDepartment().getId(), u.getDepartment().getName(),
                u.getRole().name(), u.getRole().label(), u.isAdmin(), u.getVersion());
    }
}
