package com.cooking.agent.knowledge;

import java.util.List;

/**
 * 知识库抽象接口
 *
 * 屏蔽底层实现（TF-IDF / 后续可换向量检索 / Elasticsearch）。
 * search() 返回按相关度降序的 topK 结果。
 */
public interface KnowledgeBase {
    List<SearchResult> search(String query, int topK);
    default List<SearchResult> search(String query) { return search(query, 5); }

    KnowledgeDocument getById(String id);
    List<KnowledgeDocument> getByCategory(String category);

    /** 当前已索引文档数 */
    int size();

    /** 索引统计：总文档数 + 各 category 数量 */
    KnowledgeStats stats();
}
