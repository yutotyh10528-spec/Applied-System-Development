package com.example.attendance.repository;

import com.example.attendance.entity.BreakRecord;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/** break_records の検索（勤怠ごと、未終了の休憩）。 */
public interface BreakRecordRepository extends JpaRepository<BreakRecord, Long> {

    List<BreakRecord> findByAttendanceIdOrderByBreakStartAtAsc(Long attendanceId);

    List<BreakRecord> findByAttendanceIdInOrderByBreakStartAtAsc(Collection<Long> attendanceIds);

    Optional<BreakRecord> findByAttendanceIdAndBreakEndAtIsNull(Long attendanceId);
}
