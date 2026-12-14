package com.example.attendance.repository;

import com.example.attendance.entity.AttendanceChangeLog;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

/** attendance_change_logs の保存と検索。 */
public interface AttendanceChangeLogRepository extends JpaRepository<AttendanceChangeLog, Long> {

    List<AttendanceChangeLog> findByAttendanceIdOrderByChangedAtDesc(Long attendanceId);
}
