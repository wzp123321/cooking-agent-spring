package com.cooking.agent.tools.dto;

import java.util.List;

/**
 * suggest_dishes 工具返回结果
 */
public record SuggestDishesResult(
        List<String> availableIngredients,
        String message,
        Integer matchCount,
        List<Recommendation> recommendations,
        List<QuickSuggestion> quickSuggestions,
        String tip
) {
    public record Recommendation(
            Integer rank,
            String name,
            String matchLevel,
            List<String> coreMatch,
            List<String> coreMissing,
            List<String> optionalAvailable,
            List<String> optionalMissing,
            String difficulty,
            List<String> tags,
            String portionHint,
            String mealHint
    ) {}

    public record QuickSuggestion(
            String name,
            String reason
    ) {}
}
