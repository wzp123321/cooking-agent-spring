package com.cooking.agent.skill;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.core.io.support.ResourcePatternResolver;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Skill 加载器
 *
 * 职责：
 *   1. 启动时扫描 classpath:skills/ 下的所有 .md 文件
 *   2. 解析每份 .md 的结构化元数据（name / trigger / priority / 角色设定 / 回答格式 / 工具）
 *   3. 提供：
 *      - {@link #getAllSkills()}   : 完整 Skill 列表
 *      - {@link #getActiveSkills()} : 高优先级（priority ≥ 阈值）的 Skill 子集
 *      - {@link #buildSystemPromptFragment()} : 把 active skills 的「角色设定 + 回答格式」拼成
 *        一段可注入 ChatClient.defaultSystem 的中段文本
 *
 * 双重角色（对应 skill 在原 Node.js 项目里的作用）：
 *   - **系统提示词注入**：把 ## 角色设定 + ## 回答格式 合并到 LLM system prompt
 *   - **RAG 知识库**：把 ## 全文内容也注册到 KnowledgeIndex，供 search_knowledge 工具检索
 *
 * 复用原项目 skills/*.md 的写法：
 *   ---
 *   ## 元数据
 *   - **name**: xxx
 *   - **trigger**: 关键词 1, 关键词 2
 *   - **priority**: 1-3
 *
 *   ## 角色设定
 *   ...
 *
 *   ## 工具
 *   | 工具名 | 用途 |
 *
 *   ## 回答格式
 *   ...
 *
 *   ## 触发关键词
 *   ...
 */
@Component
public class SkillLoader {

    private static final Logger log = LoggerFactory.getLogger(SkillLoader.class);

    /** skills 目录的 classpath glob（同时支持 jar 内和文件系统） */
    private static final String DEFAULT_PATTERN = "classpath:skills/*.md";

    /** 「角色设定」section 起始 */
    private static final Pattern ROLE_HEAD = Pattern.compile("(?m)^##\\s*角色设定\\s*$");
    /** 「回答格式」section 起始 */
    private static final Pattern FORMAT_HEAD = Pattern.compile("(?m)^##\\s*回答格式\\s*$");
    /** 「工具」section 起始 */
    private static final Pattern TOOL_HEAD = Pattern.compile("(?m)^##\\s*工具\\s*$");
    /** 「元数据」section 起始 */
    private static final Pattern META_HEAD = Pattern.compile("(?m)^##\\s*元数据\\s*$");
    /** 下一个 H2 section 起始（用于切分） */
    private static final Pattern NEXT_H2 = Pattern.compile("(?m)^##\\s+");
    /** YAML frontmatter / 单个 # 标题 */
    private static final Pattern TITLE_HEAD = Pattern.compile("(?m)^#\\s+(.+)$");
    /** "- **key**: value" 单行元数据 */
    private static final Pattern META_LINE = Pattern.compile("^\\s*-\\s*\\*\\*(\\w+)\\*\\*\\s*:\\s*(.+?)\\s*$");

    private final String pattern;
    private final int activePriorityThreshold;
    private final List<Skill> allSkills = new ArrayList<>();

    public SkillLoader(
            @Value("${cooking.skill.location:" + DEFAULT_PATTERN + "}") String pattern,
            @Value("${cooking.skill.active-priority-min:1}") int activePriorityThreshold) {
        this.pattern = pattern;
        this.activePriorityThreshold = activePriorityThreshold;
        reload();
    }

    /**
     * 重新扫描 skills 目录（用于热加载；当前默认启动期调用一次）。
     */
    public synchronized void reload() {
        allSkills.clear();
        ResourcePatternResolver resolver = new PathMatchingResourcePatternResolver();
        try {
            Resource[] resources = resolver.getResources(pattern);
            if (resources.length == 0) {
                log.warn("[Skill] 未找到任何 skill 资源: {}（将使用空列表）", pattern);
                return;
            }
            for (Resource res : resources) {
                String filename = res.getFilename();
                if (filename == null || !filename.endsWith(".md")) continue;
                try {
                    String raw = new String(res.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
                    Skill skill = parse(raw, filename);
                    if (skill != null) {
                        allSkills.add(skill);
                    }
                } catch (IOException e) {
                    log.warn("[Skill] 读取失败 {}: {}", filename, e.getMessage());
                }
            }
            allSkills.sort((a, b) -> Integer.compare(b.priority(), a.priority()));
            log.info("[Skill] 加载完成：{} 份（pattern={}）", allSkills.size(), pattern);
        } catch (IOException e) {
            log.error("[Skill] 扫描失败: {}", e.getMessage(), e);
        }
    }

    /** 全部 skill（已按 priority 降序） */
    public List<Skill> getAllSkills() {
        return Collections.unmodifiableList(allSkills);
    }

    /** 高优先级 skill（priority ≥ threshold），用于 LLM system prompt 注入 */
    public List<Skill> getActiveSkills() {
        List<Skill> out = new ArrayList<>();
        for (Skill s : allSkills) {
            if (s.priority() >= activePriorityThreshold) out.add(s);
        }
        return out;
    }

    /**
     * 把 active skills 的「角色设定 + 回答格式」拼成一段注入 ChatClient.defaultSystem 的文本。
     * 空列表时返回空串。
     */
    public String buildSystemPromptFragment() {
        List<Skill> active = getActiveSkills();
        if (active.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        sb.append("\n\n── Skill 注入（来自 .md 配置文件，启动期加载） ──\n");
        for (Skill s : active) {
            sb.append("\n【").append(s.name()).append("】（priority=").append(s.priority()).append("）\n");
            if (!s.role().isBlank()) {
                sb.append("【角色设定】\n").append(s.role().trim()).append("\n");
            }
            if (!s.format().isBlank()) {
                sb.append("【回答格式】\n").append(s.format().trim()).append("\n");
            }
        }
        return sb.toString();
    }

    /**
     * 把所有 skill 也当作 KnowledgeDocument 注册到 KnowledgeIndex（category=skill）。
     * 返回转换后的文档列表，便于 KnowledgeSeeder 统一 addDocuments。
     */
    public List<com.cooking.agent.knowledge.KnowledgeDocument> toKnowledgeDocuments() {
        List<com.cooking.agent.knowledge.KnowledgeDocument> out = new ArrayList<>();
        for (Skill s : allSkills) {
            String content = s.role() + "\n\n" + s.format() + "\n\n" + s.body();
            out.add(new com.cooking.agent.knowledge.KnowledgeDocument(
                    "skill:" + s.source().replace(".md", ""),
                    s.name(),
                    content,
                    "skill",
                    s.triggers(),
                    s.source()
            ));
        }
        return out;
    }

    // ── 解析逻辑 ───────────────────────────────────────────

    Skill parse(String raw, String filename) {
        if (raw == null || raw.isBlank()) return null;

        // 1) 标题（首个 # 标题）
        String title = Optional.ofNullable(TITLE_HEAD.matcher(raw))
                .map(Matcher::results)
                .map(results -> results.findFirst().map(m -> m.group(1).trim()))
                .flatMap(opt -> opt)
                .orElse(filename.replace(".md", ""));

        // 2) 元数据：name / trigger / priority
        Map<String, String> meta = extractMeta(raw);
        String name = meta.getOrDefault("name", title);
        String triggerStr = meta.getOrDefault("trigger", "");
        int priority = parseIntSafe(meta.get("priority"), 1);
        List<String> triggers = triggerStr.isBlank()
                ? List.of()
                : Arrays.stream(triggerStr.split("[,，、]"))
                        .map(String::trim)
                        .filter(t -> !t.isEmpty())
                        .toList();

        // 3) 角色设定
        String role = extractSection(raw, ROLE_HEAD).trim();

        // 4) 回答格式
        String format = extractSection(raw, FORMAT_HEAD).trim();

        // 5) 工具列表（仅记录名称，便于将来按需激活）
        List<String> tools = extractToolNames(raw);

        // 6) body（去 frontmatter / 标题 / 表格后剩余内容）
        String body = raw
                .replaceAll("(?m)^---[\\s\\S]*?---\\s*", "")
                .replaceAll("(?m)^#.*$", "")
                .replaceAll("(?m)^\\|.*\\|$", "")
                .replaceAll("(?m)^[-*]\\s+", "")
                .replaceAll("`{1,3}[^`]*`{1,3}", "")
                .replaceAll("\\*\\*([^*]+)\\*\\*", "$1")
                .replaceAll("\\[([^\\]]+)\\]\\([^)]+\\)", "$1")
                .trim();

        return new Skill(name, title, priority, triggers, tools, role, format, body, filename);
    }

    /** 提取「## 元数据」块下的 - **key**: value 行 */
    Map<String, String> extractMeta(String raw) {
        Map<String, String> map = new LinkedHashMap<>();
        String metaBlock = extractSection(raw, META_HEAD);
        if (metaBlock.isBlank()) return map;
        for (String line : metaBlock.split("\\R")) {
            Matcher m = META_LINE.matcher(line);
            if (m.find()) {
                map.put(m.group(1), m.group(2));
            }
        }
        return map;
    }

    /**
     * 从 raw 中提取指定 H2 section（标题行到下一个 H2 之间的内容）。
     * 若未找到，返回空串。
     */
    static String extractSection(String raw, Pattern head) {
        if (raw == null) return "";
        Matcher hm = head.matcher(raw);
        if (!hm.find()) return "";
        int start = hm.end();
        Matcher nm = NEXT_H2.matcher(raw);
        int end = raw.length();
        if (nm.find(start)) {
            end = nm.start();
        }
        return raw.substring(start, end).trim();
    }

    /** 从 ## 工具 段里抽取「| 工具名 | 用途 |」表的第一列 */
    List<String> extractToolNames(String raw) {
        String toolBlock = extractSection(raw, TOOL_HEAD);
        if (toolBlock.isBlank()) return List.of();
        List<String> names = new ArrayList<>();
        for (String line : toolBlock.split("\\R")) {
            String t = line.trim();
            if (t.isEmpty() || t.startsWith("|---")) continue;
            if (!t.startsWith("|")) continue;
            // 去掉首尾 |，按 | 切，取第 1 列
            String[] cols = t.replaceAll("^\\|", "").replaceAll("\\|$", "").split("\\|");
            if (cols.length > 0) {
                String name = cols[0].trim();
                if (!name.isEmpty() && !name.contains("工具名") && !name.contains("---")) {
                    names.add(name);
                }
            }
        }
        return names;
    }

    private static int parseIntSafe(String s, int def) {
        if (s == null || s.isBlank()) return def;
        try {
            return Integer.parseInt(s.replaceAll("[^0-9-]", ""));
        } catch (NumberFormatException e) {
            return def;
        }
    }

    // ── DTO ───────────────────────────────────────────────

    /**
     * 单份 skill 配置。
     *
     * @param name     技能名（来自元数据或标题）
     * @param title    原始 H1 标题
     * @param priority 优先级 1-N，数字越大越重要
     * @param triggers 触发关键词
     * @param tools    该 skill 关联的工具名（来自 ## 工具 表格）
     * @param role     角色设定段（注入 system prompt）
     * @param format   回答格式段（注入 system prompt）
     * @param body     全文 body（去掉 frontmatter/标题/表格）
     * @param source   来源 .md 文件名
     */
    public record Skill(
            String name,
            String title,
            int priority,
            List<String> triggers,
            List<String> tools,
            String role,
            String format,
            String body,
            String source
    ) {}
}
