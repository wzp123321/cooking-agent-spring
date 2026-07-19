package com.cooking.agent.tools;

import com.cooking.agent.tools.dto.TechniqueResult;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * explain_technique — 烹饪技法解释工具
 *
 * 对应原 cooking-agent/src/tools/technique.ts
 */
@Component
public class ExplainTechniqueTool {

    public static final String TOOL_NAME = "explain_technique";

    @Tool(name = TOOL_NAME,
            description = "当用户询问某种烹饪技法的原理、要领、诀窍，或想知道如何正确使用某种技法时使用。例如：\"炒菜怎么才不粘锅\"、\"蒸鱼为什么腥\"、\"煎牛排的技巧\"等。")
    public TechniqueResult explainTechnique(
            @ToolParam(description = "烹饪技法名称，如：炒、红烧、清蒸、煎、炸、炖、煮、烤、拌") String technique,
            @ToolParam(required = false, description = "要处理的食材类型（可选），如：鱼、肉、蔬菜、豆腐") String ingredient
    ) {
        String keyword = technique == null ? "" : technique.trim();

        Map.Entry<String, TechniqueEntry> entry = null;
        for (Map.Entry<String, TechniqueEntry> e : TECHNIQUE_DB.entrySet()) {
            String name = e.getKey();
            TechniqueEntry info = e.getValue();
            if (name.equals(keyword)
                    || keyword.contains(name)
                    || name.contains(keyword)
                    || (info.alias() != null && info.alias().stream()
                    .anyMatch(a -> keyword.contains(a) || a.contains(keyword)))) {
                entry = e;
                break;
            }
        }

        if (entry == null) {
            List<String> suggestions = new ArrayList<>();
            for (String t : TECHNIQUE_DB.keySet()) {
                if (t.contains(keyword) || keyword.contains(t)) suggestions.add(t);
            }
            if (suggestions.isEmpty()) suggestions = new ArrayList<>(TECHNIQUE_DB.keySet());
            String tip = "你可以尝试查询：" + String.join("、", TECHNIQUE_DB.keySet()) + " 等常见技法";
            return TechniqueResult.notFound(keyword, suggestions, tip);
        }

        String name = entry.getKey();
        TechniqueEntry info = entry.getValue();
        String hint = ingredient == null || ingredient.isBlank() ? null
                : "如果处理 " + ingredient + "，" + name + "时建议：" + info.keyPoints().get(0);

        return TechniqueResult.found(name, info.category(), info.principle(),
                info.keyPoints(), info.commonMistakes(), info.suitableFor(),
                info.temperature(), hint);
    }

    // ── 内部数据模型 ───────────────────────────────────────

    private record TechniqueEntry(
            String category,
            List<String> alias,
            String principle,
            List<String> keyPoints,
            List<String> commonMistakes,
            List<String> suitableFor,
            String temperature
    ) {}

    // ── 技法知识库 ─────────────────────────────────────────

    private static final Map<String, TechniqueEntry> TECHNIQUE_DB = new LinkedHashMap<>();

    static {
        TECHNIQUE_DB.put("炒", new TechniqueEntry(
                "旺火速成", List.of("爆炒", "小炒", "生炒", "熟炒"),
                "大火热油，快速翻拌，在短时间内让食材成熟并保持脆嫩或鲜嫩的口感。",
                List.of(
                        "锅要烧到足够热（微微冒烟），再下油",
                        "油温七成热时下食材（筷子插入起小泡为准）",
                        "食材下锅后不要急于翻动，待一面定型再翻",
                        "全程大火快炒，炒制时间根据食材1-5分钟不等",
                        "提前调好碗汁（生抽、醋、糖、淀粉等混合），出锅前淋入效果更好"
                ),
                List.of(
                        "油温不够就下锅 → 食材出水、粘锅",
                        "炒太久 → 蔬菜变黄变软，失去营养和口感",
                        "火力不够 → 食材不出香，口感差"
                ),
                List.of("蔬菜", "肉片", "海鲜", "豆制品"),
                "大火，油温 150-180℃"
        ));

        TECHNIQUE_DB.put("红烧", new TechniqueEntry(
                "调味着色", List.of("红烧肉", "红烧鱼"),
                "通过炒糖色或酱油给食材上色，以炖煮方式让调料渗入食材，达到色泽红亮、酥软入味的效果。",
                List.of(
                        "炒糖色是关键：冰糖小火炒至枣红色时下食材",
                        "加开水而不是冷水，避免肉质收缩变硬",
                        "大火烧开后转小火慢炖，让调料充分渗透",
                        "收汁时大火，边收边晃锅，使汤汁挂在食材表面"
                ),
                List.of(
                        "糖色炒糊 → 发苦",
                        "中途加冷水 → 肉质收缩变柴",
                        "大火一直炖 → 水分流失快，口感变硬",
                        "收汁不充分 → 颜色暗淡，味道寡淡"
                ),
                List.of("五花肉", "排骨", "鱼类", "鸡块", "豆腐"),
                "先大火烧开，后小火烧制，最后大火收汁"
        ));

        TECHNIQUE_DB.put("清蒸", new TechniqueEntry(
                "保留原味", List.of("清蒸鱼", "清蒸蟹", "清蒸蛋"),
                "利用水蒸气的热传导让食材成熟，最大程度保留食材的鲜味和营养，调味清淡。",
                List.of(
                        "水开后再放食材，大火蒸",
                        "鱼/海鲜蒸制前用料酒和姜片去腥",
                        "蒸制时间要准确（一般500g鱼蒸8-10分钟）",
                        "蒸好后倒掉盘中的水（这是腥水，必须倒掉！）",
                        "趁热浇热油和蒸鱼豉油，激发香味"
                ),
                List.of(
                        "冷水上锅 → 蒸制时间延长，食材变老",
                        "不倒蒸汁 → 腥味重",
                        "蒸太久 → 肉质变老变柴",
                        "过早浇豉油 → 香气无法激发"
                ),
                List.of("鱼类", "螃蟹", "虾", "贝类", "蛋羹", "豆腐"),
                "大火，水开后上锅蒸"
        ));

        TECHNIQUE_DB.put("煎", new TechniqueEntry(
                "油脂传热", List.of("香煎", "生煎", "油煎"),
                "用少量油使食材与锅底接触，通过传导热量使食材表面金黄酥脆，内部保持鲜嫩。",
                List.of(
                        "锅要先烧热再放油（热锅凉油不粘锅）",
                        "食材表面要干燥（用厨房纸擦干）",
                        "下锅后不要急于翻动，待一面金黄再翻",
                        "中小火煎，大火容易外焦里生",
                        "可以轻轻晃动锅，食材能晃动说明一面已煎好"
                ),
                List.of(
                        "食材带水下锅 → 严重粘锅",
                        "冷锅下油下食材 → 粘锅",
                        "频繁翻动 → 皮肉分离，不美观",
                        "大火煎 → 外焦黑内夹生"
                ),
                List.of("牛排", "鸡排", "鱼排", "豆腐", "鸡蛋"),
                "中小火，油温 120-150℃"
        ));

        TECHNIQUE_DB.put("炸", new TechniqueEntry(
                "油炸传热", List.of("酥炸", "干炸", "软炸", "脆炸"),
                "食材完全浸入高温油脂中，在极短时间内让表面形成酥脆外壳，内部快速成熟。",
                List.of(
                        "油温要够（筷子插入快速冒泡），否则食材会吸油",
                        "大块食材先低温炸熟，再高温复炸逼出油分使外壳更酥",
                        "挂糊/裹面包糠可以让外壳更酥脆",
                        "分批炸，不要一次放太多（油温会骤降）",
                        "捞出后放吸油纸上控油"
                ),
                List.of(
                        "油温不够就下锅 → 食材吸油多，口感油腻",
                        "一次放太多食材 → 油温骤降，炸不透",
                        "不复炸 → 外壳不够酥脆"
                ),
                List.of("鸡翅", "里脊", "丸子", "薯条", "天妇罗"),
                "初炸 150-160℃，复炸 180-200℃"
        ));

        TECHNIQUE_DB.put("炖", new TechniqueEntry(
                "文火慢煮", List.of("清炖", "红炖", "隔水炖"),
                "中小火长时间加热，使食材的鲜味和营养慢慢渗出，汤汁浓白或清澈，肉质软烂入味。",
                List.of(
                        "冷水下锅，慢慢加热，让血水慢慢渗出",
                        "大火烧开后转小火，保持微沸状态",
                        "水要一次加足，中途不揭盖",
                        "盐要最后放，早放会让肉质变紧",
                        "炖肉可加山楂或茶叶，使肉更快软烂"
                ),
                List.of(
                        "大火一直炖 → 汤汁发浑，肉质变柴",
                        "中途揭盖或加水 → 破坏香气，影响口感",
                        "过早加盐 → 蛋白质凝固，不易入味"
                ),
                List.of("排骨", "牛肉", "鸡肉", "羊肉", "莲藕", "萝卜"),
                "大火烧开后转小火，保持微沸（85-95℃）"
        ));

        TECHNIQUE_DB.put("煮", new TechniqueEntry(
                "水为介质", List.of("白煮", "水煮"),
                "以水为传热介质，食材在沸水中成熟，适合蔬菜、面条、饺子等。",
                List.of(
                        "水要大开后下食材",
                        "叶菜类最后下锅，30秒-1分钟即可",
                        "面条/水饺：下锅后搅动防止粘连，水开后加冷水\"点水\"2-3次",
                        "豆类/难熟食材需冷水下锅，慢慢加热"
                ),
                List.of(
                        "水不开就下面 → 粘连、糊汤",
                        "煮叶菜加油可保持翠绿（但也会带走部分营养）"
                ),
                List.of("面条", "饺子", "馄饨", "绿叶菜", "鸡蛋", "玉米"),
                "沸水（100℃）"
        ));

        TECHNIQUE_DB.put("烤", new TechniqueEntry(
                "热辐射", List.of("烘烤", "烧烤", "焗烤"),
                "通过烤箱/烤炉的热辐射让食材均匀受热，表面焦化产生香气，内部保持多汁。",
                List.of(
                        "烤箱需提前预热（一般提前10-15分钟）",
                        "大块食材用低温慢烤，小块用高温快烤",
                        "中途可取出刷油或酱汁，防止表面过干",
                        "牛排等厚肉：高温封表面，低温烤内部",
                        "肉类可在烤前腌制，入味且去腥"
                ),
                List.of(
                        "不预热烤箱 → 受热不均",
                        "温度过高 → 外焦里生",
                        "不翻面 → 受热不均匀"
                ),
                List.of("牛排", "羊排", "鸡翅", "整鸡", "红薯", "面包"),
                "根据食材 150-250℃不等"
        ));

        TECHNIQUE_DB.put("拌", new TechniqueEntry(
                "冷菜技法", List.of("凉拌", "冷拌"),
                "食材煮熟或生食后，加入调味料拌匀，调味是关键，讲究酸辣鲜香。",
                List.of(
                        "调味料是灵魂：生抽、醋、蒜末、辣椒油、香油、花生碎等",
                        "蒜末用热油泼一下激发香味（泼蒜）",
                        "凉拌汁提前调好，现拌现吃",
                        "蔬菜类焯水后过凉水保持脆爽"
                ),
                List.of(
                        "调味料不泼热油 → 香味不足",
                        "拌好放置太久 → 蔬菜出水，不脆"
                ),
                List.of("黄瓜", "豆芽", "木耳", "腐竹", "粉丝"),
                "冷菜"
        ));

        TECHNIQUE_DB.put("熘", new TechniqueEntry(
                "先炸后调味", List.of("焦熘", "滑熘", "糖醋熘"),
                "食材先炸或滑油至熟，再用调好的芡汁快速裹匀，酸甜或咸鲜口味。",
                List.of(
                        "食材需提前处理（腌制、上浆）",
                        "芡汁提前调好（淀粉+调料）",
                        "炸好或滑好油后立即回锅裹汁，动作要快",
                        "糖醋类要多加油，成品色泽光亮"
                ),
                List.of(
                        "芡汁太稀 → 挂不住",
                        "回锅太慢 → 食材回软，不酥脆"
                ),
                List.of("里脊", "鸡丁", "鱼块", "虾仁"),
                "先炸后裹汁"
        ));
    }
}
