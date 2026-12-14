package com.example.attendance.dto.view;

/**
 * 部署の選択肢（SCR-009 SA-02、SCR-011 N-05、SCR-012 UE-02）。
 *
 * @param count 所属している有効な人数
 * @param full  登録人数の上限に達しているか
 */
public record DepartmentOption(Long id, String name, long count, boolean full) {
}
