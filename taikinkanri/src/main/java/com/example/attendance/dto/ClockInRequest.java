package com.example.attendance.dto;

import jakarta.validation.constraints.NotBlank;

/** 出勤打刻（API-07）の入力。勤務地の4値の照合はサービスで行う（E-VAL-002）。 */
public record ClockInRequest(
        @NotBlank(message = "勤務地を選択してください") String workLocation) {
}
