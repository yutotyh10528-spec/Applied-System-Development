package com.example.attendance.dto.view;

import java.util.List;

/** 部署内勤怠状況一覧（SCR-007）。 */
public record DepartmentStatus(String departmentName, List<DepartmentStatusRow> rows) {
}
