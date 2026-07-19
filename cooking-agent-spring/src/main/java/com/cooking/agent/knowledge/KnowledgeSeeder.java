package com.cooking.agent.knowledge;

import com.cooking.agent.skill.SkillLoader;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 知识库启动期装配
 *
 * 在 Spring 容器初始化完成后，把 4 类文档装入 TFIDFRetriever：
 *   1. 内置菜谱（8 道）
 *   2. 内置烹饪知识（10 条）
 *   3. SkillLoader 加载的 .md（来自 classpath:skills/）
 *
 * 暴露单例 {@link #getIndex()} 给 SearchKnowledgeTool 等下游使用。
 */
@Component
public class KnowledgeSeeder {

    private static final Logger log = LoggerFactory.getLogger(KnowledgeSeeder.class);

    private final SkillLoader skillLoader;
    private final TFIDFRetriever index = new TFIDFRetriever();

    public KnowledgeSeeder(SkillLoader skillLoader) {
        this.skillLoader = skillLoader;
    }

    @PostConstruct
    public void seed() {
        // 1) 内置菜谱
        List<KnowledgeDocument> recipeDocs = new ArrayList<>();
        for (RecipeSeedData.Recipe r : RecipeSeedData.RECIPES) {
            String content = String.join("\n",
                    "菜名：" + r.name(),
                    "分类：" + r.category(),
                    "难度：" + r.difficulty(),
                    "耗时：" + r.time(),
                    "食材：" + String.join("、", r.ingredients()),
                    "步骤：" + joinSteps(r.steps()),
                    "小贴士：" + String.join(" ", r.tips())
            );
            List<String> tags = new ArrayList<>();
            tags.add(r.category());
            tags.add(r.difficulty());
            for (String ing : r.ingredients()) {
                String first = ing.split("\\d")[0].trim();
                if (!first.isEmpty()) tags.add(first);
            }
            recipeDocs.add(new KnowledgeDocument(
                    "recipe:" + r.name(),
                    r.name(),
                    content,
                    "recipe",
                    tags,
                    "内置菜谱库"
            ));
        }
        index.addDocuments(recipeDocs);
        log.info("[Knowledge] 内置菜谱 {} 道", recipeDocs.size());

        // 2) 内置烹饪知识
        List<KnowledgeDocument> knowledgeDocs = new ArrayList<>();
        int i = 0;
        for (KnowledgeSeedData.Knowledge k : KnowledgeSeedData.ENTRIES) {
            knowledgeDocs.add(new KnowledgeDocument(
                    "knowledge:" + (i++),
                    k.title(),
                    k.content(),
                    "knowledge",
                    k.tags(),
                    "内置烹饪知识库"
            ));
        }
        index.addDocuments(knowledgeDocs);
        log.info("[Knowledge] 内置知识 {} 条", knowledgeDocs.size());

        // 3) Skills（来自 .md）
        List<KnowledgeDocument> skillDocs = skillLoader.toKnowledgeDocuments();
        index.addDocuments(skillDocs);
        log.info("[Knowledge] 注入 Skill {} 份", skillDocs.size());

        KnowledgeStats stats = index.stats();
        log.info("[Knowledge] 📚 初始化完成：{} 篇文档，分类 {}",
                stats.totalDocuments(), stats.categories());
    }

    private static String joinSteps(List<String> steps) {
        StringBuilder sb = new StringBuilder();
        for (int j = 0; j < steps.size(); j++) {
            if (j > 0) sb.append(' ');
            sb.append(j + 1).append(". ").append(steps.get(j));
        }
        return sb.toString();
    }

    public KnowledgeBase getIndex() { return index; }
}
