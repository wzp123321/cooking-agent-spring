package com.cooking.agent.tools.dto;

import java.util.List;

/**
 * calculate_nutrition 工具返回结果
 */
public record NutritionResult(
        Total total,
        PerPerson perPerson,
        List<Breakdown> breakdown,
        List<String> unmatchedIngredients,
        Advice advice,
        String purpose
) {
    public record Total(
            Integer calories,
            Double protein,
            Double fat,
            Double carbs,
            Double fiber
    ) {}

    public record PerPerson(
            Integer calories,
            Double protein,
            Double fat,
            Double carbs,
            Double fiber
    ) {}

    public record Breakdown(
            String name,
            Double grams,
            Integer calories,
            Double protein,
            Double fat,
            Double carbs
    ) {}

    public record Advice(
            String calories,
            String protein,
            String fat,
            String carbs,
            String tip
    ) {}
}
