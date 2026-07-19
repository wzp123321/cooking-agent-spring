package com.cooking.agent.tools;

import com.cooking.agent.TestChatModelConfig;
import com.cooking.agent.tools.dto.DietFilterResult;
import com.cooking.agent.tools.dto.KnowledgeSearchResult;
import com.cooking.agent.tools.dto.NutritionResult;
import com.cooking.agent.tools.dto.RecipeSearchResult;
import com.cooking.agent.tools.dto.SafetyResult;
import com.cooking.agent.tools.dto.SuggestDishesResult;
import com.cooking.agent.tools.dto.SubstituteResult;
import com.cooking.agent.tools.dto.TechniqueResult;
import org.junit.jupiter.api.Test;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 验证 8 个 @Tool 组件正确加载、注解识别、方法可调用。
 */
@SpringBootTest
@ActiveProfiles("test")
@Import(TestChatModelConfig.class)
class ToolsLoadingTest {

    @Autowired private ApplicationContext ctx;
    @Autowired private SearchRecipeTool searchRecipeTool;
    @Autowired private CalculateNutritionTool calculateNutritionTool;
    @Autowired private CheckFoodSafetyTool checkFoodSafetyTool;
    @Autowired private ExplainTechniqueTool explainTechniqueTool;
    @Autowired private SuggestDishesTool suggestDishesTool;
    @Autowired private SuggestSubstituteTool suggestSubstituteTool;
    @Autowired private FilterByDietTool filterByDietTool;
    @Autowired private SearchKnowledgeTool searchKnowledgeTool;

    @Test
    void allEightToolsAreRegisteredAsSpringBeans() {
        String[] beans = {
                "searchRecipeTool", "calculateNutritionTool", "checkFoodSafetyTool",
                "explainTechniqueTool", "suggestDishesTool", "suggestSubstituteTool",
                "filterByDietTool", "searchKnowledgeTool"
        };
        for (String name : beans) {
            assertTrue(ctx.containsBean(name), "Bean 缺失: " + name);
        }
    }

    @Test
    void everyToolClassHasExactlyOneToolAnnotatedMethod() {
        List<Class<?>> toolClasses = Arrays.asList(
                SearchRecipeTool.class, CalculateNutritionTool.class, CheckFoodSafetyTool.class,
                ExplainTechniqueTool.class, SuggestDishesTool.class, SuggestSubstituteTool.class,
                FilterByDietTool.class, SearchKnowledgeTool.class);
        for (Class<?> c : toolClasses) {
            long count = Arrays.stream(c.getDeclaredMethods())
                    .filter(m -> m.isAnnotationPresent(Tool.class))
                    .count();
            assertEquals(1, count, c.getSimpleName() + " 应有且仅有 1 个 @Tool 方法，实际 " + count);
        }
    }

    @Test
    void toolNamesMatchContract() throws Exception {
        assertEquals("search_recipe", SearchRecipeTool.TOOL_NAME);
        assertEquals("calculate_nutrition", CalculateNutritionTool.TOOL_NAME);
        assertEquals("check_food_safety", CheckFoodSafetyTool.TOOL_NAME);
        assertEquals("explain_technique", ExplainTechniqueTool.TOOL_NAME);
        assertEquals("suggest_dishes", SuggestDishesTool.TOOL_NAME);
        assertEquals("suggest_substitute", SuggestSubstituteTool.TOOL_NAME);
        assertEquals("filter_by_diet", FilterByDietTool.TOOL_NAME);
        assertEquals("search_knowledge", SearchKnowledgeTool.TOOL_NAME);
    }

    // ── 端到端方法调用冒烟测试 ──────────────────────────────

    @Test
    void searchRecipeReturnsMatchedRecipe() {
        RecipeSearchResult r = searchRecipeTool.searchRecipe("红烧肉", null);
        assertTrue(r.found());
        assertNotNull(r.recipes());
        assertFalse(r.recipes().isEmpty());
        assertEquals("红烧肉", r.recipes().get(0).name());
    }

    @Test
    void searchRecipeReturnsNotFoundForUnknownDish() {
        RecipeSearchResult r = searchRecipeTool.searchRecipe("外星料理", null);
        assertFalse(r.found());
        assertNotNull(r.suggestions());
    }

    @Test
    void calculateNutritionAggregatesTotalCalories() {
        NutritionResult r = calculateNutritionTool.calculateNutrition(
                List.of("鸡胸肉 200g", "西兰花 100g", "橄榄油 10g"),
                1, "增肌");
        assertNotNull(r.total());
        assertTrue(r.total().calories() > 0);
        assertNotNull(r.advice());
        assertEquals("增肌", r.purpose());
    }

    @Test
    void checkFoodSafetyFlagsDangerousIngredient() {
        SafetyResult r = checkFoodSafetyTool.checkFoodSafety("四季豆", null);
        assertTrue(r.found());
        assertEquals("危险", r.safetyEntries().get(0).riskLevel());
    }

    @Test
    void explainTechniqueReturnsPrinciple() {
        TechniqueResult r = explainTechniqueTool.explainTechnique("红烧", "五花肉");
        assertTrue(r.found());
        assertEquals("红烧", r.technique());
        assertNotNull(r.ingredientHint());
    }

    @Test
    void suggestDishesRecommendsByAvailableIngredients() {
        SuggestDishesResult r = suggestDishesTool.suggestDishes(
                List.of("番茄", "鸡蛋", "葱"), "午餐", null, "简单", 2);
        assertTrue(r.matchCount() > 0);
        assertNotNull(r.recommendations());
    }

    @Test
    void suggestSubstituteProvidesAlternatives() {
        SubstituteResult r = suggestSubstituteTool.suggestSubstitute("料酒", "没有");
        assertEquals("料酒", r.ingredient());
        assertNotNull(r.substitutes());
        assertFalse(r.substitutes().isEmpty());
    }

    @Test
    void filterByDietReturnsKetoRules() {
        DietFilterResult r = filterByDietTool.filterByDiet("生酮", "红烧肉");
        assertEquals("生酮", r.dietType());
        assertNotNull(r.forbidden());
        assertFalse(r.forbidden().isEmpty());
        assertNotNull(r.adaptationGuide());
        assertTrue(r.adaptationGuide().contains("红烧肉"));
    }

    @Test
    void searchKnowledgeReturnsHits() {
        KnowledgeSearchResult r = searchKnowledgeTool.searchKnowledge("红烧肉", "recipe");
        assertNotNull(r.results());
        assertTrue(r.totalResults() > 0);
    }
}
