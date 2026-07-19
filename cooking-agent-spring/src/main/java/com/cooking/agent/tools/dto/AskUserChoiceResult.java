package com.cooking.agent.tools.dto;

import java.util.List;

/**
 * ask_user_choice 工具返回结果
 *
 * 工具在执行时会同时把中断信息写入 {@link com.cooking.agent.tools.HitlContext}
 * 供上层服务在 Graph 调用结束后检测到 interrupt 语义。
 */
public record AskUserChoiceResult(
        boolean interrupt,
        String question,
        List<Choice> options,
        String category,
        String tip
) {
    public record Choice(String value, String label, String description) {}

    public static AskUserChoiceResult interrupt(String question,
                                                List<Choice> options,
                                                String category,
                                                String tip) {
        return new AskUserChoiceResult(true, question, options, category, tip);
    }
}
