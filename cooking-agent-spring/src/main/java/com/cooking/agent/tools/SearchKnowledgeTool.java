package com.cooking.agent.tools;

import com.cooking.agent.knowledge.KnowledgeBase;
import com.cooking.agent.knowledge.KnowledgeDocument;
import com.cooking.agent.knowledge.KnowledgeSeeder;
import com.cooking.agent.knowledge.SearchResult;
import com.cooking.agent.tools.dto.KnowledgeSearchResult;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * search_knowledge — 烹饪知识库搜索工具
 *
 * 对应原 cooking-agent/src/tools/knowledge.ts。
 *
 * P7 重构：
 *   - 替换原内置硬编码 10 条为 {@link KnowledgeBase}（TFIDFRetriever）
 *   - 数据源 = 内置 8 道菜 + 内置 10 条知识 + 7 份 .md Skill（共 25+ 文档）
 *   - 评分：TF-IDF 倒排索引 + 中文 n-gram
 *   - Highlights：抽取包含查询词最多的前 3 句
 */
@Component
public class SearchKnowledgeTool {

    public static final String TOOL_NAME = "search_knowledge";

    private final KnowledgeBase index;

    public SearchKnowledgeTool(KnowledgeSeeder seeder) {
        this.index = seeder.getIndex();
    }

    @Tool(name = TOOL_NAME,
            description = "搜索烹饪知识库（菜谱 / 烹饪技巧 / 食材知识 / 技能指南）。" +
                    "当用户询问具体菜谱做法、烹饪技巧、食材处理方法、调味知识、厨房安全等问题时使用。" +
                    "支持中英文混合查询，会返回 TF-IDF 评分排序的 top-5 结果。")
    public KnowledgeSearchResult searchKnowledge(
            @ToolParam(description = "搜索关键词，如：红烧肉、炒糖色、油温判断、刀工、食材保鲜") String query,
            @ToolParam(required = false, description = "搜索范围：recipe(菜谱)/skill(技能指南)/knowledge(烹饪知识)/all(全部)，默认all") String category
    ) {
        String cat = (category == null || category.isBlank()) ? "all" : category.toLowerCase();
        List<SearchResult> raw = index.search(query, 10);
        // 类别过滤
        List<SearchResult> filtered = new ArrayList<>();
        for (SearchResult r : raw) {
            if ("all".equals(cat) || cat.equals(r.document().category())) {
                filtered.add(r);
                if (filtered.size() >= 5) break;
            }
        }

        if (filtered.isEmpty()) {
            return new KnowledgeSearchResult(query, 0, List.of(
                    new KnowledgeSearchResult.KnowledgeHit(
                            "未找到匹配",
                            cat, 0.0,
                            "未找到与「" + query + "」相关的知识，请尝试更具体的关键词。",
                            List.of(), List.of())
            ));
        }

        List<KnowledgeSearchResult.KnowledgeHit> hits = new ArrayList<>();
        for (SearchResult r : filtered) {
            KnowledgeDocument d = r.document();
            String snippet = d.content().length() > 500
                    ? d.content().substring(0, 500) + "…"
                    : d.content();
            hits.add(new KnowledgeSearchResult.KnowledgeHit(
                    d.title(),
                    d.category(),
                    r.score(),
                    snippet,
                    r.highlights(),
                    d.tags()
            ));
        }
        return new KnowledgeSearchResult(query, hits.size(), hits);
    }
}
