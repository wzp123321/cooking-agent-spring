package com.cooking.agent.tools.dto;

import java.util.List;

/**
 * explain_technique 工具返回结果
 */
public record TechniqueResult(
        boolean found,
        String technique,
        String category,
        String principle,
        List<String> keyPoints,
        List<String> commonMistakes,
        List<String> suitableFor,
        String temperature,
        String ingredientHint,
        List<String> suggestions,
        String tip
) {
    public static TechniqueResult found(String name, String category, String principle,
                                        List<String> keyPoints, List<String> commonMistakes,
                                        List<String> suitableFor, String temperature,
                                        String ingredientHint) {
        return new TechniqueResult(true, name, category, principle,
                keyPoints, commonMistakes, suitableFor, temperature, ingredientHint,
                null, null);
    }

    public static TechniqueResult notFound(String technique, List<String> suggestions, String tip) {
        return new TechniqueResult(false, technique, null, null,
                null, null, null, null, null, suggestions, tip);
    }
}
