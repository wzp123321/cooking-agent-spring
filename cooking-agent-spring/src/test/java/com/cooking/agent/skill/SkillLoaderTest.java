package com.cooking.agent.skill;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * SkillLoader 单元测试
 *
 * 覆盖：
 *   1) 解析单份 .md 文本：name / trigger / priority
 *   2) 解析「## 角色设定」section
 *   3) 解析「## 回答格式」section
 *   4) 解析「## 工具」section 中的工具名列表
 *   5) 空 / 非法输入
 */
class SkillLoaderTest {

    private final SkillLoader loader = new SkillLoader(
            "classpath:skills/*.md", 1);

    @Test
    void parsesAllResourceSkills() {
        // 测试环境下 resources/skills/ 应有 7 份
        List<SkillLoader.Skill> all = loader.getAllSkills();
        assertFalse(all.isEmpty(), "应加载到至少 1 份 skill");
        assertTrue(all.size() >= 5, "应加载到 5+ 份 skill（diet/nutrition/recipe/safety/substitute/suggest/technique）");
    }

    @Test
    void skillsAreSortedByPriorityDesc() {
        List<SkillLoader.Skill> all = loader.getAllSkills();
        for (int i = 1; i < all.size(); i++) {
            assertTrue(all.get(i - 1).priority() >= all.get(i).priority(),
                    "skill 应按 priority 降序排序");
        }
    }

    @Test
    void activeSkillsFilterByPriority() {
        List<SkillLoader.Skill> active = loader.getActiveSkills();
        assertTrue(active.stream().allMatch(s -> s.priority() >= 1));
    }

    @Test
    void systemPromptFragmentContainsSections() {
        String fragment = loader.buildSystemPromptFragment();
        if (loader.getActiveSkills().isEmpty()) {
            assertEquals("", fragment);
            return;
        }
        assertTrue(fragment.contains("Skill 注入"));
        assertTrue(fragment.contains("【角色设定】"));
        assertTrue(fragment.contains("【回答格式】"));
    }

    @Test
    void parsesInlineMarkdown() {
        String md = """
                # 测试技能

                ## 元数据

                - **name**: test-skill
                - **trigger**: 关键词A, 关键词B
                - **priority**: 5

                ---

                ## 角色设定

                这是一段角色设定。

                ## 工具

                | 工具名 | 用途 |
                |--------|------|
                | alpha  | 第一个工具 |
                | beta   | 第二个工具 |

                ## 回答格式

                ```
                【模板】xxx
                ```
                """;
        SkillLoader.Skill s = loader.parse(md, "test.md");
        assertNotNull(s);
        assertEquals("test-skill", s.name());
        assertEquals(5, s.priority());
        assertEquals(2, s.triggers().size());
        assertTrue(s.triggers().contains("关键词A"));
        assertTrue(s.tools().contains("alpha"));
        assertTrue(s.tools().contains("beta"));
        assertTrue(s.role().contains("角色设定"));
        assertTrue(s.format().contains("模板"));
    }

    @Test
    void extractMetaReadsAllKeyValueLines() {
        String md = """
                ## 元数据

                - **name**: foo
                - **trigger**: a, b, c
                - **priority**: 2

                ---
                ## 角色设定

                dummy
                """;
        Map<String, String> meta = loader.extractMeta(md);
        assertEquals("foo", meta.get("name"));
        assertEquals("a, b, c", meta.get("trigger"));
        assertEquals("2", meta.get("priority"));
    }

    @Test
    void extractSectionUntilNextH2() {
        String md = """
                # T
                ## A
                A-body
                ## B
                B-body
                ## C
                C-body
                """;
        String a = SkillLoader.extractSection(md, java.util.regex.Pattern.compile("(?m)^##\\s*A\\s*$"));
        assertEquals("A-body", a.trim());
    }

    @Test
    void toKnowledgeDocumentsAssignsCategory() {
        List<com.cooking.agent.knowledge.KnowledgeDocument> docs = loader.toKnowledgeDocuments();
        assertTrue(docs.stream().allMatch(d -> "skill".equals(d.category())));
        assertTrue(docs.stream().allMatch(d -> d.id().startsWith("skill:")));
    }

    @Test
    void emptyMarkdownReturnsNull() {
        assertNull(loader.parse("", "empty.md"));
        assertNull(loader.parse(null, "null.md"));
    }

    @Test
    void handlesZeroPriority() {
        String md = """
                # Z
                ## 元数据
                - **priority**: 0（最高）
                """;
        SkillLoader.Skill s = loader.parse(md, "z.md");
        assertNotNull(s);
        assertEquals(0, s.priority());
    }
}
