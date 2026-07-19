package com.cooking.agent.knowledge;

import java.util.List;

/**
 * 知识库文档
 *
 * 对应原 cooking-agent/src/knowledge/types.ts 的 KnowledgeDocument。
 *
 * 字段约定：
 *   - id       全局唯一（"recipe:红烧肉" / "skill:diet" / "knowledge:0"）
 *   - category 大类（recipe / skill / knowledge）
 *   - tags     检索 trigger 词
 *   - source   来源路径（便于调试）
 */
public record KnowledgeDocument(
        String id,
        String title,
        String content,
        String category,
        List<String> tags,
        String source
) {
    /** 合并 title + content + tags 形成索引语料 */
    public String corpus() {
        return title + " " + content + " " + String.join(" ", tags == null ? List.of() : tags);
    }
}
