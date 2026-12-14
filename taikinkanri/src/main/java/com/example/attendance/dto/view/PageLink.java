package com.example.attendance.dto.view;

/**
 * ページ送り（SA-07）のページ番号。gap は「…」。
 */
public record PageLink(int page, boolean current, boolean gap) {
}
