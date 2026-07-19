package com.cooking.agent.tools;

import com.cooking.agent.tools.dto.AskUserChoiceResult;
import com.cooking.agent.tools.dto.AskUserChoiceResult.Choice;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * ask_user_choice — HITL 中断工具
 *
 * 对应原 cooking-agent/src/tools/ask.ts
 *
 * LLM 在以下场景会调用本工具触发中断：
 *   - 用户问题过于模糊，需要澄清（"随便做点"）
 *   - 多意图/多菜品选择
 *   - 个性化偏好需要明确（口味、人数、禁忌）
 *
 * 实现要点：
 *   - 返回的 AskUserChoiceResult 会被序列化为 tool message，LLM 看到后
 *     通常会再生成一段"请选择 A 还是 B"的自然语言提示。
 *   - 同时把 question/options 写入 HitlContext（ThreadLocal），
 *     供 CookingAgentService 在 invoke 结束后识别为 interrupt 事件。
 *   - 工具不做任何业务校验，只做必要裁剪（options 数量 2-6）。
 */
@Component
public class AskUserChoiceTool {

    public static final String TOOL_NAME = "ask_user_choice";

    @Tool(name = TOOL_NAME,
            description = "当用户问题模糊或需要确认偏好时使用，调用本工具向用户提问并暂停推理。"
                    + "例如：用户说\"想吃点好的\"，可以询问\"想吃清淡还是重口？\"。"
                    + "也适用于询问用餐人数、辣度容忍度、忌口、菜系偏好等可枚举的选择。"
                    + "选项数量控制在 2-6 个，每个选项必须有 value（机器可读）和 label（人类可读）。")
    public AskUserChoiceResult askUserChoice(
            @ToolParam(description = "向用户提出的问题，例如：\"你偏好哪种口味？\"") String question,
            @ToolParam(description = "选项列表，每个选项是一个对象，含 value（机器值）和 label（显示文本）"
                    + "例如：[{\"value\":\"spicy\",\"label\":\"重辣\"},{\"value\":\"mild\",\"label\":\"清淡\"}]")
                    List<Choice> options,
            @ToolParam(required = false, description = "问题类别，便于后续做个性化推荐统计：taste/spice/dish/diet/cuisine/people/other") String category,
            @ToolParam(required = false, description = "可选的提示文案，前端会作为补充说明展示") String tip
    ) {
        // 1) 裁剪 options：2-6 个，丢弃空白 / 缺字段的
        List<Choice> normalized = new ArrayList<>();
        if (options != null) {
            for (Choice c : options) {
                if (c == null) continue;
                String v = c.value();
                String l = c.label();
                if (v == null || v.isBlank() || l == null || l.isBlank()) continue;
                normalized.add(new Choice(v.trim(), l.trim(),
                        c.description() == null ? null : c.description().trim()));
            }
        }
        if (normalized.size() < 2) {
            // 至少要 2 个选项，否则不能成为有效的中断
            throw new IllegalArgumentException(
                    "ask_user_choice 需要至少 2 个有效选项（value + label 非空），当前=" + normalized.size());
        }
        if (normalized.size() > 6) {
            normalized = new ArrayList<>(normalized.subList(0, 6));
        }

        String cat = (category == null || category.isBlank()) ? "other" : category.trim();

        // 2) 写入 ThreadLocal，供上层服务检测中断语义
        HitlContext.set(new HitlContext.PendingAsk(question, normalized, cat, null));

        // 3) 返回结果（同时给 LLM 一段"请你回应"的提示）
        return AskUserChoiceResult.interrupt(question, normalized, cat, tip);
    }
}
