package com.example.attendance.entity;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

/** 勤務地を DB では表示名（本社 など）で保存する。 */
@Converter(autoApply = true)
public class WorkLocationConverter implements AttributeConverter<WorkLocation, String> {

    @Override
    public String convertToDatabaseColumn(WorkLocation attribute) {
        return attribute == null ? null : attribute.label();
    }

    @Override
    public WorkLocation convertToEntityAttribute(String dbData) {
        if (dbData == null) {
            return null;
        }
        return WorkLocation.fromLabel(dbData)
                .orElseThrow(() -> new IllegalStateException("未知の勤務地: " + dbData));
    }
}
