package com.cooking.agent.tools;

import com.cooking.agent.tools.dto.SubstituteResult;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * suggest_substitute — 食材替代方案工具
 *
 * 对应原 cooking-agent/src/tools/substitute.ts
 */
@Component
public class SuggestSubstituteTool {

    public static final String TOOL_NAME = "suggest_substitute";

    @Tool(name = TOOL_NAME,
            description = "当用户询问某个食材或调料的替代方案时使用。例如：\"没有料酒能用什么代替\"、\"不吃鸡蛋能用什么替代\"、\"家里没有生抽了怎么办\"。也适用于用户有饮食限制需要替换特定食材的场景。")
    public SubstituteResult suggestSubstitute(
            @ToolParam(description = "需要被替换的食材或调料名称，如：料酒、鸡蛋、生抽、黄油、牛奶") String ingredient,
            @ToolParam(required = false, description = "替换原因（可选），如：过敏、没有、不喜欢、素食、生酮。不填则返回所有替代方案。") String reason
    ) {
        SubstituteEntry entry = findEntry(ingredient);
        if (entry == null) {
            // 仍然返回结构，但数据用空，由 LLM 综合判断
            return new SubstituteResult(ingredient, "未收录",
                    reason == null ? "未指定" : reason,
                    List.of(new SubstituteResult.Substitute(
                            "暂未收录该食材的替代方案",
                            "-",
                            "可尝试询问具体菜系或用途，会基于烹饪知识给出建议",
                            List.of())));
        }

        List<Substitute> subs = entry.substitutes();
        if (reason != null && !reason.isBlank()) {
            String reasonLower = reason.toLowerCase(Locale.ROOT);
            List<Substitute> filtered = new ArrayList<>();
            for (Substitute s : subs) {
                StringBuilder tags = new StringBuilder();
                for (String t : s.bestFor()) tags.append(t).append(" ");
                tags.append(s.note());
                String tagStr = tags.toString().toLowerCase(Locale.ROOT);
                boolean hit = tagStr.contains(reasonLower)
                        || (reasonLower.contains("素食") && tagStr.contains("素食"))
                        || (reasonLower.contains("生酮") && tagStr.contains("生酮"))
                        || (reasonLower.contains("低卡") && tagStr.contains("低卡"))
                        || (reasonLower.contains("过敏") && tagStr.contains("过敏"))
                        || (reasonLower.contains("健康") && tagStr.contains("健康"));
                if (hit) filtered.add(s);
            }
            if (!filtered.isEmpty()) subs = filtered;
        }

        List<SubstituteResult.Substitute> mapped = new ArrayList<>();
        for (Substitute s : subs) {
            mapped.add(new SubstituteResult.Substitute(s.name(), s.ratio(), s.note(), s.bestFor()));
        }
        return new SubstituteResult(entry.ingredient(), entry.category(),
                reason == null || reason.isBlank() ? "未指定" : reason, mapped);
    }

    // ── 内部数据模型 ───────────────────────────────────────

    private record Substitute(String name, String ratio, String note, List<String> bestFor) {}

    private record SubstituteEntry(String ingredient, String category, List<Substitute> substitutes) {}

    private SubstituteEntry findEntry(String ingredient) {
        for (SubstituteEntry e : SUBSTITUTE_DB) {
            if (e.ingredient().equals(ingredient)
                    || e.ingredient().contains(ingredient)
                    || ingredient.contains(e.ingredient())) {
                return e;
            }
        }
        return null;
    }

    // ── 替代库（精简版：核心 18 个常见食材）─────────────────

    private static final List<SubstituteEntry> SUBSTITUTE_DB = List.of(
            entry("料酒", "调料", List.of(
                    sub("啤酒", "1:1", "去腥效果相近，略带麦香，适合红烧类", List.of("红烧", "炖煮")),
                    sub("黄酒", "1:1", "最接近料酒，去腥增香效果更好", List.of("所有")),
                    sub("白葡萄酒", "1:1", "适合海鲜和白肉，去腥同时增添果香", List.of("海鲜", "鸡肉")),
                    sub("姜汁+水", "1:2", "无酒精替代，去腥效果稍弱", List.of("清淡菜"))
            )),
            entry("生抽", "调料", List.of(
                    sub("普通酱油", "1:1", "咸度相近，颜色稍深", List.of("所有")),
                    sub("蒸鱼豉油", "1:1", "更鲜美，但咸度略低", List.of("蒸菜", "凉拌")),
                    sub("椰子酱油", "1:1", "无大豆配方，适合大豆过敏者", List.of("过敏替代"))
            )),
            entry("老抽", "调料", List.of(
                    sub("生抽+焦糖色", "2:1", "生抽加少量焦糖色可模拟老抽上色", List.of("红烧")),
                    sub("蚝油", "1:1", "颜色相近但更鲜", List.of("炒菜"))
            )),
            entry("蚝油", "调料", List.of(
                    sub("生抽+糖+香菇粉", "1:0.5:0.5", "模拟蚝油的鲜甜，素食可用", List.of("素食", "炒菜")),
                    sub("鱼露", "1:0.5", "鲜味更浓但偏咸", List.of("海鲜", "炒菜"))
            )),
            entry("醋", "调料", List.of(
                    sub("柠檬汁", "1:1", "酸味清新，适合凉拌和海鲜", List.of("凉拌", "海鲜")),
                    sub("白葡萄酒醋", "1:1", "酸度相近，风味更柔和", List.of("沙拉", "西餐")),
                    sub("苹果醋", "1:1", "略带果香，适合糖醋类菜品", List.of("糖醋", "凉拌"))
            )),
            entry("鸡蛋", "食材", List.of(
                    sub("豆腐", "100g:1个", "口感接近，素食可用", List.of("炒蛋", "素食")),
                    sub("香蕉泥", "半根:1个", "烘焙中替代鸡蛋", List.of("烘焙")),
                    sub("亚麻籽粉+水", "1汤匙+3汤匙水:1个", "静置5分钟成胶状", List.of("烘焙", "素食")),
                    sub("鹰嘴豆水", "3汤匙:1个", "打发后可替代蛋白", List.of("烘焙", "素食"))
            )),
            entry("牛奶", "食材", List.of(
                    sub("豆浆", "1:1", "最接近牛奶，蛋白质高", List.of("所有", "素食")),
                    sub("椰奶", "1:1", "口感浓郁，适合咖喱和甜品", List.of("咖喱", "甜品")),
                    sub("杏仁奶", "1:1", "低卡路里", List.of("低卡", "烘焙")),
                    sub("燕麦奶", "1:1", "口感醇厚", List.of("咖啡", "烘焙"))
            )),
            entry("黄油", "食材", List.of(
                    sub("植物油", "1:0.8", "炒菜可用", List.of("炒菜")),
                    sub("椰子油", "1:1", "烘焙中替代黄油", List.of("烘焙", "素食")),
                    sub("猪油", "1:1", "中式烹饪最佳替代", List.of("中式", "烘焙")),
                    sub("牛油果泥", "1:1", "健康替代", List.of("烘焙", "健康"))
            )),
            entry("淀粉", "调料", List.of(
                    sub("面粉", "1:1.5", "勾芡效果稍差", List.of("勾芡")),
                    sub("藕粉", "1:1", "勾芡效果极好", List.of("勾芡", "汤羹")),
                    sub("玉米淀粉", "1:1", "最常用替代", List.of("所有")),
                    sub("土豆淀粉", "1:1", "放凉后会变稀", List.of("热菜"))
            )),
            entry("白糖", "调料", List.of(
                    sub("冰糖", "1:1", "甜度略低但更纯正", List.of("红烧", "炖品")),
                    sub("蜂蜜", "1:0.7", "甜度更高，不适合高温", List.of("饮品", "凉拌")),
                    sub("代糖（赤藓糖醇）", "1:1", "零卡路里", List.of("生酮", "低卡")),
                    sub("红糖", "1:1", "适合红烧肉", List.of("红烧", "甜品"))
            )),
            entry("味精", "调料", List.of(
                    sub("鸡精", "1:1", "鲜味更复合", List.of("所有")),
                    sub("蚝油", "1:2", "鲜味来源不同", List.of("炒菜")),
                    sub("香菇粉", "1:1", "天然鲜味，素食可用", List.of("素食", "健康"))
            )),
            entry("五花肉", "食材", List.of(
                    sub("梅花肉", "1:1", "肥瘦相间", List.of("红烧", "炒菜")),
                    sub("前腿肉", "1:1", "肉质较嫩", List.of("红烧", "炖煮")),
                    sub("鸡腿肉", "1:1", "低脂替代", List.of("低脂", "健康")),
                    sub("杏鲍菇", "1:1", "素食替代", List.of("素食"))
            )),
            entry("辣椒", "食材", List.of(
                    sub("甜椒", "1:1", "不辣替代", List.of("不辣需求")),
                    sub("花椒", "1:0.3", "麻味替代辣味", List.of("川菜")),
                    sub("黑胡椒", "1:0.5", "辛辣感不同", List.of("西餐", "炒菜"))
            )),
            entry("葱", "食材", List.of(
                    sub("洋葱", "1:1", "香味更浓郁", List.of("炖煮", "炒菜")),
                    sub("蒜苗", "1:1", "清香替代", List.of("炒菜")),
                    sub("韭菜", "1:1", "味道更重", List.of("馅料", "炒蛋"))
            )),
            entry("姜", "食材", List.of(
                    sub("姜粉", "1:3", "干姜粉用量约为鲜姜的1/3", List.of("所有")),
                    sub("沙姜", "1:1", "风味独特", List.of("白切", "蒸菜"))
            )),
            entry("蒜", "食材", List.of(
                    sub("蒜粉", "1:4", "干蒜粉用量约为鲜蒜的1/4", List.of("所有")),
                    sub("洋葱", "1:1.5", "香味不同但同样提味", List.of("炒菜")),
                    sub("蒜苗", "1:2", "清香替代", List.of("炒菜"))
            )),
            entry("番茄", "食材", List.of(
                    sub("番茄罐头", "1:1", "味道更浓郁", List.of("炖煮", "意面")),
                    sub("番茄酱", "1:0.3", "浓缩风味，需加水稀释", List.of("调味")),
                    sub("红椒+柠檬汁", "1个红椒+1汤匙柠檬汁", "模拟番茄的酸甜", List.of("沙拉"))
            )),
            entry("虾", "食材", List.of(
                    sub("蟹棒", "1:1", "海鲜风味替代", List.of("炒菜", "汤")),
                    sub("鱿鱼", "1:1", "口感不同但同样鲜美", List.of("炒菜")),
                    sub("豆腐", "1:1", "素食替代", List.of("素食")),
                    sub("鸡胸肉", "1:1", "非海鲜替代", List.of("过敏替代"))
            ))
    );

    private static SubstituteEntry entry(String name, String category, List<Substitute> subs) {
        return new SubstituteEntry(name, category, subs);
    }

    private static Substitute sub(String name, String ratio, String note, List<String> bestFor) {
        return new Substitute(name, ratio, note, bestFor);
    }
}
