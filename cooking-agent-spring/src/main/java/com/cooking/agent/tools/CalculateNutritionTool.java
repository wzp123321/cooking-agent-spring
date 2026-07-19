package com.cooking.agent.tools;

import com.cooking.agent.tools.dto.NutritionResult;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * calculate_nutrition — 营养成分计算工具
 *
 * 对应原 cooking-agent/src/tools/nutrition.ts
 * 数据来源：内置常见食材营养数据库（每100g可食部分的平均值）。
 */
@Component
public class CalculateNutritionTool {

    public static final String TOOL_NAME = "calculate_nutrition";

    private static final Pattern INGREDIENT_PATTERN =
            Pattern.compile("^([^\\d]+?)\\s*(\\d+(?:\\.\\d+)?)\\s*(g|克|ml|毫升)?$");

    @Tool(name = TOOL_NAME,
            description = "当用户询问某道菜的营养价值、热量、减肥能不能吃、增肌吃什么、孕期饮食建议时使用。也适用于比较两道菜的营养差异，或询问某种食材的营养成分。")
    public NutritionResult calculateNutrition(
            @ToolParam(description = "食材列表，如：[\"鸡胸肉 100g\", \"西兰花 50g\", \"橄榄油 10g\"]") List<String> ingredients,
            @ToolParam(required = false, description = "用餐人数（默认1人）") Integer peopleCount,
            @ToolParam(required = false, description = "用餐目的：减肥/增肌/孕期/儿童/普通（默认普通）") String purpose
    ) {
        int ppl = peopleCount == null || peopleCount < 1 ? 1 : peopleCount;
        String p = (purpose == null || purpose.isBlank()) ? "普通" : purpose;

        // 1) 解析数量
        List<Parsed> parsed = new ArrayList<>();
        for (String item : ingredients) {
            if (item == null || item.isBlank()) continue;
            Matcher m = INGREDIENT_PATTERN.matcher(item.trim());
            if (m.find()) {
                String name = m.group(1).trim();
                double amount = Double.parseDouble(m.group(2));
                String unit = m.group(3);
                double grams = (unit != null && (unit.equals("ml") || unit.equals("毫升"))) ? amount : amount;
                parsed.add(new Parsed(name, grams));
            } else {
                parsed.add(new Parsed(item.trim(), 100.0));
            }
        }

        // 2) 计算
        double totalCal = 0, totalPro = 0, totalFat = 0, totalCarbs = 0, totalFiber = 0;
        List<NutritionResult.Breakdown> breakdown = new ArrayList<>();
        List<String> unmatched = new ArrayList<>();

        for (Parsed p1 : parsed) {
            Map.Entry<String, NutritionData> entry = findNutrition(p1.name());
            if (entry == null) {
                unmatched.add(p1.name());
                continue;
            }
            String key = entry.getKey();
            NutritionData n = entry.getValue();
            double factor = p1.grams() / 100.0;
            int cal = (int) Math.round(n.calories() * factor);
            double pro = round(n.protein() * factor, 1);
            double fat = round(n.fat() * factor, 1);
            double carbs = round(n.carbs() * factor, 1);

            totalCal += cal;
            totalPro += pro;
            totalFat += fat;
            totalCarbs += carbs;
            if (n.fiber() != null) totalFiber += round(n.fiber() * factor, 1);

            breakdown.add(new NutritionResult.Breakdown(key, p1.grams(), cal, pro, fat, carbs));
        }

        NutritionResult.PerPerson perPerson = new NutritionResult.PerPerson(
                (int) Math.round(totalCal / ppl),
                round(totalPro / ppl, 1),
                round(totalFat / ppl, 1),
                round(totalCarbs / ppl, 1),
                round(totalFiber / ppl, 1)
        );

        NutritionResult.Advice advice = buildAdvice(perPerson, p);

        NutritionResult.Total total = new NutritionResult.Total(
                (int) Math.round(totalCal),
                round(totalPro, 1),
                round(totalFat, 1),
                round(totalCarbs, 1),
                round(totalFiber, 1)
        );

        return new NutritionResult(total, perPerson, breakdown, unmatched, advice, p);
    }

    // ── 内部类型 ───────────────────────────────────────────

    private record Parsed(String name, double grams) {}

    public record NutritionData(
            double calories,
            double protein,
            double fat,
            double carbs,
            Double fiber,
            String note
    ) {}

    // ── 营养数据库 ─────────────────────────────────────────

    private static final Map<String, NutritionData> NUTRITION_DB = new HashMap<>();

    static {
        // 肉类
        NUTRITION_DB.put("鸡胸肉", new NutritionData(133, 31, 3.6, 0, null, "高蛋白低脂肪，增肌首选"));
        NUTRITION_DB.put("鸡腿肉", new NutritionData(209, 27, 10.9, 0, null, "比鸡胸略肥，口感更嫩"));
        NUTRITION_DB.put("五花肉", new NutritionData(395, 13.5, 37, 0, null, "脂肪含量高，少吃为宜"));
        NUTRITION_DB.put("猪里脊", new NutritionData(155, 20, 7, 0, null, "瘦肉中较嫩的部位"));
        NUTRITION_DB.put("牛肉",   new NutritionData(125, 22, 4.3, 0, null, "红肉，补铁效果好"));
        NUTRITION_DB.put("牛腩",   new NutritionData(246, 18, 18, 0, null, "含筋，炖煮后很软烂"));
        NUTRITION_DB.put("虾",     new NutritionData(93, 18.6, 0.8, 0.5, null, "低脂肪高蛋白，过敏者慎食"));
        NUTRITION_DB.put("鱼肉",   new NutritionData(90, 18, 2, 0, null, "白肉，易消化"));
        // 蛋类
        NUTRITION_DB.put("鸡蛋",   new NutritionData(144, 13.3, 8.8, 1.5, null, "营养全面，每天1-2个为宜"));
        NUTRITION_DB.put("鸡蛋清", new NutritionData(60, 12, 0.2, 0.8, null, "纯蛋白，热量极低"));
        // 蔬菜
        NUTRITION_DB.put("西兰花", new NutritionData(34, 2.8, 0.4, 6.6, 2.6, "维生素C含量高，抗氧化"));
        NUTRITION_DB.put("番茄",   new NutritionData(20, 0.9, 0.2, 4.7, 1.5, "富含番茄红素，加热后更易吸收"));
        NUTRITION_DB.put("土豆",   new NutritionData(76, 2, 0.2, 17.5, 2.2, "碳水化合物丰富，当主食吃要减量"));
        NUTRITION_DB.put("红薯",   new NutritionData(99, 1.1, 0.1, 23.6, 2.3, "富含膳食纤维"));
        NUTRITION_DB.put("白菜",   new NutritionData(18, 1.5, 0.1, 3.4, 1.0, "低热量高纤维，减肥友好"));
        NUTRITION_DB.put("菠菜",   new NutritionData(24, 2.9, 0.4, 3.6, 2.2, "富含铁和叶酸"));
        NUTRITION_DB.put("黄瓜",   new NutritionData(16, 0.8, 0.2, 3.9, 0.8, "几乎零脂肪"));
        NUTRITION_DB.put("胡萝卜", new NutritionData(35, 0.9, 0.2, 8.1, 3.2, "富含β-胡萝卜素"));
        NUTRITION_DB.put("青椒",   new NutritionData(26, 1, 0.3, 6, 3.3, "维C含量高"));
        NUTRITION_DB.put("洋葱",   new NutritionData(40, 1.1, 0.1, 9.3, 1.7, "含硫化物"));
        NUTRITION_DB.put("豆腐",   new NutritionData(81, 8.1, 3.7, 3.8, null, "植物蛋白"));
        NUTRITION_DB.put("木耳",   new NutritionData(27, 1.5, 0.2, 6, 2.6, "铁含量高"));
        // 主食
        NUTRITION_DB.put("米饭",   new NutritionData(116, 2.6, 0.3, 25.9, 0.3, "每碗约200g=232kcal"));
        NUTRITION_DB.put("面条",   new NutritionData(284, 8.3, 0.8, 59.5, 1.8, "干重100g的热量"));
        // 油脂
        NUTRITION_DB.put("食用油", new NutritionData(900, 0, 99.9, 0, null, "纯脂肪，1g油=9kcal"));
        NUTRITION_DB.put("橄榄油", new NutritionData(900, 0, 99.9, 0, null, "含不饱和脂肪酸"));
        NUTRITION_DB.put("芝麻油", new NutritionData(898, 0, 99.7, 0, null, "香味浓郁"));
        NUTRITION_DB.put("黄油",   new NutritionData(752, 0.5, 81, 0.5, null, "饱和脂肪较高"));
        // 调味料
        NUTRITION_DB.put("酱油",   new NutritionData(63, 8.1, 0, 5.9, null, "含盐量高"));
        NUTRITION_DB.put("蚝油",   new NutritionData(78, 1.3, 0, 17.8, null, "含糖，含钠高"));
        NUTRITION_DB.put("豆瓣酱", new NutritionData(178, 7.9, 5.8, 21.4, null, "含盐分高"));
        NUTRITION_DB.put("糖",     new NutritionData(400, 0, 0, 99.9, null, "空热量"));
        NUTRITION_DB.put("盐",     new NutritionData(0, 0, 0, 0, null, "每天不超过6g"));
        NUTRITION_DB.put("醋",     new NutritionData(31, 0.3, 0, 6.4, null, "开胃"));
        // 坚果
        NUTRITION_DB.put("花生",   new NutritionData(574, 21, 49, 21, 5.0, "热量很高"));
        NUTRITION_DB.put("花生米", new NutritionData(574, 21, 49, 21, 5.0, "炒制后热量更高"));
    }

    private Map.Entry<String, NutritionData> findNutrition(String name) {
        // 精确优先
        if (NUTRITION_DB.containsKey(name)) {
            return Map.entry(name, NUTRITION_DB.get(name));
        }
        // 模糊匹配
        for (Map.Entry<String, NutritionData> e : NUTRITION_DB.entrySet()) {
            if (name.contains(e.getKey()) || e.getKey().contains(name)) {
                return e;
            }
        }
        return null;
    }

    private NutritionResult.Advice buildAdvice(NutritionResult.PerPerson p, String purpose) {
        return switch (purpose) {
            case "减肥" -> new NutritionResult.Advice(
                    p.calories() + "kcal/人份" + (p.calories() < 400 ? " ✅ 热量适中" : " ⚠️ 热量偏高，建议减少油脂"),
                    p.protein() + "g ✅ 充足蛋白质有饱腹感",
                    p.fat() + "g ⚠️ 注意控制" + (p.fat() > 15 ? "油脂用量" : "整体控制不错"),
                    p.carbs() + "g " + (p.carbs() > 40 ? "⚠️ 主食减量" : "✅ 碳水适中"),
                    "增加蔬菜比例，减少油脂，饭前喝杯水有助减少食量"
            );
            case "增肌" -> new NutritionResult.Advice(
                    p.calories() + "kcal/人份 " + (p.calories() < 300 ? "⚠️ 热量偏低" : "✅ 热量充足"),
                    p.protein() + "g " + (p.protein() > 25 ? "✅ 高蛋白，非常适合增肌" : "⚠️ 蛋白质建议每餐25g+"),
                    p.fat() + "g " + (p.fat() > 10 ? "⚠️ 适量即可" : "✅ 脂肪控制得当"),
                    p.carbs() + "g " + (p.carbs() > 30 ? "✅ 碳水供能支持训练" : "⚠️ 建议配合碳水摄入"),
                    "训练后30分钟内补充蛋白质和碳水效果最佳"
            );
            case "孕期" -> new NutritionResult.Advice(
                    p.calories() + "kcal/人份 ✅ 孕期每日需+300~500kcal",
                    p.protein() + "g ✅ 蛋白质支持胎儿发育",
                    p.fat() + "g ✅ 适量健康脂肪有助胎儿大脑发育",
                    p.carbs() + "g ✅ 碳水是主要能量来源",
                    "食材要新鲜彻底加热，避免生食和半熟食物"
            );
            case "儿童" -> new NutritionResult.Advice(
                    p.calories() + "kcal/人份 ✅ 营养均衡的膳食",
                    p.protein() + "g ✅ 促进生长发育",
                    p.fat() + "g ✅ 适量脂肪有助脑部发育",
                    p.carbs() + "g ✅ 提供成长所需能量",
                    "食物切成小块方便咀嚼，口味清淡"
            );
            default -> new NutritionResult.Advice(
                    p.calories() + "kcal/人份",
                    p.protein() + "g蛋白质",
                    p.fat() + "g脂肪",
                    p.carbs() + "g碳水化合物",
                    "饮食多样化，荤素搭配，粗细粮结合"
            );
        };
    }

    private static double round(double v, int n) {
        double f = Math.pow(10, n);
        return Math.round(v * f) / f;
    }
}
