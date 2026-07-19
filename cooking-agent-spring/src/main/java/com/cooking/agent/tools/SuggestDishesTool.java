package com.cooking.agent.tools;

import com.cooking.agent.tools.dto.SuggestDishesResult;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * suggest_dishes — 食材推荐菜品工具
 *
 * 对应原 cooking-agent/src/tools/suggest.ts
 */
@Component
public class SuggestDishesTool {

    public static final String TOOL_NAME = "suggest_dishes";

    @Tool(name = TOOL_NAME,
            description = "当用户说\"我冰箱里有XX、XX\"、\"有什么推荐\"、\"只有XX食材能做什么\"时使用。也适用于用户犹豫不知道做什么菜时的推荐场景。")
    public SuggestDishesResult suggestDishes(
            @ToolParam(description = "用户手头拥有的食材列表，如：[\"鸡蛋\", \"番茄\", \"土豆\"]") List<String> availableIngredients,
            @ToolParam(required = false, description = "餐次类型：早餐/午餐/晚餐/宵夜（可选）") String mealType,
            @ToolParam(required = false, description = "偏好的菜系，如：川菜、粤菜、家常（可选）") String cuisineStyle,
            @ToolParam(required = false, description = "用户期望的烹饪难度：简单/中等/困难（可选）") String cookingLevel,
            @ToolParam(required = false, description = "用餐人数（可选，影响份量建议）") Integer peopleCount
    ) {
        long start = System.currentTimeMillis();
        int ppl = peopleCount == null || peopleCount < 1 ? 2 : peopleCount;

        // 1) 标准化食材名
        List<String> normalized = new ArrayList<>();
        for (String ing : availableIngredients) {
            if (ing == null) continue;
            normalized.addAll(normalize(ing.trim()));
        }

        // 2) 评分
        List<Scored> scored = new ArrayList<>();
        for (DishEntry dish : DISH_DB) {
            int score = 0;
            List<String> matched = new ArrayList<>();
            List<String> missing = new ArrayList<>();

            for (String core : dish.coreIngredients()) {
                boolean found = normalized.stream().anyMatch(ai -> core.contains(ai) || ai.contains(core));
                if (found) { score += 10; matched.add(core); }
                else { score -= 5; missing.add(core); }
            }
            for (String opt : dish.optionalIngredients()) {
                if (normalized.stream().anyMatch(ai -> opt.contains(ai) || ai.contains(opt))) {
                    score += 2;
                }
            }
            if (cookingLevel != null && !cookingLevel.isBlank() && !dish.difficulty().equals(cookingLevel)) {
                score -= 20;
            }
            if (cuisineStyle != null && !cuisineStyle.isBlank() && dish.cuisine() != null
                    && !dish.cuisine().contains(cuisineStyle)) {
                score -= 5;
            }
            String mealHint = "";
            if ("早餐".equals(mealType) && dish.tags().contains("早餐")) {
                score += 5;
                mealHint = "适合早餐";
            }
            scored.add(new Scored(dish, score, matched, missing, mealHint));
        }
        scored.sort((a, b) -> Integer.compare(b.score, a.score));

        List<Scored> top = new ArrayList<>();
        for (Scored s : scored) {
            if (s.score > 0 && top.size() < 5) top.add(s);
        }

        if (top.isEmpty()) {
            List<SuggestDishesResult.QuickSuggestion> quick = new ArrayList<>();
            for (int i = 0; i < Math.min(3, scored.size()); i++) {
                Scored s = scored.get(i);
                quick.add(new SuggestDishesResult.QuickSuggestion(s.dish.name(),
                        "需要：" + String.join("、", s.dish.coreIngredients())));
            }
            return new SuggestDishesResult(availableIngredients,
                    "根据您提供的食材 " + String.join("、", availableIngredients) + "，数据库暂未找到匹配菜谱",
                    0, null, quick, "建议补充一些基础调料（盐、酱油、葱姜蒜）");
        }

        List<SuggestDishesResult.Recommendation> recs = new ArrayList<>();
        for (int i = 0; i < top.size(); i++) {
            Scored d = top.get(i);
            String level;
            if (d.score >= 15 && d.missing.isEmpty()) level = "完美匹配";
            else if (d.score >= 8) level = "高度推荐";
            else level = "可以考虑";

            List<String> optAvail = new ArrayList<>();
            List<String> optMiss = new ArrayList<>();
            for (String opt : d.dish.optionalIngredients()) {
                boolean f = normalized.stream().anyMatch(ai -> opt.contains(ai) || ai.contains(opt));
                if (f) optAvail.add(opt); else optMiss.add(opt);
            }

            recs.add(new SuggestDishesResult.Recommendation(
                    i + 1, d.dish.name(), level, d.matched, d.missing, optAvail, optMiss,
                    d.dish.difficulty(), d.dish.tags(),
                    ppl > 1 ? "约" + ppl + "人份" : "1-2人份",
                    d.mealHint.isEmpty() ? (d.dish.tags().contains("快手") ? "操作简单" : "") : d.mealHint
            ));
        }

        String tip = top.get(0) != null && top.get(0).missing.isEmpty()
                ? "最佳推荐\"" + top.get(0).dish.name() + "\"，您已有全部核心食材！"
                : "建议补充一些基础调料（盐、酱油、葱姜蒜）";

        return new SuggestDishesResult(availableIngredients, null, top.size(), recs, null, tip);
    }

    // ── 内部数据模型 ───────────────────────────────────────

    private record DishEntry(
            String name,
            List<String> alias,
            List<String> coreIngredients,
            List<String> optionalIngredients,
            List<String> tags,
            String difficulty,
            String cuisine
    ) {}

    private record Scored(DishEntry dish, int score, List<String> matched, List<String> missing, String mealHint) {}

    // ── 食材别名映射 ───────────────────────────────────────

    private static final Map<String, List<String>> INGREDIENT_ALIAS = new LinkedHashMap<>();
    static {
        INGREDIENT_ALIAS.put("番茄", Arrays.asList("西红柿", "小番茄"));
        INGREDIENT_ALIAS.put("土豆", Arrays.asList("马铃薯", "洋芋"));
        INGREDIENT_ALIAS.put("鸡胸", Arrays.asList("鸡胸肉", "鸡大胸"));
        INGREDIENT_ALIAS.put("鸡腿", Arrays.asList("鸡腿肉", "鸡小腿"));
        INGREDIENT_ALIAS.put("黄瓜", Arrays.asList("青瓜"));
        INGREDIENT_ALIAS.put("大葱", Arrays.asList("葱", "小葱", "香葱", "葱段"));
        INGREDIENT_ALIAS.put("胡萝卜", Arrays.asList("红萝卜"));
        INGREDIENT_ALIAS.put("白菜", Arrays.asList("大白菜", "小白菜"));
        INGREDIENT_ALIAS.put("生抽", Arrays.asList("酱油"));
        INGREDIENT_ALIAS.put("老抽", Arrays.asList("红烧酱油"));
        INGREDIENT_ALIAS.put("糖", Arrays.asList("白糖", "冰糖", "砂糖"));
        INGREDIENT_ALIAS.put("蒜", Arrays.asList("大蒜", "蒜头", "蒜末"));
    }

    private List<String> normalize(String name) {
        List<String> result = new ArrayList<>();
        result.add(name);
        for (Map.Entry<String, List<String>> e : INGREDIENT_ALIAS.entrySet()) {
            if (e.getValue().stream().anyMatch(a -> name.contains(a) || a.contains(name))) {
                result.add(e.getKey());
            }
        }
        return result;
    }

    // ── 菜品数据库 ─────────────────────────────────────────

    private static final List<DishEntry> DISH_DB = List.of(
            new DishEntry("番茄炒蛋", List.of("西红柿炒鸡蛋"),
                    List.of("番茄", "鸡蛋"), List.of("大葱", "糖", "盐"),
                    List.of("家常", "快手", "下饭", "素菜"), "简单", null),
            new DishEntry("蛋炒饭", List.of("蛋炒米"),
                    List.of("米饭", "鸡蛋"), List.of("大葱", "火腿", "胡萝卜", "盐"),
                    List.of("家常", "快手", "主食"), "简单", null),
            new DishEntry("酸辣土豆丝", null,
                    List.of("土豆"), List.of("干辣椒", "花椒", "大葱", "白醋", "盐"),
                    List.of("川菜", "家常", "素菜", "下饭"), "简单", "川菜"),
            new DishEntry("蒜蓉西兰花", null,
                    List.of("西兰花"), List.of("蒜", "盐", "蚝油"),
                    List.of("素菜", "健康", "快手"), "简单", null),
            new DishEntry("黄瓜拌凉粉", null,
                    List.of("黄瓜"), List.of("蒜", "醋", "盐", "香油", "辣椒油"),
                    List.of("凉菜", "夏天", "开胃"), "简单", null),
            new DishEntry("可乐鸡翅", null,
                    List.of("鸡翅"), List.of("可乐", "姜", "盐", "生抽"),
                    List.of("家常", "孩子爱吃", "宴客"), "简单", null),
            new DishEntry("宫保鸡丁", List.of("宫保鸡"),
                    List.of("鸡胸", "花生米"), List.of("干辣椒", "花椒", "大葱", "黄瓜", "胡萝卜"),
                    List.of("川菜", "经典", "下酒"), "中等", "川菜"),
            new DishEntry("红烧肉", null,
                    List.of("五花肉"), List.of("冰糖", "姜", "大葱", "八角", "桂皮", "生抽", "老抽"),
                    List.of("硬菜", "下饭", "宴客"), "中等", null),
            new DishEntry("麻婆豆腐", null,
                    List.of("豆腐"), List.of("肉末", "豆瓣酱", "花椒", "蒜", "大葱"),
                    List.of("川菜", "下饭", "经典"), "中等", "川菜"),
            new DishEntry("清蒸鲈鱼", null,
                    List.of("鱼肉"), List.of("大葱", "姜", "蒸鱼豉油", "盐"),
                    List.of("粤菜", "清淡", "宴客", "健康"), "中等", "粤菜"),
            new DishEntry("土豆烧鸡块", null,
                    List.of("土豆", "鸡肉"), List.of("姜", "大葱", "生抽", "老抽", "八角"),
                    List.of("家常", "硬菜", "下饭"), "中等", null),
            new DishEntry("胡萝卜炒肉丝", null,
                    List.of("胡萝卜"), List.of("猪肉", "大葱", "蒜", "生抽"),
                    List.of("家常", "素菜为主", "护眼"), "简单", null),
            new DishEntry("番茄蛋花汤", null,
                    List.of("番茄", "鸡蛋"), List.of("大葱", "盐", "香油"),
                    List.of("汤", "家常", "快手", "开胃"), "简单", null),
            new DishEntry("鸡蛋饼", null,
                    List.of("鸡蛋"), List.of("大葱", "盐", "面粉", "油"),
                    List.of("早餐", "主食", "快手"), "简单", null),
            new DishEntry("黄瓜炒鸡蛋", null,
                    List.of("黄瓜", "鸡蛋"), List.of("大葱", "盐"),
                    List.of("家常", "快手", "清淡"), "简单", null),
            new DishEntry("蒜蓉蒸虾", null,
                    List.of("虾"), List.of("蒜", "大葱", "盐", "蒸鱼豉油"),
                    List.of("宴客", "鲜", "粤菜"), "中等", "粤菜")
    );
}
