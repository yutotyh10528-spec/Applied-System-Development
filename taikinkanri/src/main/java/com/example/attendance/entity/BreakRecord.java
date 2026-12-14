package com.example.attendance.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;

/** 休憩（break_records）。1つの勤怠に複数回。未終了（break_end_at IS NULL）は DB で1件までに制限。 */
@Entity
@Table(name = "break_records")
public class BreakRecord {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "break_id")
    private Long id;

    @Column(name = "attendance_id", nullable = false)
    private Long attendanceId;

    @Column(name = "break_start_at", nullable = false)
    private Instant breakStartAt;

    @Column(name = "break_end_at")
    private Instant breakEndAt;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected BreakRecord() {
    }

    public BreakRecord(Long attendanceId, Instant breakStartAt, Instant breakEndAt, Instant now) {
        this.attendanceId = attendanceId;
        this.breakStartAt = breakStartAt;
        this.breakEndAt = breakEndAt;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public void end(Instant now) {
        this.breakEndAt = now;
        this.updatedAt = now;
    }

    public boolean isOpen() {
        return breakEndAt == null;
    }

    public Long getId() {
        return id;
    }

    public Long getAttendanceId() {
        return attendanceId;
    }

    public Instant getBreakStartAt() {
        return breakStartAt;
    }

    public Instant getBreakEndAt() {
        return breakEndAt;
    }

    public Long getVersion() {
        return version;
    }
}
