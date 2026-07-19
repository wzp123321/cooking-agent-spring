package com.cooking.agent.knowledge;

import java.util.List;

/**
 * TF-IDF 检索结果
 *
 * 对应原 SearchResult。score 保留 2 位小数便于观察。
 */
public record SearchResult(
        KnowledgeDocument document,
        double score,
        List<String> highlights
) {}
