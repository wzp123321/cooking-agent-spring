package com.cooking.agent.tools.dto;

import java.util.List;

/**
 * check_food_safety 工具返回结果
 */
public record SafetyResult(
        boolean found,
        String ingredient,
        List<SafetyEntry> safetyEntries,
        List<AntagonisticWarning> antagonisticWarnings,
        String generalStorage,
        String tip,
        String generalAdvice
) {
    public record SafetyEntry(
            String riskLevel,
            String title,
            String description,
            String symptoms,
            String prevention,
            String storage,
            String shelfLife,
            List<String> crowd
    ) {}

    public record AntagonisticWarning(
            String pair,
            String reason,
            String level
    ) {}

    public static SafetyResult notFound(String ingredient, String generalStorage, String tip) {
        return new SafetyResult(false, ingredient, null, null,
                generalStorage, tip, null);
    }

    public static SafetyResult found(String ingredient,
                                     List<SafetyEntry> entries,
                                     List<AntagonisticWarning> conflicts,
                                     String generalStorage) {
        return new SafetyResult(true, ingredient, entries, conflicts,
                generalStorage, null, null);
    }
}
