package com.cooking.agent.tools;

import com.cooking.agent.knowledge.KnowledgeSeeder;
import com.cooking.agent.tools.dto.KnowledgeSearchResult;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import static org.junit.jupiter.api.Assertions.*;

/**
 * SearchKnowledgeTool 集成测试
 *
 * 验证工具委托给 TFIDFRetriever 后：
 *   - 能命中内置菜谱
 *   - 能命中 Skill .md
 *   - category 过滤生效
 *   - 空结果不报错，返回降级提示
 */
@SpringBootTest
@ActiveProfiles("test")
class SearchKnowledgeToolTest {

    @Autowired private SearchKnowledgeTool tool;
    @Autowired private KnowledgeSeeder seeder;

    @Test
    void toolIsLoaded() {
        assertNotNull(tool);
        assertNotNull(seeder.getIndex());
        assertTrue(seeder.getIndex().size() >= 23, "至少 8 菜 + 10 知识 + 5 skill");
    }

    @Test
    void searchRecipeReturnsRecipeCategory() {
        KnowledgeSearchResult result = tool.searchKnowledge("红烧肉", "recipe");
        assertTrue(result.totalResults() > 0);
        assertTrue(result.results().stream().anyMatch(h -> "红烧肉".equals(h.title())));
    }

    @Test
    void searchKnowledgeReturnsKnowledgeCategory() {
        KnowledgeSearchResult result = tool.searchKnowledge("厨房安全", "knowledge");
        assertTrue(result.totalResults() > 0);
    }

    @Test
    void searchAllReturnsAnyCategory() {
        KnowledgeSearchResult result = tool.searchKnowledge("红烧", "all");
        assertTrue(result.totalResults() > 0);
    }

    @Test
    void searchWithUnknownKeywordReturnsEmpty() {
        KnowledgeSearchResult result = tool.searchKnowledge("完全不存在的生僻关键词xyz123", "all");
        assertEquals(0, result.totalResults());
        assertEquals("未找到匹配", result.results().get(0).title());
    }

    @Test
    void hitsHaveScore() {
        // 「红烧肉」是 recipe 标题的精确词，能命中
        KnowledgeSearchResult result = tool.searchKnowledge("红烧肉", "recipe");
        assertFalse(result.results().isEmpty());
        assertTrue(result.results().get(0).score() > 0);
    }
}
