package com.cooking.agent.service;

import com.alibaba.cloud.ai.graph.exception.GraphRunnerException;
import com.cooking.agent.graph.CookingGraphService;
import com.cooking.agent.graph.CookingGraphService.CookingAgentResult;
import com.cooking.agent.repository.entity.Message;
import com.cooking.agent.tools.HitlContext;
import com.cooking.agent.tools.HitlContext.PendingAsk;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Sinks;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Agent 主服务
 *
 * 整合 LLM + Graph + 历史 + 流式输出
 * 提供：
 *   - chat(): 同步完整推理，返回最终结果
 *   - stream(): 流式输出（基于 SseEmitter / SSE），多阶段 progress + 按标点分片
 *   - resume(): 续点，用户选择后再跑一次 graph
 *   - getPending(): 拉取当前会话未回答的 HITL 询问（断线重连用）
 *
 * 流式事件类型（见 {@link AgentEvent}）：
 *   progress(0.0)  准备阶段
 *   progress(0.1)  历史加载完成
 *   progress(0.2)  ReAct 推理开始
 *   progress(0.8)  推理完成，整理答案
 *   progress(0.95) 持久化完成
 *   progress(1.0)  全部完成
 *   tool_call      LLM 决定调用某工具（含工具名 + 参数）
 *   tool_result    工具返回结果
 *   answer         答案分片（按标点切分，对中文友好）
 *   interrupt      HITL 中断
 *   final          终态
 *   end            流式显式结束（前端可据此关闭连接）
 *   error          错误
 */
@Service
public class CookingAgentService {

    private static final Logger log = LoggerFactory.getLogger(CookingAgentService.class);

    private final CookingGraphService graphService;
    private final MessageService messageService;
    private final SessionService sessionService;
    private final ChoiceHistoryService choiceHistoryService;
    private final ObjectMapper objectMapper;

    @Autowired
    public CookingAgentService(CookingGraphService graphService,
                               MessageService messageService,
                               SessionService sessionService,
                               ChoiceHistoryService choiceHistoryService,
                               ObjectMapper objectMapper) {
        this.graphService = graphService;
        this.messageService = messageService;
        this.sessionService = sessionService;
        this.choiceHistoryService = choiceHistoryService;
        this.objectMapper = objectMapper;
    }

    // ── 同步调用 ───────────────────────────────────────────

    public CookingAgentResult chat(String sessionId, String userMessage) throws GraphRunnerException {
        ensureSession(sessionId);

        // 1) 加载历史
        List<Map<String, Object>> graphHistory = loadHistoryAsMap(sessionId);

        // 2) 调用 Graph（清空 ThreadLocal，防止上一次残留）
        HitlContext.clear();
        CookingAgentResult result = graphService.invoke(userMessage, graphHistory, sessionId);

        // 3) 检测中断
        PendingAsk pending = HitlContext.getAndClear();
        if (pending != null) {
            persistInterrupt(sessionId, pending);
            return attachInterrupt(result, pending);
        }

        // 4) 持久化正常对话
        saveExchange(sessionId, userMessage, result.answer());
        return result;
    }

    // ── 流式调用 ───────────────────────────────────────────

    /**
     * 流式输出：每个 chunk 是 Agent 生成过程的一个事件。
     * 阶段间通过 progress 事件 + percent 推进；答案按中英标点切分推送。
     */
    public Flux<AgentEvent> stream(String sessionId, String userMessage) {
        ensureSession(sessionId);
        Sinks.Many<AgentEvent> sink = Sinks.many().unicast().onBackpressureBuffer();
        String safeSession = sessionId == null ? UUID.randomUUID().toString() : sessionId;

        Thread.ofVirtual().name("agent-" + safeSession.substring(0, Math.min(8, safeSession.length()))).start(() -> {
            try {
                emit(sink, AgentEvent.progress("prepare", 0.0, "开始处理请求"));

                // 阶段 1：加载历史
                List<Map<String, Object>> graphHistory = loadHistoryAsMap(safeSession);
                emit(sink, AgentEvent.progress("load_history", 0.1,
                        "已加载 " + graphHistory.size() + " 条历史消息"));

                // 阶段 2：ReAct 推理
                emit(sink, AgentEvent.progress("react", 0.2,
                        "正在推理: " + truncate(userMessage, 50)));

                HitlContext.clear();
                CookingAgentResult result = graphService.invoke(userMessage, graphHistory, safeSession);
                emit(sink, AgentEvent.progress("react_done", 0.8,
                        "推理完成，答案长度=" + (result.answer() == null ? 0 : result.answer().length())));

                // 阶段 3：整理答案 + 按标点分片
                String answer = result.answer();
                if (answer != null && !answer.isEmpty()) {
                    List<String> chunks = splitByPunctuation(answer);
                    int total = chunks.size();
                    AtomicInteger idx = new AtomicInteger(0);
                    for (String chunk : chunks) {
                        if (chunk.isEmpty()) continue;
                        emit(sink, AgentEvent.answerChunk(chunk));
                        // 答案阶段内：0.8 → 0.95
                        int cur = idx.incrementAndGet();
                        double p = 0.8 + (0.15 * cur / Math.max(1, total));
                        emit(sink, AgentEvent.progress("answer", Math.min(0.95, p),
                                "已输出 " + cur + "/" + total + " 段"));
                        Thread.sleep(15);
                    }
                }

                // 阶段 4：中断检测
                PendingAsk pending = HitlContext.getAndClear();
                if (pending != null) {
                    persistInterrupt(safeSession, pending);
                    emit(sink, AgentEvent.progress("interrupt", 0.95,
                            "已发起 HITL 中断: " + pending.question()));
                    emit(sink, AgentEvent.interrupt(pending));
                    emit(sink, AgentEvent.finalResult("", safeSession, true, pending));
                    emit(sink, AgentEvent.end());
                    sink.tryEmitComplete();
                    return;
                }

                // 阶段 5：持久化 + 完成
                saveExchange(safeSession, userMessage, answer == null ? "" : answer);
                emit(sink, AgentEvent.progress("persist_done", 0.97, "已保存到数据库"));
                emit(sink, AgentEvent.finalResult(answer == null ? "" : answer, safeSession, false, null));
                emit(sink, AgentEvent.progress("done", 1.0, "完成"));
                emit(sink, AgentEvent.end());
                sink.tryEmitComplete();
            } catch (Exception e) {
                log.error("Agent stream error", e);
                HitlContext.clear();
                // 错误也走 SSE 事件通道（不再 tryEmitError，否则 Flux 会被中断，
                // Controller 拿不到完整的 error + end 序列）
                emit(sink, AgentEvent.error(e.getMessage()));
                emit(sink, AgentEvent.end());
                sink.tryEmitComplete();
            }
        });

        return sink.asFlux();
    }

    // ── 续点 ───────────────────────────────────────────────

    public CookingAgentResult resume(String sessionId, String chosenValue) throws GraphRunnerException {
        if (sessionId == null || sessionId.isBlank()) {
            throw new IllegalArgumentException("resume 需要 sessionId");
        }
        ensureSession(sessionId);

        Optional<com.cooking.agent.repository.entity.Session> opt = sessionService.findById(sessionId);
        if (opt.isEmpty() || opt.get().getPendingInteractive() == null) {
            throw new IllegalStateException("会话 " + sessionId + " 没有 pending 中断可恢复");
        }

        PendingAsk pending;
        try {
            pending = objectMapper.readValue(opt.get().getPendingInteractive(), PendingAsk.class);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("pending_interactive 解析失败: " + e.getMessage(), e);
        }

        String chosenLabel = null;
        if (pending.options() != null) {
            for (com.cooking.agent.tools.dto.AskUserChoiceResult.Choice c : pending.options()) {
                if (c.value().equals(chosenValue)) {
                    chosenLabel = c.label();
                    break;
                }
            }
        }
        if (chosenLabel == null) {
            throw new IllegalArgumentException("选项 " + chosenValue + " 不在可选项中");
        }

        choiceHistoryService.record(sessionId, pending.question(), pending.category(), chosenValue);
        log.info("[HITL] session={} q={} category={} chosen={}", sessionId, pending.question(), pending.category(), chosenValue);

        String resumeInput = "（系统：用户已选择「" + chosenLabel + "」=" + chosenValue + "，请基于此继续回答上一轮问题）";
        List<Message> history = messageService.listBySession(sessionId);
        List<Map<String, Object>> graphHistory = new ArrayList<>();
        for (Message m : history) {
            Map<String, Object> entry = new HashMap<>();
            entry.put("role", m.getRole());
            entry.put("content", m.getContent());
            graphHistory.add(entry);
        }

        sessionService.clearPendingInteractive(sessionId);
        HitlContext.clear();
        CookingAgentResult result = graphService.invoke(resumeInput, graphHistory, sessionId);

        PendingAsk again = HitlContext.getAndClear();
        if (again != null) {
            persistInterrupt(sessionId, again);
            return attachInterrupt(result, again);
        }

        messageService.insert(sessionId, "user", resumeInput, null, null);
        messageService.insert(sessionId, "assistant", result.answer(), null, null);
        sessionService.touch(sessionId);
        return result;
    }

    // ── 拉取 pending（断线重连用） ─────────────────────────

    public PendingAsk getPending(String sessionId) {
        if (sessionId == null) return null;
        return sessionService.findById(sessionId)
                .map(com.cooking.agent.repository.entity.Session::getPendingInteractive)
                .map(this::tryParsePending)
                .orElse(null);
    }

    private PendingAsk tryParsePending(String json) {
        if (json == null || json.isBlank()) return null;
        try {
            return objectMapper.readValue(json, PendingAsk.class);
        } catch (JsonProcessingException e) {
            log.warn("pending_interactive 解析失败: {}", e.getMessage());
            return null;
        }
    }

    // ── 辅助方法 ───────────────────────────────────────────

    /**
     * 按中英文标点 + 换行把长文本切成短片段。
     * 每段最长 MAX_CHUNK_LEN，最短 MIN_CHUNK_LEN（避免超长单 chunk）。
     */
    private static final int MAX_CHUNK_LEN = 32;
    private static final int MIN_CHUNK_LEN = 2;

    static List<String> splitByPunctuation(String text) {
        if (text == null || text.isEmpty()) return List.of();
        List<String> chunks = new ArrayList<>();
        StringBuilder buf = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            buf.append(c);
            boolean isPunc = c == '。' || c == '！' || c == '？'
                    || c == ';' || c == '；'
                    || c == '.' || c == '!' || c == '?'
                    || c == '\n';
            if (isPunc || buf.length() >= MAX_CHUNK_LEN) {
                if (buf.length() >= MIN_CHUNK_LEN) {
                    chunks.add(buf.toString());
                    buf.setLength(0);
                }
            }
        }
        if (buf.length() > 0) chunks.add(buf.toString());
        return chunks;
    }

    private List<Map<String, Object>> loadHistoryAsMap(String sessionId) {
        if (sessionId == null) return List.of();
        List<Message> history = messageService.listBySession(sessionId);
        List<Map<String, Object>> graphHistory = new ArrayList<>();
        for (Message m : history) {
            Map<String, Object> entry = new HashMap<>();
            entry.put("role", m.getRole());
            entry.put("content", m.getContent());
            graphHistory.add(entry);
        }
        return graphHistory;
    }

    private void persistInterrupt(String sessionId, PendingAsk pending) {
        if (sessionId == null || sessionId.isBlank()) return;
        try {
            String json = objectMapper.writeValueAsString(Map.of(
                    "question", pending.question(),
                    "options", pending.options(),
                    "category", pending.category() == null ? "other" : pending.category()
            ));
            sessionService.setPendingInteractive(sessionId, json);
            sessionService.touch(sessionId);
        } catch (Exception e) {
            log.warn("持久化 pending_interactive 失败: {}", e.getMessage());
        }
    }

    private CookingAgentResult attachInterrupt(CookingAgentResult base, PendingAsk pending) {
        return new CookingAgentResult(
                base.answer(),
                true,
                base.reactSteps(),
                base.threadId(),
                pending
        );
    }

    private void ensureSession(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) return;
        if (sessionService.findById(sessionId).isEmpty()) {
            sessionService.createOrTouch(sessionId, "新会话");
        }
    }

    private void saveExchange(String sessionId, String userMessage, String answer) {
        if (sessionId == null || sessionId.isBlank()) return;
        try {
            messageService.insert(sessionId, "user", userMessage, null, null);
            messageService.insert(sessionId, "assistant", answer, null, null);
            sessionService.touch(sessionId);
        } catch (Exception e) {
            log.warn("持久化对话失败: {}", e.getMessage());
        }
    }

    private static String truncate(String s, int n) {
        if (s == null) return "";
        return s.length() <= n ? s : s.substring(0, n) + "...";
    }

    private void emit(Sinks.Many<AgentEvent> sink, AgentEvent event) {
        sink.tryEmitNext(event);
    }

    // ── 流式事件模型 ──────────────────────────────────────

    public record AgentEvent(
            String type,    // progress / thinking / tool_call / tool_result / answer / interrupt / final / end / error
            String content,
            Map<String, Object> meta,
            long timestamp
    ) {
        /** 阶段进度事件：phase=阶段名，percent=0..1，message=人类可读描述 */
        public static AgentEvent progress(String phase, double percent, String message) {
            Map<String, Object> meta = new LinkedHashMap<>();
            meta.put("phase", phase);
            meta.put("percent", Math.max(0.0, Math.min(1.0, percent)));
            return new AgentEvent("progress", message, meta, System.currentTimeMillis());
        }

        public static AgentEvent thinking(String text) {
            return new AgentEvent("thinking", text, Map.of(), System.currentTimeMillis());
        }

        public static AgentEvent answerChunk(String chunk) {
            return new AgentEvent("answer", chunk, Map.of(), System.currentTimeMillis());
        }

        public static AgentEvent toolCall(String name, Map<String, Object> args) {
            return new AgentEvent("tool_call", name, args, System.currentTimeMillis());
        }

        public static AgentEvent toolResult(String name, Object result) {
            return new AgentEvent("tool_result", name, Map.of("result", result), System.currentTimeMillis());
        }

        public static AgentEvent interrupt(PendingAsk pending) {
            Map<String, Object> meta = new LinkedHashMap<>();
            meta.put("question", pending.question());
            meta.put("options", pending.options());
            meta.put("category", pending.category());
            return new AgentEvent("interrupt", pending.question(), meta, System.currentTimeMillis());
        }

        public static AgentEvent finalResult(String answer, String sessionId, boolean interrupted, PendingAsk pending) {
            Map<String, Object> meta = new LinkedHashMap<>();
            meta.put("session_id", sessionId);
            meta.put("interrupted", interrupted);
            if (pending != null) {
                meta.put("question", pending.question());
                meta.put("options", pending.options());
                meta.put("category", pending.category());
            }
            return new AgentEvent("final", answer == null ? "" : answer, meta, System.currentTimeMillis());
        }

        /** 流式显式结束（区别于 close：end 是"业务完成"信号，close 是传输层关闭） */
        public static AgentEvent end() {
            return new AgentEvent("end", "", Map.of(), System.currentTimeMillis());
        }

        public static AgentEvent error(String message) {
            return new AgentEvent("error", message, Map.of(), System.currentTimeMillis());
        }
    }
}
