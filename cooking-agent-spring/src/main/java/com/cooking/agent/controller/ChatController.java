package com.cooking.agent.controller;

import com.cooking.agent.graph.CookingGraphService.CookingAgentResult;
import com.cooking.agent.service.CookingAgentService;
import com.cooking.agent.service.CookingAgentService.AgentEvent;
import com.cooking.agent.tools.HitlContext.PendingAsk;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 聊天 Controller
 *
 * 端点：
 *   POST /api/chat/sync      - 同步调用，返回完整结果（interrupted=true 时含 pendingAsk）
 *   POST /api/chat/stream    - SSE 流式调用，含 thinking / answer / interrupt / final / error
 *   POST /api/chat/resume    - HITL 续点：用户做出选择后重新推理
 *   GET  /api/chat/pending   - 拉取会话当前的 pending 中断（断线重连用）
 *   GET  /api/chat/health    - 健康检查
 */
@RestController
@RequestMapping("/api/chat")
public class ChatController {

    private static final Logger log = LoggerFactory.getLogger(ChatController.class);

    private final CookingAgentService agentService;
    private final ObjectMapper objectMapper;
    private final ExecutorService sseExecutor = Executors.newCachedThreadPool();

    @Autowired
    public ChatController(CookingAgentService agentService, ObjectMapper objectMapper) {
        this.agentService = agentService;
        this.objectMapper = objectMapper;
    }

    /**
     * 同步调用
     */
    @PostMapping("/sync")
    public Map<String, Object> sync(@RequestBody ChatRequest req) throws Exception {
        CookingAgentResult result = agentService.chat(req.sessionId(), req.message());
        return resultAsMap(result);
    }

    /**
     * SSE 流式调用
     */
    @PostMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream(@RequestBody ChatRequest req) {
        SseEmitter emitter = new SseEmitter(60_000L);  // 60s 超时
        sseExecutor.execute(() -> {
            try {
                // 心跳
                emitter.send(SseEmitter.event().name("ping").data("connected"));

                agentService.stream(req.sessionId(), req.message())
                        .doOnNext(event -> sendEvent(emitter, event))
                        .doOnError(err -> {
                            log.error("SSE error", err);
                            sendEvent(emitter, AgentEvent.error(err.getMessage()));
                            emitter.completeWithError(err);
                        })
                        .doOnComplete(() -> {
                            try {
                                emitter.send(SseEmitter.event().name("close").data("done"));
                            } catch (IOException ignored) {}
                            emitter.complete();
                        })
                        .subscribe();

                Thread.sleep(100);
            } catch (Exception e) {
                log.error("SSE startup error", e);
                emitter.completeWithError(e);
            }
        });
        return emitter;
    }

    /**
     * HITL 续点
     */
    @PostMapping("/resume")
    public Map<String, Object> resume(@RequestBody ResumeRequest req) throws Exception {
        CookingAgentResult result = agentService.resume(req.sessionId(), req.choice());
        return resultAsMap(result);
    }

    /**
     * 拉取 pending（断线重连/刷新页面用）
     */
    @GetMapping("/pending")
    public Map<String, Object> pending(@RequestParam("sessionId") String sessionId) {
        PendingAsk p = agentService.getPending(sessionId);
        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("session_id", sessionId);
        resp.put("has_pending", p != null);
        if (p != null) {
            resp.put("question", p.question());
            resp.put("options", p.options());
            resp.put("category", p.category());
        }
        return resp;
    }

    /**
     * 健康检查
     */
    @GetMapping("/health")
    public Map<String, Object> health() {
        return Map.of("status", "ok", "service", "cooking-agent");
    }

    // ── 工具方法 ───────────────────────────────────────────

    private Map<String, Object> resultAsMap(CookingAgentResult result) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("answer", result.answer());
        data.put("session_id", result.threadId());
        data.put("interrupted", result.interrupted());
        if (result.pendingAsk() != null) {
            Map<String, Object> pending = new LinkedHashMap<>();
            pending.put("question", result.pendingAsk().question());
            pending.put("options", result.pendingAsk().options());
            pending.put("category", result.pendingAsk().category());
            data.put("pending_ask", pending);
        }
        return Map.of("code", 0, "data", data);
    }

    private void sendEvent(SseEmitter emitter, AgentEvent event) {
        try {
            String json = objectMapper.writeValueAsString(Map.of(
                    "type", event.type(),
                    "content", event.content(),
                    "meta", event.meta(),
                    "ts", event.timestamp()
            ));
            emitter.send(SseEmitter.event().name(event.type()).data(json));
        } catch (IOException e) {
            log.warn("SSE send failed: {}", e.getMessage());
        }
    }

    /** 同步/流式请求体 */
    public record ChatRequest(String sessionId, String message) {}

    /** 续点请求体 */
    public record ResumeRequest(String sessionId, String choice) {}
}
