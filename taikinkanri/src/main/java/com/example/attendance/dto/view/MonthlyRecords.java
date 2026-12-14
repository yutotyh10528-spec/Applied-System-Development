package com.example.attendance.dto.view;

import java.time.YearMonth;
import java.util.List;

/** 月別の記録（日別の表と月間合計）。 */
public record MonthlyRecords(YearMonth month, List<DailyRecordRow> rows, MonthlySummary summary) {
}
