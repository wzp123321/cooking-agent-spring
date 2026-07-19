package com.cooking.agent.knowledge;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * TF-IDF 全文检索器
 *
 * 对应原 cooking-agent/src/knowledge/retriever.ts 的 TFIDFRetriever。
 *
 * 实现要点：
 *   1. 分词：转小写 → 去 Markdown 符号 + 中英文标点 → 空格分词
 *   2. 中文友好：对长度 &gt; 3 的词生成 n-gram 前缀子串，提升召回
 *   3. 倒排索引：term → {docFreq, postings: [{docId, termFreq}]}
 *   4. 评分：score = Σ tf(t,d) · idf(t)
 *      - tf  = log(1 + freq)   （log 归一）
 *      - idf = log((N+1)/(df+1)) + 1   （平滑）
 *
 * 复杂度：search() = O(|queryTerms| · avg(postings))
 */
public class TFIDFRetriever implements KnowledgeBase {

    private static final Logger log = LoggerFactory.getLogger(TFIDFRetriever.class);

    private static final Set<String> STOP_WORDS = new HashSet<>(List.of(
            // 英文
            "the", "is", "at", "which", "on", "a", "an", "and", "or", "but",
            "in", "with", "for", "of", "to", "from", "by", "as", "be", "are",
            "was", "were", "been", "being", "have", "has", "had", "do", "does",
            "did", "will", "would", "could", "should", "may", "might", "can",
            "shall", "you", "your", "we", "our", "they", "them", "their",
            "this", "that", "these", "those", "it", "its", "not", "no", "so",
            "if", "then", "than", "too", "very", "just", "about", "also",
            // 中文
            "的", "了", "在", "是", "我", "有", "和", "就", "不", "人", "都", "一",
            "一个", "上", "也", "很", "到", "说", "要", "去", "你", "会", "着",
            "没有", "看", "好", "自己", "这", "他", "她", "它", "们", "那", "些",
            "什么", "怎么", "如何", "哪个", "为什么", "可以", "这个", "那个"
    ));

    private static final Pattern MD_NOISE = Pattern.compile("[#*_`~>|\\[\\](){}]");
    private static final Pattern ZH_PUNCT  = Pattern.compile("[，。！？；：\"\"''、）《》【】\\n\\r]");
    private static final Pattern WS        = Pattern.compile("\\s+");
    private static final Pattern SENTENCE  = Pattern.compile("[。！？\\n]");

    /** 倒排索引 */
    private final Map<String, TermIndex> index = new HashMap<>();
    /** docId → Document */
    private final Map<String, KnowledgeDocument> documents = new LinkedHashMap<>();
    private int totalDocs = 0;

    private record TermIndex(int docFreq, List<Posting> postings) {}
    private record Posting(String docId, int termFreq) {}

    // ── 索引构建 ───────────────────────────────────────────

    public void addDocument(KnowledgeDocument doc) {
        if (doc == null || doc.id() == null) return;
        documents.put(doc.id(), doc);
        totalDocs++;

        List<String> terms = tokenize(doc.corpus());
        Map<String, Integer> termCounts = new HashMap<>();
        for (String t : terms) {
            termCounts.merge(t, 1, Integer::sum);
        }

        for (Map.Entry<String, Integer> e : termCounts.entrySet()) {
            String term = e.getKey();
            int freq = e.getValue();
            TermIndex existing = index.get(term);
            if (existing == null) {
                List<Posting> posts = new ArrayList<>();
                posts.add(new Posting(doc.id(), freq));
                index.put(term, new TermIndex(1, posts));
            } else {
                List<Posting> posts = new ArrayList<>(existing.postings());
                posts.add(new Posting(doc.id(), freq));
                index.put(term, new TermIndex(existing.docFreq() + 1, posts));
            }
        }
    }

    public void addDocuments(List<KnowledgeDocument> docs) {
        for (KnowledgeDocument d : docs) addDocument(d);
    }

    public int size() { return totalDocs; }

    // ── 检索 ───────────────────────────────────────────────

    @Override
    public List<SearchResult> search(String query, int topK) {
        if (query == null || query.isBlank()) return List.of();
        List<String> queryTerms = tokenize(query);
        if (queryTerms.isEmpty()) return List.of();

        Map<String, Double> scores = new HashMap<>();
        for (String term : queryTerms) {
            TermIndex entry = index.get(term);
            if (entry == null) continue;

            double idf = Math.log((double) (totalDocs + 1) / (entry.docFreq() + 1)) + 1.0;
            for (Posting p : entry.postings()) {
                double tf = Math.log(p.termFreq() + 1.0);
                scores.merge(p.docId(), tf * idf, Double::sum);
            }
        }

        List<SearchResult> results = new ArrayList<>();
        for (Map.Entry<String, Double> e : scores.entrySet()) {
            KnowledgeDocument doc = documents.get(e.getKey());
            if (doc == null) continue;
            List<String> highlights = extractHighlights(doc.content(), queryTerms, 3);
            double score = Math.round(e.getValue() * 100.0) / 100.0;
            results.add(new SearchResult(doc, score, highlights));
        }

        results.sort(Comparator.comparingDouble(SearchResult::score).reversed());
        if (results.size() > topK) {
            results = new ArrayList<>(results.subList(0, topK));
        }
        return results;
    }

    @Override
    public KnowledgeDocument getById(String id) {
        return documents.get(id);
    }

    @Override
    public List<KnowledgeDocument> getByCategory(String category) {
        List<KnowledgeDocument> out = new ArrayList<>();
        for (KnowledgeDocument d : documents.values()) {
            if (category == null || category.equals(d.category())) {
                out.add(d);
            }
        }
        return out;
    }

    @Override
    public KnowledgeStats stats() {
        Map<String, Integer> byCat = new HashMap<>();
        for (KnowledgeDocument d : documents.values()) {
            byCat.merge(d.category(), 1, Integer::sum);
        }
        return new KnowledgeStats(totalDocs, byCat);
    }

    // ── 分词器 ────────────────────────────────────────────

    /**
     * 分词：清理 + 空格切分 + 停用词过滤 + 中文 n-gram 前缀
     */
    static List<String> tokenize(String text) {
        if (text == null || text.isBlank()) return List.of();
        String cleaned = text.toLowerCase(Locale.ROOT)
                .replaceAll(MD_NOISE.pattern(), " ")
                .replaceAll(ZH_PUNCT.pattern(), " ")
                .replaceAll(WS.pattern(), " ")
                .trim();
        if (cleaned.isEmpty()) return List.of();

        String[] words = cleaned.split(" ");
        List<String> result = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (String word : words) {
            if (word.length() < 2) continue;
            if (STOP_WORDS.contains(word)) continue;
            if (seen.add(word)) {
                result.add(word);
                // 中文 n-gram：对长度 > 3 的词生成前缀子串
                if (word.length() > 3) {
                    for (int i = 2; i <= word.length(); i++) {
                        String prefix = word.substring(0, i);
                        if (seen.add(prefix)) result.add(prefix);
                    }
                }
            }
        }
        return result;
    }

    /**
     * 从内容中按中文标点切句，挑选包含查询词最多的 topN 句作为 highlight
     */
    static List<String> extractHighlights(String content, List<String> queryTerms, int maxHighlights) {
        if (content == null || content.isEmpty() || queryTerms == null || queryTerms.isEmpty()) {
            return List.of();
        }
        String[] sentences = SENTENCE.split(content);
        record Scored(String sentence, int score) {}
        List<Scored> scored = new ArrayList<>();
        for (String s : sentences) {
            String trimmed = s.trim();
            if (trimmed.length() < 5) continue;
            String lower = trimmed.toLowerCase(Locale.ROOT);
            int sc = 0;
            for (String term : queryTerms) {
                if (lower.contains(term)) sc++;
            }
            if (sc > 0) scored.add(new Scored(trimmed, sc));
        }
        scored.sort((a, b) -> Integer.compare(b.score(), a.score()));
        List<String> out = new ArrayList<>();
        for (int i = 0; i < Math.min(maxHighlights, scored.size()); i++) {
            out.add(scored.get(i).sentence());
        }
        return out;
    }

    /** 调试用：dump 当前索引摘要 */
    public String describe() {
        return "TFIDFRetriever{docs=" + totalDocs + ", terms=" + index.size()
                + ", categories=" + stats().categories() + "}";
    }

    /** 测试用：暴露索引快照 */
    Map<String, TermIndex> indexView() { return index; }
}
