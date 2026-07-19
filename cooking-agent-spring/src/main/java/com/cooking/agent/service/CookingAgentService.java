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

/**
 * Agent 主服务
 *
 * 整合 LLM + Graph + 历史 + 流式输出
 * 提供：
 *   - chat(): 同步完整推理，返回最终结果
 *   - stream(): 流式输出（基于 SseEmitter / SSE），含 thinking / answer / interrupt / final
 *   - resume(): 续点，用户选择后再跑一次 graph
 *   - getPending(): 拉取当前会话未回答的 HITL 询问（断线重连用）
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
     * 流式输出：每个 chunk 是 Agent 生成过程的一个事件
     * event types: thinking / tool_call / tool_result / answer / interrupt / final / error
     *
     * interrupt 事件会先于 final 发出，前端看到后应停止等待 answer，
     * 弹出选择 UI；用户选择后再调 POST /api/chat/resume。
     */
    public Flux<AgentEvent> stream(String sessionId, String userMessage) {
        ensureSession(sessionId);
        Sinks.Many<AgentEvent> sink = Sinks.many().unicast().onBackpressureBuffer();
        String safeSession = sessionId == null ? UUID.randomUUID().toString() : sessionId;

        Thread.ofVirtual().name("agent-" + safeSession.substring(0, Math.min(8, safeSession.length()))).start(() -> {
            StringBuilder finalAnswer = new StringBuilder();
            try {
                emit(sink, AgentEvent.thinking("开始理解问题..."));

                List<Map<String, Object>> graphHistory = loadHistoryAsMap(safeSession);

                emit(sink, AgentEvent.thinking("正在推理: " + truncate(userMessage, 50)));

                HitlContext.clear();
                CookingAgentResult result = graphService.invoke(userMessage, graphHistory, safeSession);
                finalAnswer.append(result.answer());

                // 分片推送 answer
                String answer = result.answer();
                if (answer != null && !answer.isEmpty()) {
                    int chunkSize = Math.max(1, answer.length() / 20);
                    for (int i = 0; i < answer.length(); i += chunkSize) {
                        int end = Math.min(answer.length(), i + chunkSize);
                        emit(sink, AgentEvent.answerChunk(answer.substring(i, end)));
                        Thread.sleep(20);
                    }
                }

                // 中断检测：若 ask_user_choice 工具被调用，发送 interrupt 事件
                PendingAsk pending = HitlContext.getAndClear();
                if (pending != null) {
                    persistInterrupt(safeSession, pending);
                    emit(sink, AgentEvent.interrupt(pending));
                    // 中断状态：不持久化 LLM 包装的"请选择"文本，避免污染历史
                    emit(sink, AgentEvent.finalResult("", safeSession, true, pending));
                    sink.tryEmitComplete();
                    return;
                }

                // 正常完成
                saveExchange(safeSession, userMessage, finalAnswer.toString());
                emit(sink, AgentEvent.finalResult(result.answer(), safeSession, false, null));
                sink.tryEmitComplete();
            } catch (Exception e) {
                log.error("Agent stream error", e);
                HitlContext.clear();
                emit(sink, AgentEvent.error(e.getMessage()));
                sink.tryEmitError(e);
            }
        });

        return sink.asFlux();
    }

    // ── 续点 ───────────────────────────────────────────────

    /**
     * 用户在 HITL 中断后做出选择，重新触发一次推理。
     *
     * 实现思路：
     *   - 读 pending_interactive，校验 chosenValue 在 options 范围内
     *   - 把"我选择 X"作为新 user message 写入 history
     *   - 在 choice_history 里落库用于个性化推荐
     *   - 清空 pending_interactive
     *   - 重新调用 graph
     */
    public CookingAgentResult resume(String sessionId, String chosenValue) throws GraphRunnerException {
        if (sessionId == null || sessionId.isBlank()) {
            throw new IllegalArgumentException("resume 需要 sessionId");
        }
        ensureSession(sessionId);

        // 1) 读取 pending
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

        // 2) 校验 chosenValue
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

        // 3) 记录用户选择（驱动个性化推荐）
        choiceHistoryService.record(sessionId, pending.question(), pending.category(), chosenValue);
        log.info("[HITL] session={} q={} category={} chosen={}", sessionId, pending.question(), pending.category(), chosenValue);

        // 4) 构造续点输入：把"我选择 X"作为新的 user message
        String resumeInput = "（系统：用户已选择「" + chosenLabel + "」=" + chosenValue + "，请基于此继续回答上一轮问题）";
        List<Message> history = messageService.listBySession(sessionId);
        List<Map<String, Object>> graphHistory = new ArrayList<>();
        for (Message m : history) {
            Map<String, Object> entry = new HashMap<>();
            entry.put("role", m.getRole());
            entry.put("content", m.getContent());
            graphHistory.add(entry);
        }

        // 5) 清空 pending 后重新 invoke
        sessionService.clearPendingInteractive(sessionId);
        HitlContext.clear();
        CookingAgentResult result = graphService.invoke(resumeInput, graphHistory, sessionId);

        // 6) 二次中断（理论上很少见，但仍要支持）
        PendingAsk again = HitlContext.getAndClear();
        if (again != null) {
            persistInterrupt(sessionId, again);
            return attachInterrupt(result, again);
        }

        // 7) 正常持久化（不重复保存 user message，因为它已经作为 tool 结果的一部分写在 history 里）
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
            String type,    // thinking / tool_call / tool_result / answer / interrupt / final / error
            String content,
            Map<String, Object> meta,
            long timestamp
    ) {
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
        public static AgentEvent error(String message) {
            return new AgentEvent("error", message, Map.of(), System.currentTimeMillis());
        }
    }
}
