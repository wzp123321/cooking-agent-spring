package com.cooking.agent.llm;

import com.cooking.agent.tools.*;
import org.springframework.ai.support.ToolCallbacks;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

/**
 * Spring AI Tool 注册
 *
 * 将 8 个 @Tool 组件聚合成 ToolCallback[] 列表，
 * 供 ChatClient / Graph 节点使用。
 */
@Configuration
public class ToolRegistrationConfig {

    @Bean
    public List<ToolCallback> cookingToolCallbacks(
            SearchRecipeTool searchRecipeTool,
            CalculateNutritionTool calculateNutritionTool,
            CheckFoodSafetyTool checkFoodSafetyTool,
            ExplainTechniqueTool explainTechniqueTool,
            SuggestDishesTool suggestDishesTool,
            SuggestSubstituteTool suggestSubstituteTool,
            FilterByDietTool filterByDietTool,
            SearchKnowledgeTool searchKnowledgeTool,
            AskUserChoiceTool askUserChoiceTool) {
        return List.of(ToolCallbacks.from(
                searchRecipeTool,
                calculateNutritionTool,
                checkFoodSafetyTool,
                explainTechniqueTool,
                suggestDishesTool,
                suggestSubstituteTool,
                filterByDietTool,
                searchKnowledgeTool,
                askUserChoiceTool
        ));
    }
}
