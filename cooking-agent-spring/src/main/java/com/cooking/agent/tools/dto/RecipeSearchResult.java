package com.cooking.agent.tools.dto;

import java.util.List;

/**
 * search_recipe 工具返回结果
 */
public record RecipeSearchResult(
        boolean found,
        String message,
        Integer count,
        List<Recipe> recipes,
        Boolean moreAvailable,
        List<String> suggestions,
        String tip
) {
    public record Recipe(
            String name,
            List<String> alias,
            String difficulty,
            String prepTime,
            String cookTime,
            String servings,
            List<String> ingredients,
            List<String> seasonings,
            List<String> steps,
            List<String> tips,
            List<String> tags
    ) {}

    public static RecipeSearchResult notFound(String keyword, List<String> suggestions, String tip) {
        return new RecipeSearchResult(false,
                "抱歉，数据库中暂未收录\"" + keyword + "\"的菜谱。",
                0, null, null, suggestions, tip);
    }

    public static RecipeSearchResult found(List<Recipe> recipes) {
        return new RecipeSearchResult(true, null, recipes.size(), recipes,
                recipes.size() > 1, null, null);
    }
}
