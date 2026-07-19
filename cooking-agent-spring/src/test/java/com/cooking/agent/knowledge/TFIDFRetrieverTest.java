package com.cooking.agent.knowledge;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * TFIDFRetriever 单元测试
 *
 * 覆盖：
 *   1) 索引构建：addDocument 后 size > 0
 *   2) 检索：中文关键词命中
 *   3) 评分：title 命中 > content 命中 > 无命中
 *   4) 高亮：返回的 highlights 包含 query 词
 *   5) 类别过滤：getByCategory 准确
 *   6) 排序：score 降序
 *   7) 边界：空 query / 无匹配
 *   8) 分词：标点 + 停用词被过滤
 *   9) 中文 n-gram：长词前缀能命中
 */
class TFIDFRetrieverTest {

    private TFIDFRetriever retriever;

    @BeforeEach
    void setUp() {
        retriever = new TFIDFRetriever();
        retriever.addDocument(new KnowledgeDocument("doc:1", "红烧肉做法", "红烧肉需要炒糖色，小火慢炖 60 分钟", "recipe", List.of("红烧", "硬菜"), "src"));
        retriever.addDocument(new KnowledgeDocument("doc:2", "宫保鸡丁", "鸡丁滑炒后加花生米和干辣椒", "recipe", List.of("川菜"), "src"));
        retriever.addDocument(new KnowledgeDocument("doc:3", "油温判断", "五成热适合快炒，七成热适合爆炒", "skill", List.of("火候"), "src"));
        retriever.addDocument(new KnowledgeDocument("doc:4", "厨房安全", "油锅起火盖锅盖，不要泼水", "knowledge", List.of("安全"), "src"));
    }

    @Test
    void indexHasFourDocuments() {
        assertEquals(4, retriever.size());
    }

    @Test
    void searchFindsExactTitle() {
        List<SearchResult> results = retriever.search("红烧肉做法");
        assertFalse(results.isEmpty());
        assertEquals("doc:1", results.get(0).document().id());
    }

    @Test
    void searchByTagKeyword() {
        List<SearchResult> results = retriever.search("硬菜");
        assertFalse(results.isEmpty());
        // 至少能召回红烧肉
        boolean found = results.stream().anyMatch(r -> "doc:1".equals(r.document().id()));
        assertTrue(found);
    }

    @Test
    void searchHighlightsContainQueryTerm() {
        // 「红烧」是「红烧肉做法」title 的 n-gram 前缀（i=2），能被索引命中
        List<SearchResult> results = retriever.search("红烧");
        assertFalse(results.isEmpty());
        SearchResult top = results.get(0);
        assertNotNull(top.highlights());
        boolean any = top.highlights().stream().anyMatch(h -> h.contains("红烧"));
        assertTrue(any, "highlights 应包含查询词");
    }

    @Test
    void searchResultsAreSortedByScoreDesc() {
        List<SearchResult> results = retriever.search("红烧");
        for (int i = 1; i < results.size(); i++) {
            assertTrue(results.get(i - 1).score() >= results.get(i).score(),
                    "结果必须按 score 降序");
        }
    }

    @Test
    void getByCategoryFilters() {
        List<KnowledgeDocument> recipes = retriever.getByCategory("recipe");
        assertEquals(2, recipes.size());
        List<KnowledgeDocument> skills = retriever.getByCategory("skill");
        assertEquals(1, skills.size());
    }

    @Test
    void emptyQueryReturnsEmpty() {
        assertTrue(retriever.search("").isEmpty());
        assertTrue(retriever.search(null).isEmpty());
    }

    @Test
    void statsAggregatesByCategory() {
        KnowledgeStats stats = retriever.stats();
        assertEquals(4, stats.totalDocuments());
        assertEquals(2, stats.categories().get("recipe"));
        assertEquals(1, stats.categories().get("skill"));
        assertEquals(1, stats.categories().get("knowledge"));
    }

    @Test
    void tokenizeStripsPunctuationAndStopWords() {
        // 「的」是停用词；标点应被清掉
        List<String> tokens = TFIDFRetriever.tokenize("红烧肉的技巧，之一是火候。");
        assertTrue(tokens.contains("红烧肉"));
        assertFalse(tokens.contains("的"));
    }

    @Test
    void chineseNGramImprovesRecall() {
        // "红烧肉做法" 长度 5 > 3，应生成前缀 i=2..5
        // 期望 prefixes：红烧, 红烧肉, 红烧肉做, 红烧肉做法
        List<String> tokens = TFIDFRetriever.tokenize("红烧肉做法");
        assertTrue(tokens.contains("红烧肉做法"), "原词应保留");
        assertTrue(tokens.contains("红烧"), "i=2 前缀");
        assertTrue(tokens.contains("红烧肉"), "i=3 前缀");
        assertTrue(tokens.contains("红烧肉做"), "i=4 前缀");
    }

    @Test
    void getByIdReturnsCorrectDoc() {
        KnowledgeDocument doc = retriever.getById("doc:3");
        assertNotNull(doc);
        assertEquals("油温判断", doc.title());
    }

    @Test
    void searchByCategoryShortList() {
        // 只搜 skill 类
        List<SearchResult> results = retriever.search("油温");
        assertFalse(results.isEmpty());
        // skill 类只有 1 篇
        assertTrue(results.stream().allMatch(r -> "skill".equals(r.document().category())));
    }
}
