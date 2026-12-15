package com.example.attendance.repository;

import com.example.attendance.entity.Attendance;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** attendances の検索（ユーザー×勤務日、未退勤、期間、部署・全社）。 */
public interface AttendanceRepository extends JpaRepository<Attendance, Long> {

    Optional<Attendance> findByUserIdAndWorkDate(Long userId, LocalDate workDate);

    /** 未退勤の勤務（前日以前も含む）。通常は0件か1件。 */
    Optional<Attendance> findFirstByUserIdAndClockOutAtIsNullOrderByWorkDateDesc(Long userId);

    /** 指定日より前の未退勤の勤務があるか（E-ATT-002 の判定）。 */
    boolean existsByUserIdAndClockOutAtIsNullAndWorkDateBefore(Long userId, LocalDate date);

    /** 未退勤の勤務を行ロックして取得する（退勤・休憩、C-02・C-03）。 */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from Attendance a where a.userId = :userId and a.clockOutAt is null order by a.workDate desc")
    List<Attendance> findOpenForUpdate(@Param("userId") Long userId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from Attendance a where a.userId = :userId and a.workDate = :workDate")
    Optional<Attendance> findByUserIdAndWorkDateForUpdate(@Param("userId") Long userId, @Param("workDate") LocalDate workDate);

    List<Attendance> findByUserIdAndWorkDateBetweenOrderByWorkDateAsc(Long userId, LocalDate from, LocalDate to);

    List<Attendance> findByWorkDateAndUserIdIn(LocalDate workDate, Collection<Long> userIds);

    /**
     * 退勤アラートの対象（B-02）: 未退勤で、勤務日が limit より前。利用者は削除されていないこと。
     * limit は「基準時刻を過ぎていれば明日、まだなら今日」を渡す。
     */
    @Query("select a.id from Attendance a where a.clockOutAt is null and a.workDate < :limit "
            + "and a.userId in (select u.id from User u where u.deletedAt is null)")
    List<Long> findAlertTargetIds(@Param("limit") LocalDate limit);

    /**
     * 音声通知の待ちフラグを立てる（B-03）。前回から再通知間隔が経っていない勤務は変更しない（冪等、C-07）。
     * 定期処理の更新で版（version）は進めない（管理者の編集を妨げない）。
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update Attendance a set a.alertVoicePending = true, a.alertVoiceLastAt = :now "
            + "where a.id = :id and a.clockOutAt is null "
            + "and (a.alertVoiceLastAt is null or a.alertVoiceLastAt <= :threshold)")
    int flagAlert(@Param("id") Long id, @Param("now") Instant now, @Param("threshold") Instant threshold);

    /** 音声通知の確認（API-12）。待ちフラグを解除する。 */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update Attendance a set a.alertVoicePending = false where a.userId = :userId and a.alertVoicePending = true")
    int acknowledgeAlerts(@Param("userId") Long userId);
}
