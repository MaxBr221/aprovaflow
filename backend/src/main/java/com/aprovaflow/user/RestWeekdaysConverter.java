package com.aprovaflow.user;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;
import java.time.DayOfWeek;
import java.util.EnumSet;
import java.util.Set;
import java.util.stream.Collectors;

@Converter
public class RestWeekdaysConverter implements AttributeConverter<Set<DayOfWeek>, String> {

    @Override
    public String convertToDatabaseColumn(Set<DayOfWeek> attribute) {
        if (attribute == null || attribute.isEmpty()) {
            return null;
        }
        EnumSet<DayOfWeek> sorted = EnumSet.copyOf(attribute);
        return sorted.stream()
                .map(DayOfWeek::name)
                .collect(Collectors.joining(","));
    }

    @Override
    public Set<DayOfWeek> convertToEntityAttribute(String dbData) {
        EnumSet<DayOfWeek> result = EnumSet.noneOf(DayOfWeek.class);
        if (dbData == null || dbData.isBlank()) {
            return result;
        }
        for (String token : dbData.split(",")) {
            String normalized = token.trim();
            if (!normalized.isEmpty()) {
                result.add(DayOfWeek.valueOf(normalized));
            }
        }
        return result;
    }
}
