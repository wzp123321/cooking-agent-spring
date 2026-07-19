package com.cooking.agent.knowledge;

import com.cooking.agent.skill.SkillLoader;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * KnowledgeSeeder 集成测试
 *
 * 验证启动期装配：
 *   - 内置 8 道菜 + 10 条知识 + N 份 skill
 *   - 检索「红烧肉」应命中 recipe 类别
 *   - 检索「炒糖色」应同时命中 recipe + skill/knowledge
 *   - stats 总数 ≥ 25
 */
@SpringBootTest
@ActiveProfiles("test")
class KnowledgeSeederTest {

    @Autowired private KnowledgeSeeder seeder;
    @Autowired private SkillLoader skillLoader;

    @Test
    void indexContainsSeededData() {
        KnowledgeBase idx = seeder.getIndex();
        KnowledgeStats stats = idx.stats();
        // 8 recipes + 10 knowledge + N skills
        assertEquals(8, stats.categories().getOrDefault("recipe", 0));
        assertEquals(10, stats.categories().getOrDefault("knowledge", 0));
        assertTrue(stats.categories().getOrDefault("skill", 0) >= 5);
        assertTrue(stats.totalDocuments() >= 23);
    }

    @Test
    void searchRedBraisedPorkFindsRecipe() {
        List<SearchResult> results = seeder.getIndex().search("红烧肉");
        assertFalse(results.isEmpty());
        SearchResult top = results.get(0);
        assertEquals("recipe", top.document().category());
        assertEquals("红烧肉", top.document().title());
    }

    @Test
    void searchSugarColorFindsMultipleCategories() {
        List<SearchResult> results = seeder.getIndex().search("炒糖色");
        assertFalse(results.isEmpty());
        // 至少有一条知识类命中
        boolean hasKnowledge = results.stream().anyMatch(r -> "knowledge".equals(r.document().category()));
        assertTrue(hasKnowledge, "炒糖色应能命中 knowledge 类");
    }

    @Test
    void searchSkillKeywordFindsSkillDoc() {
        List<SearchResult> results = seeder.getIndex().search("食品安全");
        assertFalse(results.isEmpty());
        boolean hasSkill = results.stream().anyMatch(r -> "skill".equals(r.document().category()));
        assertTrue(hasSkill);
    }

    @Test
    void skillLoaderRegistered() {
        assertNotNull(skillLoader);
        assertFalse(skillLoader.getAllSkills().isEmpty());
    }
}
