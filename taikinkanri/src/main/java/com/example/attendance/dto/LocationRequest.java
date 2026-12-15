package com.example.attendance.dto;

import jakarta.validation.constraints.NotBlank;

/** 勤務地の変更（API-11）の入力。 */
public record LocationRequest(
        @NotBlank(message = "勤務地を選択してください") String workLocation) {
}
