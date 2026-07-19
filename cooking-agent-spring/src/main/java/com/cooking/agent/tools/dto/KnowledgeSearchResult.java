package com.cooking.agent.tools.dto;

import java.util.List;

/**
 * search_knowledge 工具返回结果
 */
public record KnowledgeSearchResult(
        String query,
        Integer totalResults,
        List<KnowledgeHit> results
) {
    public record KnowledgeHit(
            String title,
            String category,
            Double score,
            String content,
            List<String> highlights,
            List<String> tags
    ) {}
}
