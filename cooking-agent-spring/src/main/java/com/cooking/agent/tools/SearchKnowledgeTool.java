package com.cooking.agent.tools;

import com.cooking.agent.tools.dto.KnowledgeSearchResult;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * search_knowledge — 烹饪知识库搜索工具
 *
 * 对应原 cooking-agent/src/tools/knowledge.ts
 *
 * 当前实现：内置简版关键词匹配知识库（10 条核心知识）。
 * P7 阶段会替换为 TF-IDF + .md 加载的完整实现。
 */
@Component
public class SearchKnowledgeTool {

    public static final String TOOL_NAME = "search_knowledge";

    @Tool(name = TOOL_NAME,
            description = "搜索烹饪知识库，获取菜谱、烹饪技巧、食材知识等信息。当用户询问具体菜谱做法、烹饪技巧、食材处理方法、调味知识、厨房安全等问题时使用。")
    public KnowledgeSearchResult searchKnowledge(
            @ToolParam(description = "搜索关键词，如：红烧肉、炒糖色、油温判断、刀工、食材保鲜") String query,
            @ToolParam(required = false, description = "搜索范围：recipe(菜谱)/skill(技能指南)/knowledge(烹饪知识)/all(全部)，默认all") String category
    ) {
        String cat = (category == null || category.isBlank()) ? "all" : category;
        List<KnowledgeDoc> matched = new ArrayList<>();
        for (KnowledgeDoc d : KNOWLEDGE_BASE) {
            if (!"all".equals(cat) && !d.category().equals(cat)) continue;
            if (matches(d, query)) matched.add(d);
        }

        if (matched.isEmpty()) {
            // 不报错，LLM 仍可基于通识回答
            return new KnowledgeSearchResult(query, 0, List.of(
                    new KnowledgeSearchResult.KnowledgeHit(
                            "未找到精确匹配",
                            "knowledge", 0.0,
                            "未找到与「" + query + "」相关的知识，请尝试更具体的关键词。",
                            List.of(), List.of())
            ));
        }

        List<KnowledgeSearchResult.KnowledgeHit> hits = new ArrayList<>();
        int rank = 0;
        for (KnowledgeDoc d : matched) {
            double score = score(d, query);
            String snippet = d.content().length() > 500
                    ? d.content().substring(0, 500) + "…"
                    : d.content();
            hits.add(new KnowledgeSearchResult.KnowledgeHit(
                    d.title(), d.category(), score, snippet,
                    extractHighlights(d.content(), query), d.tags()));
            rank++;
            if (rank >= 5) break;
        }
        return new KnowledgeSearchResult(query, hits.size(), hits);
    }

    private boolean matches(KnowledgeDoc d, String q) {
        if (q == null || q.isBlank()) return true;
        return d.title().contains(q) || d.content().contains(q)
                || d.tags().stream().anyMatch(t -> t.contains(q) || q.contains(t));
    }

    private double score(KnowledgeDoc d, String q) {
        if (q == null || q.isBlank()) return 1.0;
        double s = 0;
        if (d.title().contains(q)) s += 3;
        if (d.content().contains(q)) s += 1;
        for (String t : d.tags()) if (t.contains(q)) s += 0.5;
        return s;
    }

    private List<String> extractHighlights(String content, String q) {
        if (q == null || q.isBlank() || !content.contains(q)) return List.of();
        int idx = content.indexOf(q);
        int start = Math.max(0, idx - 10);
        int end = Math.min(content.length(), idx + q.length() + 10);
        return List.of("…" + content.substring(start, end) + "…");
    }

    // ── 内部数据模型 ───────────────────────────────────────

    private record KnowledgeDoc(String title, String category, String content, List<String> tags) {}

    // ── 简版知识库（10 条核心知识）─────────────────────────
    // P7 阶段替换为 TF-IDF 全文检索 + .md 文件加载

    private static final List<KnowledgeDoc> KNOWLEDGE_BASE = List.of(
            new KnowledgeDoc("红烧肉技巧", "recipe",
                    "红烧肉是经典中式菜肴，关键在于炒糖色和火候控制。\n\n1. 选肉：选肥瘦相间的五花肉，太瘦口感柴，太肥则油腻。\n2. 焯水：冷水下锅，加料酒去腥，水开后撇去浮沫。\n3. 炒糖色：冰糖小火炒至枣红色时下肉，这是成菜颜色红亮的关键。\n4. 炖煮：加开水（不能用冷水）没过肉块，大火烧开后转小火炖50分钟。\n5. 收汁：最后大火收汁，边收边晃锅使汤汁挂满肉块。",
                    List.of("红烧肉", "硬菜", "炒糖色", "中式")),
            new KnowledgeDoc("炒糖色技巧", "skill",
                    "炒糖色是中餐厨师的核心技能之一。\n\n材料：冰糖（首选）或白糖、油少许。\n\n步骤：\n1. 锅烧热后放少许油，下冰糖\n2. 小火慢炒，糖会经历融化→起大泡→变小泡→变色的过程\n3. 当糖色变为枣红色（类似老抽颜色）时立即下食材\n4. 此时下食材翻炒可裹上漂亮的红色\n\n注意：\n- 全程小火！大火会炒糊发苦\n- 时机很重要：糖色一变就要下肉，晚了会焦\n- 糖与油的比例约为 3:1",
                    List.of("炒糖色", "冰糖", "红烧", "中式", "技巧")),
            new KnowledgeDoc("油温判断", "skill",
                    "掌握油温是烹饪的基础技能。\n\n判断方法（筷子测试）：\n- 低温油（3-4成热，约90-130℃）：筷子插入缓慢冒小泡\n- 中温油（5-6成热，约150℃）：筷子插入冒密集小泡\n- 高温油（7-8成热，约180-200℃）：筷子插入快速冒大量油烟\n\n常见用途：\n- 低温：滑炒、滑油（如滑肉片）\n- 中温：炒菜、煎制\n- 高温：爆炒、炸制\n\n注意：油温不够时食材会吸油过多；油温过高则外焦里生。",
                    List.of("油温", "油炸", "炒菜", "技巧")),
            new KnowledgeDoc("刀工基础", "skill",
                    "刀工是中餐厨师的基本功，影响烹饪效果和口感。\n\n常见刀法：\n1. 直刀切：垂直切下，适合切块、切丝\n2. 推刀切：刀身边推边切，适合切薄片\n3. 拉刀切：刀身向后拉切，适合切带韧性的食材\n4. 铡刀切：刀刃压住食材再切，适合切末\n\n切菜技巧：\n- 切肉：逆着纹理切，肉质更嫩\n- 切蔬菜：顺着纤维切，保持脆感\n- 切葱姜蒜：先拍扁再切末，更易出味\n- 切土豆丝：先切片再切丝，粗细均匀\n\n安全提示：手指弯曲呈爪形抵住食材，指尖内缩。",
                    List.of("刀工", "切菜", "基础", "安全")),
            new KnowledgeDoc("食材保鲜", "knowledge",
                    "不同食材的保鲜方法：\n\n1. 肉类：\n   - 冷藏（2-4℃）：最多3天\n   - 冷冻（-18℃以下）：3-6个月\n   - 解冻：提前放冷藏，不要室温解冻\n\n2. 蔬菜：\n   - 叶菜：湿纸巾包裹根部，冷藏3-5天\n   - 根茎类：阴凉通风处，避免阳光\n   - 切开的蔬菜：保鲜膜包裹，冷藏1-2天\n\n3. 鱼类：\n   - 冷藏：1-2天\n   - 冷冻：3-6个月\n   - 新鲜鱼眼应清澈不浑浊\n\n4. 蛋类：\n   - 冷藏（尖头朝下）：3-5周\n   - 不要洗，直接存放",
                    List.of("保鲜", "冷藏", "冷冻", "储存")),
            new KnowledgeDoc("调味黄金比例", "knowledge",
                    "中餐常用调味比例，记住这些基础比例能避免菜品失衡。\n\n糖醋汁：糖：醋：番茄酱：水 = 1:1:1:4\n宫保汁：生抽：醋：糖：料酒：淀粉 = 1:1:1:0.5:0.5\n鱼香汁：生抽：醋：糖：料酒：淀粉：水 = 1:1:1:1:0.5:3\n红烧汁：生抽：老抽：糖：料酒 = 2:1:1:1\n\n盐的使用：\n- 每餐盐摄入 < 6g（高血压患者 < 3g）\n- 出锅前放盐，避免肉质变紧\n- 腌制时用盐有助于肉质吸水变嫩",
                    List.of("调味", "比例", "宫保", "鱼香", "红烧")),
            new KnowledgeDoc("焯水技巧", "skill",
                    "焯水是去除食材异味和杂质的重要步骤。\n\n冷水焯（适合肉类、难熟食材）：\n- 冷水下锅，慢慢加热\n- 血水和杂质会慢慢渗出\n- 适合排骨、牛肉、整鸡\n\n沸水焯（适合蔬菜、海鲜）：\n- 水开后再下锅\n- 时间短，保持脆感\n- 适合西兰花、菠菜、虾仁\n\n焯水要点：\n- 加料酒和姜片去腥（肉类）\n- 加盐和油保持翠绿（绿色蔬菜）\n- 30秒-3分钟为宜，过久会老\n- 蔬菜焯水后过凉水保持脆感",
                    List.of("焯水", "去腥", "技巧", "蔬菜")),
            new KnowledgeDoc("常见食材相克", "knowledge",
                    "部分食材搭配会产生不良反应，需注意：\n\n1. 螃蟹+柿子：螃蟹蛋白质+柿子鞣酸=不易消化的硬块（警告）\n2. 菠菜+豆腐：草酸+钙=草酸钙，影响钙吸收（注意，但偶尔食用问题不大）\n3. 羊肉+醋：温热+寒凉，可能胃部不适（注意）\n4. 牛奶+酸水果：蛋白质+果酸=消化不良\n5. 鸡蛋+豆浆：影响蛋白质吸收（注意，但量少无大碍）\n\n提示：\n- 大部分\"食物相克\"说法缺乏科学依据\n- 真正需要注意的是过敏（如海鲜过敏）和食用方式（如生食风险）\n- 特殊人群（孕妇、婴幼儿）需更多注意",
                    List.of("相克", "搭配", "禁忌", "营养")),
            new KnowledgeDoc("厨房安全", "knowledge",
                    "厨房安全注意事项：\n\n1. 防火：\n   - 油锅起火不能用水，用锅盖盖灭\n   - 抽油烟机定期清洗\n   - 燃气用完关总阀\n\n2. 防烫：\n   - 锅柄朝内放置\n   - 热油下食材前沥干水分\n   - 使用隔热手套\n\n3. 防切伤：\n   - 刀具用完归位\n   - 切菜时专注\n   - 钝刀比锋利刀更危险（容易打滑）\n\n4. 食品卫生：\n   - 生熟分开（砧板、刀具）\n   - 定期清洁厨房\n   - 剩饭及时冷藏",
                    List.of("安全", "厨房", "防火", "卫生")),
            new KnowledgeDoc("孕期饮食", "knowledge",
                    "孕期饮食禁忌与建议：\n\n绝对禁忌：\n- 生食（刺身、溏心蛋、生奶酪）\n- 含汞高的鱼类（金枪鱼、剑鱼）\n- 酒精\n- 未消毒的奶制品\n\n需要限制：\n- 咖啡因：每天 < 200mg（约1杯咖啡）\n- 肝脏类：维生素A过高\n- 高糖高盐\n\n建议多吃：\n- 叶酸：菠菜、芦笋、动物肝脏\n- 铁：红肉、菠菜、红枣\n- 钙：牛奶、豆腐、芝麻\n- DHA：三文鱼、鳕鱼、核桃\n- 蛋白质：鱼、禽、肉、蛋、豆类\n\n提示：食材要新鲜、彻底加热。",
                    List.of("孕期", "饮食", "营养", "禁忌"))
    );
}
