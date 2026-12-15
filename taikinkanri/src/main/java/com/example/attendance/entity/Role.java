package com.example.attendance.entity;

/** 権限（ROLE_USER / ROLE_ADMIN）。DB の CHECK 制約と一致させる。 */
public enum Role {
    ROLE_USER("一般ユーザー"),
    ROLE_ADMIN("管理者");

    private final String label;

    Role(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    /** 画面から受け取った値（ROLE_USER / ROLE_ADMIN）。該当しなければ null。 */
    public static Role fromName(String name) {
        if (name == null) {
            return null;
        }
        for (Role r : values()) {
            if (r.name().equals(name.trim())) {
                return r;
            }
        }
        return null;
    }
}
