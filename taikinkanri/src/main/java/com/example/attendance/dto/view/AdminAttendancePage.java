package com.example.attendance.dto.view;

import java.util.List;
import java.util.Map;

/**
 * 社員全員勤怠管理表（SCR-009）の1ページ分。
 *
 * @param total      絞り込み後の該当人数（SA-08）
 * @param from       表示の先頭（1 始まり。0名のときは 0）
 * @param to         表示の末尾
 * @param rowCounts  名前行ごとの人数（SA-03 の「あ(52)」）。部署の絞り込みを反映する
 * @param allCount   名前行「全て」の人数
 */
public record AdminAttendancePage(
        List<AdminAttendanceRow> rows,
        long total,
        long from,
        long to,
        int page,
        int totalPages,
        List<PageLink> pageLinks,
        Map<String, Long> rowCounts,
        long allCount) {

    public boolean hasPrev() {
        return page > 1;
    }

    public boolean hasNext() {
        return page < totalPages;
    }
}
