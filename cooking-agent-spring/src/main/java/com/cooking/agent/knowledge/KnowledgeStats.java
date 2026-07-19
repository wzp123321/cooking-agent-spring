package com.cooking.agent.knowledge;

import java.util.Map;

/**
 * 知识库统计信息
 */
public record KnowledgeStats(int totalDocuments, Map<String, Integer> categories) {}
