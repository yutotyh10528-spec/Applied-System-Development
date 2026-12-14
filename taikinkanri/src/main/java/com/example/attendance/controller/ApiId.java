package com.example.attendance.controller;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 操作ID（API-xx・SCR-xxx）。ログの「操作ID」に使う（詳細設計 7.2）。
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface ApiId {
    String value();
}
