package com.cooking.agent.tools.dto;

import java.util.List;

/**
 * suggest_substitute 工具返回结果
 */
public record SubstituteResult(
        String ingredient,
        String category,
        String reason,
        List<Substitute> substitutes
) {
    public record Substitute(
            String name,
            String ratio,
            String note,
            List<String> bestFor
    ) {}
}
