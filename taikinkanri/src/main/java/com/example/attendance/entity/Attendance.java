package com.example.attendance.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.time.LocalDate;
import org.hibernate.annotations.DynamicUpdate;

/**
 * 勤怠（attendances）。1ユーザー1勤務日に1件。夜勤も出勤日を勤務日とする。
 * <p>音声通知のフラグは定期処理が一括 UPDATE で更新するため、変更した列だけを UPDATE する。
 * 打刻・管理者の編集では version が増え、同時編集を検出できる（E-ATT-006）。</p>
 */
@Entity
@Table(name = "attendances")
@DynamicUpdate
public class Attendance {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "attendance_id")
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "work_date", nullable = false)
    private LocalDate workDate;

    @Column(name = "clock_in_at", nullable = false)
    private Instant clockInAt;

    @Column(name = "clock_out_at")
    private Instant clockOutAt;

    @Column(name = "work_location", nullable = false, length = 10)
    private WorkLocation workLocation;

    @Column(name = "alert_voice_last_at")
    private Instant alertVoiceLastAt;

    @Column(name = "alert_voice_pending", nullable = false)
    private boolean alertVoicePending;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Attendance() {
    }

    public Attendance(Long userId, LocalDate workDate, Instant clockInAt, WorkLocation workLocation) {
        this.userId = userId;
        this.workDate = workDate;
        this.clockInAt = clockInAt;
        this.workLocation = workLocation;
        this.alertVoicePending = false;
        this.createdAt = clockInAt;
        this.updatedAt = clockInAt;
    }

    public void clockOut(Instant now) {
        this.clockOutAt = now;
        this.alertVoicePending = false;
        this.updatedAt = now;
    }

    public void changeLocation(WorkLocation location, Instant now) {
        this.workLocation = location;
        this.updatedAt = now;
    }

    /** 休憩の記録など、子の変更でも版を進める。 */
    public void touch(Instant now) {
        this.updatedAt = now;
    }

    /** 管理者による修正（出勤・退勤・勤務地）。 */
    public void updateByAdmin(Instant clockInAt, Instant clockOutAt, WorkLocation location, Instant now) {
        this.clockInAt = clockInAt;
        this.clockOutAt = clockOutAt;
        this.workLocation = location;
        if (clockOutAt != null) {
            this.alertVoicePending = false;
        }
        this.updatedAt = now;
    }

    public boolean isFinished() {
        return clockOutAt != null;
    }

    public Long getId() {
        return id;
    }

    public Long getUserId() {
        return userId;
    }

    public LocalDate getWorkDate() {
        return workDate;
    }

    public Instant getClockInAt() {
        return clockInAt;
    }

    public Instant getClockOutAt() {
        return clockOutAt;
    }

    public WorkLocation getWorkLocation() {
        return workLocation;
    }

    public Instant getAlertVoiceLastAt() {
        return alertVoiceLastAt;
    }

    public boolean isAlertVoicePending() {
        return alertVoicePending;
    }

    public Long getVersion() {
        return version;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
